package app.tumplanner.shared.client

import app.tumplanner.shared.api.ArtemisCourseLink
import app.tumplanner.shared.api.AuthConfig
import app.tumplanner.shared.api.CalendarFeed
import app.tumplanner.shared.api.ConnectRequest
import app.tumplanner.shared.api.ConnectorInfo
import app.tumplanner.shared.api.Paths
import app.tumplanner.shared.api.Problem
import app.tumplanner.shared.api.TumOnlineTokenRequest
import app.tumplanner.shared.api.VersionInfo
import app.tumplanner.shared.api.Watch
import app.tumplanner.shared.model.ModelJson
import app.tumplanner.shared.model.Source
import app.tumplanner.shared.sync.ChangesPage
import app.tumplanner.shared.sync.PushRequest
import app.tumplanner.shared.sync.PushResponse
import app.tumplanner.shared.sync.SyncApi
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer

/** The server said no. [problem] is its RFC 9457 body when it sent one. */
class ApiError(
    val status: Int,
    val problem: Problem?,
) : Exception(problem?.detail ?: problem?.title ?: "HTTP $status")

/**
 * Client for the TumPlanner server. Every call gets a fresh Supabase access token from [token].
 * [serverUrl] is read on every call, so the app can switch servers without a new client.
 *
 * When the server rejects a token (401), [renew] gets a new one and the call is sent once more. If the server rejects
 * that one too, [reject] runs (the app forgets the session there) and the call fails with the 401.
 */
class ServerApi(
    private val http: HttpClient,
    private val serverUrl: () -> String,
    private val token: suspend () -> String,
    private val renew: suspend () -> Unit = {},
    private val reject: suspend () -> Unit = {},
) : SyncApi {
    constructor(http: HttpClient, serverUrl: String, token: suspend () -> String) : this(http, { serverUrl }, token)

    private val base get() = serverUrl().trimEnd('/')

    override suspend fun push(request: PushRequest): PushResponse =
        call(HttpMethod.Post, Paths.PUSH, PushResponse.serializer()) { json(PushRequest.serializer(), request) }

    override suspend fun changes(
        since: Long,
        limit: Int,
    ): ChangesPage = call(HttpMethod.Get, "${Paths.CHANGES}?since=$since&limit=$limit", ChangesPage.serializer())

    suspend fun connectors(): List<ConnectorInfo> = call(HttpMethod.Get, Paths.CONNECTORS, ListSerializer(ConnectorInfo.serializer()))

    suspend fun connect(
        source: Source,
        secret: String,
    ): ConnectorInfo =
        call(HttpMethod.Put, connector(source), ConnectorInfo.serializer()) { json(ConnectRequest.serializer(), ConnectRequest(secret)) }

    suspend fun requestTumOnlineToken(tumId: String): ConnectorInfo =
        call(HttpMethod.Post, Paths.TUMONLINE_TOKEN, ConnectorInfo.serializer()) {
            json(TumOnlineTokenRequest.serializer(), TumOnlineTokenRequest(tumId))
        }

    /** Sets or, with a null [url], removes one course's Artemis calendar link. */
    suspend fun setArtemisLink(
        courseId: String,
        url: String?,
    ): ConnectorInfo =
        call(HttpMethod.Put, Paths.ARTEMIS_COURSE, ConnectorInfo.serializer()) {
            json(ArtemisCourseLink.serializer(), ArtemisCourseLink(courseId, url))
        }

    suspend fun disconnect(source: Source) {
        call<Unit>(HttpMethod.Delete, connector(source), null)
    }

    suspend fun syncNow(source: Source): ConnectorInfo = call(HttpMethod.Post, connector(source) + "/sync", ConnectorInfo.serializer())

    suspend fun tumLiveWatch(
        slug: String,
        streamId: Long,
    ): Watch = call(HttpMethod.Get, Paths.tumLiveWatch(slug, streamId), Watch.serializer())

    suspend fun calendarFeed(): CalendarFeed = call(HttpMethod.Get, Paths.CALENDAR_FEED, CalendarFeed.serializer())

    /** A new subscription link; any older one stops working. */
    suspend fun newCalendarFeed(): CalendarFeed = call(HttpMethod.Post, Paths.CALENDAR_FEED, CalendarFeed.serializer())

    suspend fun deleteCalendarFeed() {
        call<Unit>(HttpMethod.Delete, Paths.CALENDAR_FEED, null)
    }

    /** The server's build. Needs no token, so it works while signed out. */
    suspend fun version(): VersionInfo = public(base, Paths.VERSION, VersionInfo.serializer())

    /** Where to sign in for the server at [server] (not necessarily the current one). Needs no token. */
    suspend fun authConfig(server: String = base): AuthConfig = public(server.trimEnd('/'), Paths.AUTH_CONFIG, AuthConfig.serializer())

    private suspend fun <T> public(
        server: String,
        path: String,
        serializer: KSerializer<T>,
    ): T {
        val res = http.get(server + path)
        val text = res.bodyAsText()
        if (!res.status.isSuccess()) throw ApiError(res.status.value, null)
        return ModelJson.decodeFromString(serializer, text)
    }

    private fun connector(source: Source) = "${Paths.CONNECTORS}/${source.name.lowercase()}"

    private fun <T> HttpRequestBuilder.json(
        serializer: KSerializer<T>,
        value: T,
    ) {
        contentType(ContentType.Application.Json)
        setBody(ModelJson.encodeToString(serializer, value))
    }

    private suspend fun <T> call(
        method: HttpMethod,
        path: String,
        serializer: KSerializer<T>?,
        configure: HttpRequestBuilder.() -> Unit = {},
    ): T {
        suspend fun send() =
            http.request(base + path) {
                this.method = method
                bearerAuth(token())
                configure()
            }
        var res = send()
        if (res.status == HttpStatusCode.Unauthorized) {
            renew()
            res = send()
            if (res.status == HttpStatusCode.Unauthorized) reject()
        }
        val text = res.bodyAsText()
        if (!res.status.isSuccess()) {
            throw ApiError(res.status.value, runCatching { ModelJson.decodeFromString(Problem.serializer(), text) }.getOrNull())
        }
        @Suppress("UNCHECKED_CAST")
        return if (serializer == null || res.status == HttpStatusCode.NoContent) Unit as T else ModelJson.decodeFromString(serializer, text)
    }
}
