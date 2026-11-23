package app.uniplaner.server

import app.uniplaner.server.connectors.ArtemisConnector
import app.uniplaner.server.connectors.MoodleIcalConnector
import app.uniplaner.server.connectors.TumLiveConnector
import app.uniplaner.server.connectors.TumOnlineConnector
import app.uniplaner.shared.api.ConnectRequest
import app.uniplaner.shared.api.FileLink
import app.uniplaner.shared.api.Me
import app.uniplaner.shared.api.Paths
import app.uniplaner.shared.api.Problem
import app.uniplaner.shared.api.TumOnlineTokenRequest
import app.uniplaner.shared.model.ModelJson
import app.uniplaner.shared.model.Source
import app.uniplaner.shared.sync.PushRequest
import app.uniplaner.shared.sync.SyncLimits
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
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import org.slf4j.LoggerFactory
import java.net.URI
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class AuthSettings(
    val jwks: JwkProvider,
    val issuer: String,
    val audience: String,
    val allowedEmails: Set<String>,
)

class Services(
    val sync: SyncRepository,
    val connectors: ConnectorService,
    val auth: AuthSettings,
    val allowedOrigins: List<String> = emptyList(),
    val files: FileLinks = FileLinks(),
)

data class User(
    val id: UUID,
    val email: String,
)

fun main() {
    val config = Config.fromEnv()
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

fun Application.module(s: Services) {
    val log = LoggerFactory.getLogger("app")
    val knownUsers = ConcurrentHashMap.newKeySet<UUID>()
    install(ContentNegotiation) { json(ModelJson) }
    install(StatusPages) {
        exception<BadRequest> { call, e -> call.problem(HttpStatusCode.BadRequest, e.message) }
        exception<BadRequestException> { call, e -> call.problem(HttpStatusCode.BadRequest, e.message) }
        exception<NotFound> { call, e -> call.problem(HttpStatusCode.NotFound, e.message) }
        exception<SourceUnavailable> { call, e -> call.problem(e.status, e.message) }
        exception<Throwable> { call, e ->
            log.error("unhandled", e)
            call.problem(HttpStatusCode.InternalServerError, null)
        }
    }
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
                    else -> User(id, email).also { if (knownUsers.add(id)) s.sync.ensureUser(id, email) }
                }
            }
            challenge { _, _ -> call.problem(HttpStatusCode.Unauthorized, "missing, invalid or expired token, or account not allowed") }
        }
    }
    routing {
        get(Paths.HEALTH) { call.respondText("ok") }
        fileRoute(s)
        authenticate(AUTH) {
            get(Paths.ME) { call.user().let { call.respond(Me(it.id.toString(), it.email)) } }
            syncRoutes(s)
            connectorRoutes(s)
            playerRoutes(s)
        }
    }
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

private fun Route.connectorRoutes(s: Services) {
    post(Paths.TUMONLINE_TOKEN) {
        val body = call.receive<TumOnlineTokenRequest>()
        call.respond(s.connectors.requestTumOnlineToken(call.user().id, body.tumId))
    }
    route(Paths.CONNECTORS) {
        get { call.respond(s.connectors.list(call.user().id)) }
        route("/{source}") {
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

/** No login here: the token from [Paths.ARTEMIS_UNIT_LINK] is the credential. */
private fun Route.fileRoute(s: Services) {
    get(Paths.FILE) {
        val target = call.parameters["token"]?.let(s.files::resolve) ?: throw NotFound("link expired; open it again from the app")
        val bytes = s.connectors.artemisUnitFile(target.user, target.artemisUnit)
        call.response.header(HttpHeaders.ContentDisposition, "inline; filename=\"slides-${target.artemisUnit}.pdf\"")
        call.response.header(HttpHeaders.CacheControl, "private, no-store")
        call.respondBytes(bytes, ContentType.Application.Pdf)
    }
}

@Suppress("ThrowsCount") // one bad-input check per route
private fun Route.playerRoutes(s: Services) {
    post(Paths.ARTEMIS_UNIT_LINK) {
        val unitId = call.parameters["unitId"]?.toLongOrNull() ?: throw BadRequest("bad unit id")
        val (token, expires) = s.files.create(FileLinks.Target(call.user().id, unitId))
        call.respond(FileLink(Paths.FILE.replace("{token}", token), expires))
    }
    get(Paths.TUMLIVE_WATCH) {
        val slug = call.parameters["slug"]?.takeIf { SLUG.matches(it) } ?: throw BadRequest("bad course slug")
        val streamId = call.parameters["streamId"]?.toLongOrNull() ?: throw BadRequest("bad stream id")
        call.respond(s.connectors.tumLiveWatch(call.user().id, slug, streamId))
    }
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
private const val LEEWAY_S = 30L
private const val DEFAULT_PAGE = 500
private const val MAX_PAGE = 1000
private const val HTTP_TIMEOUT_MS = 30_000L
private const val JWKS_CACHE_SIZE = 10L
private const val JWKS_CACHE_HOURS = 24L
private const val JWKS_RATE = 10L
