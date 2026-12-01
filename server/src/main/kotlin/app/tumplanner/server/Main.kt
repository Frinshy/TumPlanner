package app.tumplanner.server

import app.tumplanner.server.connectors.ArtemisConnector
import app.tumplanner.server.connectors.MoodleIcalConnector
import app.tumplanner.server.connectors.TumLiveConnector
import app.tumplanner.server.connectors.TumOnlineConnector
import app.tumplanner.shared.BuildInfo
import app.tumplanner.shared.api.ArtemisCourseLink
import app.tumplanner.shared.api.AuthConfig
import app.tumplanner.shared.api.CalendarFeed
import app.tumplanner.shared.api.ConnectRequest
import app.tumplanner.shared.api.Me
import app.tumplanner.shared.api.Paths
import app.tumplanner.shared.api.Problem
import app.tumplanner.shared.api.TumOnlineTokenRequest
import app.tumplanner.shared.api.VersionInfo
import app.tumplanner.shared.client.ServerAddress
import app.tumplanner.shared.model.ModelJson
import app.tumplanner.shared.model.Source
import app.tumplanner.shared.sync.PushRequest
import app.tumplanner.shared.sync.SyncLimits
import com.auth0.jwk.JwkException
import com.auth0.jwk.JwkProvider
import com.auth0.jwk.JwkProviderBuilder
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.auth.principal
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.plugins.ratelimit.RateLimit
import io.ktor.server.plugins.ratelimit.RateLimitName
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.plugins.statuspages.StatusPagesConfig
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.io.IOException
import java.net.URI
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

data class AuthSettings(
    val jwks: JwkProvider,
    val issuer: String,
    val audience: String,
    val allowedEmails: Set<String>,
    /** Where the apps sign in ([AuthConfig]); Supabase's issuer is this plus `/auth/v1`. */
    val supabaseUrl: String = issuer.removeSuffix("/auth/v1"),
)

class Services(
    val sync: SyncRepository,
    val connectors: ConnectorService,
    val auth: AuthSettings,
    val allowedOrigins: List<String> = emptyList(),
    val feeds: CalendarFeeds = CalendarFeeds(sync.db),
)

data class User(
    val id: UUID,
    val email: String,
)

fun main() {
    val config = Config.fromEnv()
    warnAboutOpenSetup(config)
    val db = dataSource(config.databaseUrl, config.databaseUser, config.databasePassword)
    migrate(db)
    val http =
        HttpClient(CIO) {
            followRedirects = false
            install(HttpTimeout) { requestTimeoutMillis = HTTP_TIMEOUT_MS }
        }
    val sync = SyncRepository(db)
    val connectors =
        ConnectorService(
            db,
            sync,
            SecretBox(config.encryptionKey),
            listOf(MoodleIcalConnector(http), TumOnlineConnector(http), TumLiveConnector(http), ArtemisConnector(http)),
        )
    val jwks =
        JwkProviderBuilder(URI(config.jwksUrl).toURL())
            .cached(JWKS_CACHE_SIZE, JWKS_CACHE_HOURS, TimeUnit.HOURS)
            .rateLimited(JWKS_RATE, 1, TimeUnit.MINUTES)
            .build()
    val services =
        Services(sync, connectors, AuthSettings(jwks, config.jwtIssuer, config.jwtAudience, config.allowedEmails), config.allowedOrigins)
    embeddedServer(Netty, port = config.port) {
        module(services)
        if (config.schedulerEnabled) connectors.start(this)
    }.start(wait = true)
}

/** Settings that work but leave the server open; logged on every start so they are hard to miss. */
private fun warnAboutOpenSetup(config: Config) {
    val log = LoggerFactory.getLogger("app")
    if (config.allowedEmails.isEmpty()) {
        log.warn("ALLOWED_EMAILS is empty: anyone who can create an account may use this server (deploy/README.md, Security)")
    }
    if (!ServerAddress.isEncrypted(config.jwtIssuer)) {
        log.warn(
            "Sign-in ({}) is plain http: passwords and tokens travel unencrypted. Put HTTPS in front (deploy/README.md)",
            config.jwtIssuer,
        )
    }
}

fun Application.module(s: Services) {
    val log = LoggerFactory.getLogger("app")
    val knownUsers = ConcurrentHashMap.newKeySet<UUID>()
    install(ContentNegotiation) { json(ModelJson) }
    install(StatusPages) { problems(log) }
    if (s.allowedOrigins.isNotEmpty()) {
        install(CORS) {
            s.allowedOrigins.forEach { origin ->
                val uri = URI(origin)
                allowHost(uri.authority, schemes = listOf(uri.scheme))
            }
            allowHeader(HttpHeaders.Authorization)
            allowHeader(HttpHeaders.ContentType)
            allowMethod(HttpMethod.Put)
            allowMethod(HttpMethod.Delete)
        }
    }
    rateLimits()
    install(Authentication) {
        jwt(AUTH) {
            verifier(s.auth.jwks, s.auth.issuer) {
                withAudience(s.auth.audience)
                acceptLeeway(LEEWAY_S)
            }
            validate { cred ->
                val id = cred.payload.subject?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                val email =
                    cred.payload
                        .getClaim("email")
                        .asString()
                        ?.lowercase()
                when {
                    id == null || email == null -> null
                    s.auth.allowedEmails.isNotEmpty() && email !in s.auth.allowedEmails -> null
                    else -> User(id, email).also { knownUsers.admit(s.sync, it) }
                }
            }
            challenge { _, _ -> call.problem(HttpStatusCode.Unauthorized, "missing, invalid or expired token, or account not allowed") }
        }
    }
    routing {
        get(Paths.HEALTH) { call.respondText("ok") }
        get(Paths.VERSION) { call.respond(VersionInfo(BuildInfo.VERSION, BuildInfo.COMMIT)) }
        get(Paths.AUTH_CONFIG) { call.respond(AuthConfig(s.auth.supabaseUrl)) }
        // The calendar subscription: calendar apps cannot send a token header, so the secret is the path.
        get(Paths.FEED) {
            val token = call.parameters["file"]?.removeSuffix(".ics")?.takeIf { FEED_TOKEN.matches(it) } ?: throw NotFound("no such feed")
            val user = s.feeds.userOf(token) ?: throw NotFound("no such feed")
            val ics = Ics.build(s.sync.records(user, CalendarFeeds.COLLECTIONS), System.currentTimeMillis())
            call.response.header(HttpHeaders.CacheControl, "private, max-age=300")
            call.respondText(ics, ContentType.parse("text/calendar; charset=utf-8"))
        }
        authenticate(AUTH) { rateLimit(API_LIMIT) { signedInRoutes(s) } }
    }
}

/** Per account, so one account cannot flood the server or, through it, TUM's services. */
private fun Application.rateLimits() {
    install(RateLimit) {
        fun limit(
            name: RateLimitName,
            requests: Int,
            period: kotlin.time.Duration,
        ) = register(name) {
            rateLimiter(limit = requests, refillPeriod = period)
            requestKey { call -> call.principal<User>()?.id ?: ANONYMOUS }
        }
        limit(API_LIMIT, API_REQUESTS, 1.minutes)
        limit(CONNECTOR_LIMIT, CONNECTOR_REQUESTS, CONNECTOR_PERIOD_MIN.minutes)
        limit(TOKEN_LIMIT, TOKEN_REQUESTS, 1.hours)
    }
}

/** Errors as RFC 9457 problems. */
private fun StatusPagesConfig.problems(log: Logger) {
    status(HttpStatusCode.TooManyRequests) { call, status ->
        call.problem(status, "too many requests from this account; wait a few minutes and try again")
    }
    exception<BadRequest> { call, e -> call.problem(HttpStatusCode.BadRequest, e.message) }
    exception<BadRequestException> { call, e -> call.problem(HttpStatusCode.BadRequest, e.message) }
    exception<NotFound> { call, e -> call.problem(HttpStatusCode.NotFound, e.message) }
    exception<SourceUnavailable> { call, e -> call.problem(e.status, e.message) }
    exception<IOException> { call, e ->
        // Ktor's JWT check: Supabase's signing keys could not be loaded (Auth unreachable, or the lookup is rate
        // limited after many tokens with unknown keys). Temporary, so not a 401 that would sign the app out.
        // Searches the causes: coroutines may wrap the exception in a copy of itself.
        val jwk = generateSequence(e.cause) { it.cause }.take(MAX_CAUSES).filterIsInstance<JwkException>().firstOrNull()
        if (jwk != null) {
            log.warn("signing keys unavailable: {}", jwk.message)
            call.problem(HttpStatusCode.ServiceUnavailable, "sign-in keys unavailable, try again in a minute")
        } else {
            log.error("unhandled", e)
            call.problem(HttpStatusCode.InternalServerError, null)
        }
    }
    exception<Throwable> { call, e ->
        log.error("unhandled", e)
        call.problem(HttpStatusCode.InternalServerError, null)
    }
}

private fun Route.signedInRoutes(s: Services) {
    get(Paths.ME) { call.user().let { call.respond(Me(it.id.toString(), it.email)) } }
    syncRoutes(s)
    connectorRoutes(s)
    playerRoutes(s)
    feedRoutes(s)
}

private fun Route.syncRoutes(s: Services) {
    post(Paths.PUSH) {
        val req = call.receive<PushRequest>()
        if (req.mutations.size > SyncLimits.MAX_BATCH) throw BadRequest("at most ${SyncLimits.MAX_BATCH} mutations per push")
        call.respond(s.sync.push(call.user().id, req.mutations))
    }
    get(Paths.CHANGES) {
        val since = call.request.queryParameters["since"]?.toLongOrNull() ?: 0
        val limit = (call.request.queryParameters["limit"]?.toIntOrNull() ?: DEFAULT_PAGE).coerceIn(1, MAX_PAGE)
        call.respond(s.sync.changes(call.user().id, since, limit))
    }
}

/** Reading is only under the general limit; everything that makes the server call a source has its own. */
private fun Route.connectorRoutes(s: Services) {
    // Each request makes TUMonline mail the TUM ID's owner, so few: a typo or two, not a way to spam others.
    rateLimit(TOKEN_LIMIT) {
        post(Paths.TUMONLINE_TOKEN) {
            val body = call.receive<TumOnlineTokenRequest>()
            call.respond(s.connectors.requestTumOnlineToken(call.user().id, body.tumId))
        }
    }
    get(Paths.CONNECTORS) { call.respond(s.connectors.list(call.user().id)) }
    rateLimit(CONNECTOR_LIMIT) {
        put(Paths.ARTEMIS_COURSE) {
            val body = call.receive<ArtemisCourseLink>()
            call.respond(s.connectors.setArtemisLink(call.user().id, body.courseId, body.url))
        }
        route("${Paths.CONNECTORS}/{source}") {
            put {
                val body = call.receive<ConnectRequest>()
                call.respond(s.connectors.connect(call.user().id, call.source(s), body.secret))
            }
            delete {
                s.connectors.disconnect(call.user().id, call.source(s))
                call.respond(HttpStatusCode.NoContent)
            }
            post("/sync") {
                val user = call.user().id
                val source = call.source(s)
                s.connectors.run(user, source)
                call.respond(s.connectors.list(user).first { it.source == source })
            }
        }
    }
}

private fun Route.feedRoutes(s: Services) {
    route(Paths.CALENDAR_FEED) {
        get { call.respond(CalendarFeed(s.feeds.token(call.user().id)?.let(Paths::feed))) }
        post { call.respond(CalendarFeed(Paths.feed(s.feeds.renew(call.user().id)))) }
        delete {
            s.feeds.delete(call.user().id)
            call.respond(HttpStatusCode.NoContent)
        }
    }
}

@Suppress("ThrowsCount") // one bad-input check per route
private fun Route.playerRoutes(s: Services) {
    get(Paths.TUMLIVE_WATCH) {
        val slug = call.parameters["slug"]?.takeIf { SLUG.matches(it) } ?: throw BadRequest("bad course slug")
        val streamId = call.parameters["streamId"]?.toLongOrNull() ?: throw BadRequest("bad stream id")
        call.respond(s.connectors.tumLiveWatch(call.user().id, slug, streamId))
    }
}

/** Creates [user]'s row on first sight. Remembered only once the row exists, so a failed insert is retried next time. */
private fun MutableSet<UUID>.admit(
    sync: SyncRepository,
    user: User,
) {
    if (user.id in this) return
    sync.ensureUser(user.id, user.email)
    add(user.id)
}

/** 409: log in to the source again; 502: the source failed. */
private val SourceUnavailable.status get() = if (reauth) HttpStatusCode.Conflict else HttpStatusCode.BadGateway

private fun ApplicationCall.user(): User = requireNotNull(principal<User>())

private fun ApplicationCall.source(s: Services): Source =
    parameters["source"]
        ?.uppercase()
        ?.let { runCatching { Source.valueOf(it) }.getOrNull() }
        ?.takeIf { it in s.connectors.supported() }
        ?: throw BadRequest("unknown connector; supported: ${s.connectors.supported().joinToString()}")

private suspend fun ApplicationCall.problem(
    status: HttpStatusCode,
    detail: String?,
) {
    respondText(ModelJson.encodeToString(Problem.serializer(), Problem(status.description, status.value, detail)), PROBLEM_JSON, status)
}

private val PROBLEM_JSON = ContentType.parse("application/problem+json")
private const val AUTH = "supabase"
private val SLUG = Regex("[A-Za-z0-9_-]{1,64}")
private val FEED_TOKEN = Regex("[A-Za-z0-9_-]{20,64}")
private const val LEEWAY_S = 30L
private const val DEFAULT_PAGE = 500
private const val MAX_PAGE = 1000
private const val HTTP_TIMEOUT_MS = 30_000L
private const val JWKS_CACHE_SIZE = 10L
private const val JWKS_CACHE_HOURS = 24L
private const val JWKS_RATE = 10L
private const val MAX_CAUSES = 5
private val API_LIMIT = RateLimitName("api")
private val CONNECTOR_LIMIT = RateLimitName("connector")
private val TOKEN_LIMIT = RateLimitName("tumonline-token")
private const val ANONYMOUS = "anonymous"

/** Far above what the app sends, even catching up after weeks offline (one push per 100 edits). */
private const val API_REQUESTS = 600

/** Connecting, disconnecting and "sync now": each one calls the source. */
internal const val CONNECTOR_REQUESTS = 30
private const val CONNECTOR_PERIOD_MIN = 10
private const val TOKEN_REQUESTS = 5
