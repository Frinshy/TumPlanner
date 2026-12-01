package app.tumplanner.server

import app.tumplanner.server.connectors.Connector
import app.tumplanner.server.connectors.NeedsReauth
import app.tumplanner.server.connectors.SyncOutput
import app.tumplanner.shared.BuildInfo
import app.tumplanner.shared.api.AuthConfig
import app.tumplanner.shared.api.CalendarFeed
import app.tumplanner.shared.api.ConnectRequest
import app.tumplanner.shared.api.ConnectorInfo
import app.tumplanner.shared.api.Paths
import app.tumplanner.shared.api.VersionInfo
import app.tumplanner.shared.model.Collections
import app.tumplanner.shared.model.ConnectorState
import app.tumplanner.shared.model.ModelJson
import app.tumplanner.shared.model.Source
import app.tumplanner.shared.sync.ChangesPage
import app.tumplanner.shared.sync.Conflicts
import app.tumplanner.shared.sync.Edit
import app.tumplanner.shared.sync.Hlc
import app.tumplanner.shared.sync.MemorySyncStore
import app.tumplanner.shared.sync.Mutation
import app.tumplanner.shared.sync.PushRequest
import app.tumplanner.shared.sync.PushResponse
import app.tumplanner.shared.sync.RecordKey
import app.tumplanner.shared.sync.RecordState
import app.tumplanner.shared.sync.Reg
import app.tumplanner.shared.sync.SyncApi
import app.tumplanner.shared.sync.SyncEngine
import app.tumplanner.shared.sync.SyncResult
import app.tumplanner.shared.sync.merge
import com.auth0.jwk.Jwk
import com.auth0.jwk.JwkProvider
import com.auth0.jwk.RateLimitReachedException
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.testcontainers.postgresql.PostgreSQLContainer
import java.security.KeyPairGenerator
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.Date
import java.util.UUID
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ApiTest {
    private val pg = PostgreSQLContainer("postgres:17-alpine").apply { start() }
    private val db = dataSource(pg.jdbcUrl, pg.username, pg.password).also(::migrate)
    private val sync = SyncRepository(db)
    private val fake = FakeConnector()
    private val connectors = ConnectorService(db, sync, SecretBox("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="), listOf(fake))
    private val keys = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private val jwks = JwkProvider { kid -> jwk(kid, keys.public as ECPublicKey) }
    private val services = Services(sync, connectors, AuthSettings(jwks, ISSUER, "authenticated", setOf("me@example.com")))
    private val me = UUID.randomUUID()

    @AfterTest
    fun stop() {
        db.close()
        pg.stop()
    }

    private fun token(
        email: String = "me@example.com",
        audience: String = "authenticated",
        sub: UUID = me,
    ): String =
        JWT
            .create()
            .withKeyId("k1")
            .withIssuer(ISSUER)
            .withAudience(audience)
            .withSubject(sub.toString())
            .withClaim("email", email)
            .withExpiresAt(Date(System.currentTimeMillis() + 60_000))
            .sign(Algorithm.ECDSA256(null, keys.private as ECPrivateKey))

    private fun api(block: suspend ApplicationTestBuilder.(HttpClient) -> Unit) =
        testApplication {
            application { module(services) }
            block(createClient { install(ContentNegotiation) { json(ModelJson) } })
        }

    @Test
    fun rejectsMissingWrongAudienceAndForeignAccounts() =
        api { c ->
            assertEquals(HttpStatusCode.OK, c.get(Paths.HEALTH).status)
            assertEquals(BuildInfo.VERSION, c.get(Paths.VERSION).body<VersionInfo>().version)
            assertEquals("https://test.supabase.co", c.get(Paths.AUTH_CONFIG).body<AuthConfig>().supabaseUrl)
            assertEquals(HttpStatusCode.Unauthorized, c.get(Paths.ME).status)
            assertEquals(HttpStatusCode.Unauthorized, c.get(Paths.ME) { bearerAuth(token(audience = "anon")) }.status)
            assertEquals(HttpStatusCode.Unauthorized, c.get(Paths.ME) { bearerAuth(token(email = "other@example.com")) }.status)
            assertEquals(HttpStatusCode.OK, c.get(Paths.ME) { bearerAuth(token()) }.status)
        }

    @Test
    fun connectorCallsAreRateLimitedPerAccount() =
        api { c ->
            val t = token()
            val path = "${Paths.CONNECTORS}/${fake.source.name.lowercase()}"
            repeat(CONNECTOR_REQUESTS) { assertEquals(HttpStatusCode.NoContent, c.delete(path) { bearerAuth(t) }.status) }
            val limited = c.delete(path) { bearerAuth(t) }
            assertEquals(HttpStatusCode.TooManyRequests, limited.status)
            assertTrue("too many requests" in limited.bodyAsText())
            // Reading is not a source call; another account has its own budget.
            assertEquals(HttpStatusCode.OK, c.get(Paths.CONNECTORS) { bearerAuth(t) }.status)
            val other = token(sub = UUID.randomUUID())
            assertEquals(HttpStatusCode.NoContent, c.delete(path) { bearerAuth(other) }.status)
        }

    @Test
    fun calendarFeedIsReachableOnlyByItsCurrentToken() =
        api { c ->
            val t = token()
            c.get(Paths.ME) { bearerAuth(t) }
            assertEquals(null, c.get(Paths.CALENDAR_FEED) { bearerAuth(t) }.body<CalendarFeed>().path)
            val first = c.post(Paths.CALENDAR_FEED) { bearerAuth(t) }.body<CalendarFeed>().path!!
            assertEquals(first, c.get(Paths.CALENDAR_FEED) { bearerAuth(t) }.body<CalendarFeed>().path)
            val feed = c.get(first)
            assertEquals(HttpStatusCode.OK, feed.status)
            assertTrue(feed.bodyAsText().startsWith("BEGIN:VCALENDAR"))
            assertTrue(feed.headers["Content-Type"].orEmpty().startsWith("text/calendar"))
            val second = c.post(Paths.CALENDAR_FEED) { bearerAuth(t) }.body<CalendarFeed>().path!!
            assertEquals(HttpStatusCode.NotFound, c.get(first).status, "the old link stops working")
            assertEquals(HttpStatusCode.OK, c.get(second).status)
            c.delete(Paths.CALENDAR_FEED) { bearerAuth(t) }
            assertEquals(HttpStatusCode.NotFound, c.get(second).status)
            assertEquals(HttpStatusCode.NotFound, c.get("/feed/short.ics").status)
        }

    @Test
    fun unavailableSigningKeysAre503NotA500() =
        testApplication {
            val limited = JwkProvider { throw RateLimitReachedException(30_000) }
            application { module(Services(sync, connectors, AuthSettings(limited, ISSUER, "authenticated", emptySet()))) }
            assertEquals(HttpStatusCode.ServiceUnavailable, client.get(Paths.ME) { bearerAuth(token()) }.status)
        }

    @Test
    fun pushIsIdempotentAndConnectorsKeepUserFields() =
        api { c ->
            val t = token()
            c.get(Paths.ME) { bearerAuth(t) }
            val m = Mutation("m1", "task", "x", RecordState(mapOf("priority" to reg(2))))
            repeat(2) {
                val res: PushResponse =
                    c
                        .post(Paths.PUSH) {
                            bearerAuth(t)
                            contentType(ContentType.Application.Json)
                            setBody(PushRequest(listOf(m)))
                        }.body()
                assertEquals(listOf("m1"), res.acked)
            }
            sync.replaceSource(me, "task", "MOODLE", mapOf("x" to buildJsonObject { put("origin", "MOODLE") }))
            val page: ChangesPage = c.get("${Paths.CHANGES}?since=0") { bearerAuth(t) }.body()
            assertEquals(2L, page.cursor, "one seq for the edit, one for the connector write; the duplicate push adds none")
            assertEquals(
                JsonPrimitive(2),
                page.records
                    .single()
                    .user.fields["priority"]
                    ?.value,
            )
            val reset: ChangesPage = c.get("${Paths.CHANGES}?since=99") { bearerAuth(t) }.body()
            assertTrue(reset.reset)
        }

    @Test
    fun connectorArchivesMissingAndGuardsEmptyResults() =
        api { c ->
            val t = token()
            fake.output = (1..4).associate { "t$it" to buildJsonObject { put("origin", "MOODLE") } }
            val info: ConnectorInfo =
                c
                    .put("${Paths.CONNECTORS}/moodle") {
                        bearerAuth(t)
                        contentType(ContentType.Application.Json)
                        setBody(ConnectRequest("ok"))
                    }.body()
            assertEquals(ConnectorState.OK, info.state)
            fake.output = (1..3).associate { "t$it" to buildJsonObject { put("origin", "MOODLE") } }
            connectors.run(me, Source.MOODLE)
            val archived = sync.changes(me, 0, 100).records.single { it.id == "t4" }
            assertEquals(JsonPrimitive(true), archived.source?.get("archived"))
            fake.output = emptyMap()
            connectors.run(me, Source.MOODLE)
            assertEquals(ConnectorState.DEGRADED, connectors.list(me).single().state)
            assertEquals(3, sync.changes(me, 0, 100).records.count { it.collection == "task" && it.source?.get("archived") == null })
            fake.fail = NeedsReauth("expired")
            connectors.run(me, Source.MOODLE)
            assertEquals(ConnectorState.NEEDS_REAUTH, connectors.list(me).single().state)
            assertTrue(sync.changes(me, 0, 100).records.any { it.collection == Collections.CONNECTOR })
            val bad =
                c.put("${Paths.CONNECTORS}/moodle") {
                    bearerAuth(t)
                    contentType(ContentType.Application.Json)
                    setBody(ConnectRequest("bad"))
                }
            assertEquals(HttpStatusCode.BadRequest, bad.status)
        }

    @Test
    fun olderConnectorVersionsResyncOnStartup() =
        runBlocking {
            sync.ensureUser(me, "me@example.com")
            fake.output = mapOf("t1" to buildJsonObject { put("origin", "MOODLE") })
            connectors.connect(me, Source.MOODLE, "ok")
            assertEquals(0, connectors.scheduleOutdated(), "a fresh sync stores the current version")
            db.tx { c ->
                c
                    .prepareStatement(
                        "UPDATE app.connector SET version = 0, next_run_at = now() + interval '3 hours'",
                    ).use { it.executeUpdate() }
            }
            assertEquals(1, connectors.scheduleOutdated())
        }

    /** The simulation from the shared tests, shortened, against the real Postgres repository. */
    @Test
    fun enginesConvergeThroughPostgres() =
        runBlocking {
            sync.ensureUser(me, "me@example.com")
            val rnd = Random(1)
            val created = mutableListOf<Mutation>()
            val clients =
                List(3) { i ->
                    var n = 0
                    val api = RepoApi(sync, me, rnd)
                    api to
                        SyncEngine(
                            MemorySyncStore().also { stores += it },
                            api,
                            "n$i",
                            { 1_000L + rnd.nextLong(-50, 50) },
                            { "c$i-${n++}" },
                        )
                }
            repeat(STEPS) {
                val (api, engine) = clients.random(rnd)
                when (rnd.nextInt(4)) {
                    0, 1 ->
                        created +=
                            engine.edit(
                                "task",
                                "r${rnd.nextInt(5)}",
                                Edit(set = mapOf("f${rnd.nextInt(3)}" to JsonPrimitive(rnd.nextInt()))),
                            )
                    2 -> engine.sync()
                    else -> api.online = !api.online
                }
            }
            clients.forEach { it.first.online = true }
            repeat(2) { clients.forEach { assertTrue(it.second.sync() is SyncResult.Ok) } }
            val oracle = mutableMapOf<RecordKey, RecordState>()
            created.forEach { oracle[it.key] = merge(oracle[it.key] ?: RecordState(), it.patch) }
            val server = sync.changes(me, 0, 1000).records.associate { it.key to it.user }
            assertEquals(oracle, server)
            stores.forEach { s -> assertEquals(server, s.records("task").associate { it.key to it.user }) }
        }

    private val stores = mutableListOf<MemorySyncStore>()

    private class RepoApi(
        val repo: SyncRepository,
        val user: UUID,
        val rnd: Random,
    ) : SyncApi {
        var online = true

        override suspend fun push(request: PushRequest): PushResponse {
            check(online) { "offline" }
            val res = repo.push(user, request.mutations)
            check(rnd.nextInt(5) != 0) { "response lost" }
            return res
        }

        override suspend fun changes(
            since: Long,
            limit: Int,
        ): ChangesPage {
            check(online) { "offline" }
            return repo.changes(user, since, 2)
        }
    }

    @Test
    fun writeBackClearsForwardedFields() =
        runBlocking {
            sync.ensureUser(me, "me@example.com")
            fake.output = mapOf("t1" to buildJsonObject { put("origin", "MOODLE") })
            connectors.connect(me, Source.MOODLE, "ok")
            val watched = Reg(JsonPrimitive(true), Hlc(5, 0, "n"))
            sync.push(me, listOf(Mutation("w1", "task", "t1", RecordState(mapOf("watched" to watched)))))
            connectors.run(me, Source.MOODLE)
            assertEquals(listOf("t1"), fake.forwarded)
            val r = sync.changes(me, 0, 100).records.single { it.id == "t1" }
            assertEquals(JsonNull, r.user.fields["watched"]?.value, "forwarded marks are cleared; the source answers from now on")
            connectors.run(me, Source.MOODLE)
            assertEquals(listOf("t1"), fake.forwarded, "nothing left to forward")
        }

    @Test
    fun concurrentNotesKeepAConflictCopy() {
        sync.ensureUser(me, "me@example.com")

        fun notes(
            id: String,
            text: String,
            hlc: Hlc,
        ) = Mutation(id, "task", "t1", RecordState(mapOf("notes" to Reg(JsonPrimitive(text), hlc))), mapOf("notes" to Conflicts.NONE))
        sync.push(me, listOf(notes("a", "from a", Hlc(1, 0, "a"))))
        // b never saw a's text.
        sync.push(me, listOf(notes("b", "from b", Hlc(2, 0, "b"))))
        val state =
            sync
                .changes(me, 0, 100)
                .records
                .single()
                .user
        assertEquals(JsonPrimitive("from b"), state.fields["notes"]?.value)
        assertEquals(listOf("from a"), Conflicts.copies(state, "notes").map { it.text })
    }

    private class FakeConnector : Connector {
        override val source = Source.MOODLE
        var output = emptyMap<String, kotlinx.serialization.json.JsonObject>()
        var fail: Exception? = null
        val forwarded = mutableListOf<String>()
        override val writeBack = mapOf("task" to setOf("watched"))

        override fun validate(secret: String) = if (secret == "ok") null else "bad secret"

        override suspend fun sync(secret: String): SyncOutput {
            fail?.let { throw it }
            return SyncOutput(mapOf("task" to output))
        }

        override suspend fun writeBack(
            secret: String,
            records: List<app.tumplanner.shared.sync.SyncRecord>,
        ): Set<String> {
            forwarded += records.map { it.id }
            return records.map { it.id }.toSet()
        }
    }

    private companion object {
        const val ISSUER = "https://test.supabase.co/auth/v1"
        const val STEPS = 300

        fun reg(v: Int) =
            app.tumplanner.shared.sync
                .Reg(
                    JsonPrimitive(v),
                    app.tumplanner.shared.sync
                        .Hlc(1, 0, "n"),
                )

        fun jwk(
            kid: String,
            key: ECPublicKey,
        ): Jwk {
            val enc = Base64.getUrlEncoder().withoutPadding()

            fun coord(b: java.math.BigInteger) =
                enc.encodeToString(
                    b.toByteArray().let {
                        if (it.size >
                            32
                        ) {
                            it.copyOfRange(it.size - 32, it.size)
                        } else {
                            ByteArray(32 - it.size) + it
                        }
                    },
                )
            return Jwk.fromValues(
                mapOf(
                    "kid" to kid,
                    "kty" to "EC",
                    "alg" to "ES256",
                    "crv" to "P-256",
                    "use" to "sig",
                    "x" to coord(key.w.affineX),
                    "y" to coord(key.w.affineY),
                ),
            )
        }
    }
}
