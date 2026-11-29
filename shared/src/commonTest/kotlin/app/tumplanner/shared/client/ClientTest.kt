package app.tumplanner.shared.client

import app.tumplanner.shared.model.Source
import app.tumplanner.shared.sync.ChangesPage
import app.tumplanner.shared.sync.Edit
import app.tumplanner.shared.sync.SyncEngine
import app.tumplanner.shared.sync.SyncResult
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ClientTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    private fun token(
        access: String,
        refresh: String,
    ) = """{"access_token":"$access","refresh_token":"$refresh","expires_in":3600,"token_type":"bearer",""" +
        """"user":{"id":"u1","email":"me@example.com","extra":1}}"""

    @Test
    fun signInStoresSessionAndRefreshesBeforeExpiry() =
        runTest {
            var now = 0L
            val grants = mutableListOf<String>()
            val http =
                HttpClient(
                    MockEngine { req ->
                        assertEquals("pk", req.headers["apikey"])
                        grants += req.url.parameters["grant_type"].orEmpty()
                        if (grants.size == 1) respond(token("a1", "r1"), headers = json) else respond(token("a2", "r2"), headers = json)
                    },
                )
            val blobs = MemoryBlobStore()
            val auth = AuthClient(http, "https://x.supabase.co/", "pk", blobs, { now })
            assertEquals("me@example.com", auth.signIn("me@example.com", "pw").email)
            assertEquals("a1", auth.accessToken())
            now = 3_590_000
            assertEquals("a2", auth.accessToken(), "refreshes within a minute of expiry")
            assertEquals(listOf("password", "refresh_token"), grants)
            val reopened = AuthClient(http, "https://x.supabase.co", "pk", blobs, { now })
            assertEquals("r2", reopened.load()?.refreshToken, "rotated refresh token is persisted")
        }

    @Test
    fun revokedRefreshTokenSignsOutAndBadPasswordIsAuthError() =
        runTest {
            val http =
                HttpClient(
                    MockEngine {
                        respond(
                            """{"error":"invalid_grant","error_description":"Invalid login credentials"}""",
                            HttpStatusCode.BadRequest,
                            json,
                        )
                    },
                )
            val blobs = MemoryBlobStore()
            blobs.write("session.json", """{"accessToken":"a","refreshToken":"r","expiresAt":0,"userId":"u","email":"e"}""")
            val auth = AuthClient(http, "https://x.supabase.co", "pk", blobs, { 1_000 })
            assertFailsWith<SignedOut> { auth.accessToken() }
            assertNull(auth.session.value)
            assertNull(blobs.read("session.json"))
            val e = assertFailsWith<AuthError> { auth.signIn("me@example.com", "wrong") }
            assertEquals("Invalid login credentials", e.message)
        }

    @Test
    fun serverErrorsCarryProblemDetail() =
        runTest {
            val http =
                HttpClient(
                    MockEngine {
                        respond("""{"title":"Bad Request","status":400,"detail":"must be https"}""", HttpStatusCode.BadRequest, json)
                    },
                )
            val e = assertFailsWith<ApiError> { ServerApi(http, "http://s", { "t" }).connect(Source.MOODLE, "http://x") }
            assertEquals(400, e.status)
            assertEquals("must be https", e.message)
        }

    @Test
    fun rejectedTokenIsRenewedOnceThenTheSessionIsDropped() =
        runTest {
            var renewed = 0
            val sent = mutableListOf<String>()
            var accept = "t1"
            val http =
                HttpClient(
                    MockEngine { req ->
                        val t = req.headers[HttpHeaders.Authorization].orEmpty().removePrefix("Bearer ")
                        sent += t
                        if (t == accept) {
                            respond("[]", headers = json)
                        } else {
                            respond("""{"title":"Unauthorized","status":401}""", HttpStatusCode.Unauthorized, json)
                        }
                    },
                )
            var rejected = 0
            val api = ServerApi(http, { "http://s" }, { "t$renewed" }, { renewed++ }, { rejected++ })
            assertEquals(emptyList(), api.connectors(), "a fresh token after the 401 goes through")
            assertEquals(listOf("t0", "t1"), sent)
            assertEquals(0, rejected)

            accept = "none"
            val e = assertFailsWith<ApiError> { api.connectors() }
            assertEquals(401, e.status)
            assertEquals(1, rejected, "rejected twice in a row: the app drops the session")
        }

    @Test
    fun authFollowsTheServersSupabaseAndRenewDropsARevokedSession() =
        runTest {
            val hosts = mutableListOf<String>()
            val http =
                HttpClient(
                    MockEngine { req ->
                        hosts += req.url.host
                        if (req.url.encodedPath == "/auth-config") {
                            respond("""{"supabaseUrl":"https://uni.example.com"}""", headers = json)
                        } else {
                            respond("""{"error":"invalid_grant"}""", HttpStatusCode.BadRequest, json)
                        }
                    },
                )
            assertEquals("https://uni.example.com", ServerApi(http, "http://s/", { "t" }).authConfig().supabaseUrl)
            var url = "https://cloud.supabase.co"
            val blobs = MemoryBlobStore()
            blobs.write("session.json", """{"accessToken":"a","refreshToken":"r","expiresAt":9999999,"userId":"u","email":"e"}""")
            val auth = AuthClient(http, { url }, "pk", blobs, { 0 })
            url = "https://uni.example.com"
            assertFailsWith<SignedOut> { auth.renew() }
            assertEquals("uni.example.com", hosts.last(), "refreshes at the current Supabase address")
            assertNull(auth.session.value)
            assertNull(blobs.read("session.json"))
        }

    @Test
    fun outboxSurvivesRestartAndSyncsOverHttp() =
        runTest {
            val blobs = MemoryBlobStore()
            val offline =
                HttpClient(MockEngine { error("offline") })
            val store = PersistentSyncStore.open(blobs)
            var n = 0
            val engine = SyncEngine(store, ServerApi(offline, "http://s", { "t" }), "n1", { 1_000 }, { "m${n++}" })
            engine.edit("task", "t1", Edit(set = mapOf("title" to JsonPrimitive("Blatt 1"))))
            assertTrue(engine.sync() is SyncResult.Failed)

            val pushed = mutableListOf<String>()
            val online =
                HttpClient(
                    MockEngine { req ->
                        assertEquals("Bearer t", req.headers[HttpHeaders.Authorization])
                        when (req.url.encodedPath) {
                            "/v1/sync/push" -> {
                                pushed += req.body.toByteArray().decodeToString()
                                respond("""{"acked":["m0"]}""", headers = json)
                            }
                            else -> respond("""{"records":[],"cursor":0,"hasMore":false}""", headers = json)
                        }
                    },
                )
            val restarted = PersistentSyncStore.open(blobs)
            assertEquals(1, restarted.pendingCount(), "unsent edit survives an app restart")
            val res = SyncEngine(restarted, ServerApi(online, "http://s", { "t" }), "n1", { 2_000 }, { "m${n++}" }).sync()
            assertEquals(SyncResult.Ok(pushed = 1, pulled = 0), res)
            assertTrue("Blatt 1" in pushed.single(), "body: ${pushed.single()}")
            assertEquals(0, PersistentSyncStore.open(blobs).pendingCount())
        }

    @Test
    fun corruptSnapshotStartsEmpty() =
        runTest {
            val blobs = MemoryBlobStore()
            blobs.write("sync.json", "{not json")
            val store = PersistentSyncStore.open(blobs)
            assertEquals(0L, store.cursor())
            store.apply(ChangesPage(emptyList(), 5, false))
            assertEquals(5L, PersistentSyncStore.open(blobs).cursor())
        }
}
