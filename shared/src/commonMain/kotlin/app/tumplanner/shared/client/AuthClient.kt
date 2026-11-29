package app.tumplanner.shared.client

import app.tumplanner.shared.model.ModelJson
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

@Serializable
data class Session(
    val accessToken: String,
    val refreshToken: String,
    /** Epoch milliseconds. */
    val expiresAt: Long,
    val userId: String,
    val email: String,
)

/** Sign-in failed for a reason the user can act on (wrong password, unconfirmed email...). */
class AuthError(
    msg: String,
) : Exception(msg)

/** The session is gone (refresh token revoked or expired). The user has to sign in again. */
class SignedOut : Exception("signed out")

/**
 * Supabase Auth (GoTrue) over its REST API: email and password sign-in, sign-up and token refresh.
 * The session is stored in [store] so the app stays signed in across restarts and offline.
 * [supabaseUrl] is read on every call, so the app can follow the server it talks to (`AuthConfig`).
 */
class AuthClient(
    private val http: HttpClient,
    private val supabaseUrl: () -> String,
    private val publishableKey: String,
    private val store: BlobStore,
    private val now: () -> Long,
) {
    constructor(http: HttpClient, supabaseUrl: String, publishableKey: String, store: BlobStore, now: () -> Long) :
        this(http, { supabaseUrl }, publishableKey, store, now)

    private val base get() = supabaseUrl().trimEnd('/') + "/auth/v1"
    private val lock = Mutex()
    private val state = MutableStateFlow<Session?>(null)
    private var loaded = false

    /** Current session; `null` when signed out. */
    val session: StateFlow<Session?> = state.asStateFlow()

    suspend fun load(): Session? =
        lock.withLock {
            loadLocked()
            state.value
        }

    suspend fun signIn(
        email: String,
        password: String,
    ): Session =
        lock.withLock {
            val res = post("/token?grant_type=password", credentials(email, password))
            parse(res).also { save(it) }
        }

    /** Returns null when the project requires email confirmation first. */
    suspend fun signUp(
        email: String,
        password: String,
    ): Session? =
        lock.withLock {
            val res = post("/signup", credentials(email, password))
            val body = ModelJson.decodeFromString(JsonObject.serializer(), res)
            if (body["access_token"] == null) null else parse(res).also { save(it) }
        }

    /** A valid access token, refreshed first if it expires soon. Throws [SignedOut] or a network error. */
    suspend fun accessToken(): String =
        lock.withLock {
            loadLocked()
            val s = state.value ?: throw SignedOut()
            if (s.expiresAt - now() > REFRESH_MARGIN_MS) return@withLock s.accessToken
            refreshLocked(s)
        }

    /** Refreshes now, however long the token still runs: the server rejected it. Throws [SignedOut] when that fails. */
    suspend fun renew() {
        lock.withLock {
            loadLocked()
            refreshLocked(state.value ?: throw SignedOut())
        }
    }

    /** Forgets the session without asking Supabase: the server will not take its tokens, even fresh ones. */
    suspend fun drop() {
        lock.withLock { save(null) }
    }

    private suspend fun refreshLocked(s: Session): String {
        val res =
            try {
                post("/token?grant_type=refresh_token", buildJsonObject { put("refresh_token", s.refreshToken) })
            } catch (e: AuthError) {
                save(null)
                throw SignedOut().apply { addSuppressed(e) }
            }
        return parse(res).also { save(it) }.accessToken
    }

    /** Forgets the local session. Revoking it at Supabase is best effort (may be offline). */
    suspend fun signOut() {
        lock.withLock {
            val s = state.value
            save(null)
            if (s != null) {
                runCatching {
                    http.post("$base/logout") {
                        header(API_KEY, publishableKey)
                        bearerAuth(s.accessToken)
                    }
                }
            }
        }
    }

    private fun credentials(
        email: String,
        password: String,
    ) = buildJsonObject {
        put("email", email.trim())
        put("password", password)
    }

    private suspend fun loadLocked() {
        if (loaded) return
        loaded = true
        state.value = store.read(BLOB)?.let { runCatching { ModelJson.decodeFromString(Session.serializer(), it) }.getOrNull() }
    }

    private suspend fun save(s: Session?) {
        store.write(BLOB, s?.let { ModelJson.encodeToString(Session.serializer(), it) })
        state.value = s
        loaded = true
    }

    private suspend fun post(
        path: String,
        body: JsonObject,
    ): String {
        val res: HttpResponse =
            http.post(base + path) {
                header(API_KEY, publishableKey)
                contentType(ContentType.Application.Json)
                setBody(ModelJson.encodeToString(JsonObject.serializer(), body))
            }
        val text = res.bodyAsText()
        if (res.status.isSuccess()) return text
        // 4xx is the user's problem (bad password...); 5xx and the rest are treated as transient.
        if (res.status.value in CLIENT_ERRORS) throw AuthError(errorMessage(text) ?: "HTTP ${res.status.value}")
        error("auth server: HTTP ${res.status.value}")
    }

    private fun errorMessage(text: String): String? {
        val o = runCatching { ModelJson.decodeFromString(JsonObject.serializer(), text) }.getOrNull() ?: return null
        return listOf("error_description", "msg", "message", "error")
            .firstNotNullOfOrNull { o[it]?.jsonPrimitive?.contentOrNull }
    }

    private fun parse(text: String): Session {
        val r = ModelJson.decodeFromString(TokenResponse.serializer(), text)
        return Session(r.accessToken, r.refreshToken, now() + r.expiresIn * MS, r.user.id, r.user.email.orEmpty())
    }

    @Serializable
    private data class TokenResponse(
        @SerialName("access_token") val accessToken: String,
        @SerialName("refresh_token") val refreshToken: String,
        @SerialName("expires_in") val expiresIn: Long,
        val user: TokenUser,
    )

    @Serializable
    private data class TokenUser(
        val id: String,
        val email: String? = null,
    )

    private companion object {
        const val BLOB = "session.json"
        const val API_KEY = "apikey"
        const val REFRESH_MARGIN_MS = 60_000L
        const val MS = 1000L
        val CLIENT_ERRORS = 400..499
    }
}
