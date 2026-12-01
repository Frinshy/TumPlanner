package app.tumplanner.server.connectors

import app.tumplanner.shared.model.Source
import app.tumplanner.shared.sync.SyncRecord
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import kotlinx.serialization.json.JsonObject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/**
 * What one sync produced: for each collection, the full set of records this connector owns, by id.
 * [mayBeEmpty]: collections where an empty result is real (a new semester without recordings yet).
 */
data class SyncOutput(
    val collections: Map<String, Map<String, JsonObject>>,
    val mayBeEmpty: Set<String> = emptySet(),
)

/** The stored credential no longer works; the user has to reconnect. */
class NeedsReauth(
    msg: String,
) : Exception(msg)

interface Connector {
    val source: Source
    val interval: Duration get() = 3.hours

    /** Bump when the output of [sync] changes shape or meaning; stored rows from older versions re-sync on startup. */
    val version: Int get() = 1

    /** The form the secret is stored in (e.g. `jwt=abc` becomes `abc`). */
    fun normalize(secret: String): String = secret.trim()

    /** Returns why [secret] cannot be accepted, or null. Called before the secret is stored. */
    fun validate(secret: String): String?

    suspend fun sync(secret: String): SyncOutput

    /** User fields this connector forwards to the source before each sync, per collection. */
    val writeBack: Map<String, Set<String>> get() = emptyMap()

    /** Sends user edits in [records] (see [writeBack]) to the source. Returns the ids that went through. */
    suspend fun writeBack(
        secret: String,
        records: List<SyncRecord>,
    ): Set<String> = emptySet()
}

/**
 * Accepts only https URLs on [host] with [pathPrefix]. User-supplied URLs are fetched by the server,
 * so anything else could point it at internal services.
 */
fun checkUrl(
    raw: String,
    host: String,
    pathPrefix: String,
): String? {
    val url = runCatching { Url(raw.trim()) }.getOrNull() ?: return "not a URL"
    return when {
        url.protocol.name != "https" -> "must be https"
        url.host != host -> "must be on $host"
        !url.encodedPath.startsWith(pathPrefix) -> "must start with https://$host$pathPrefix"
        else -> null
    }
}

/** GET with redirects off (see [checkUrl]) and a size limit. Maps 401/403 to [NeedsReauth]. */
suspend fun HttpClient.fetchText(url: String): String {
    val res: HttpResponse = get(url) { header("Accept", "text/calendar, application/xml, */*") }
    when {
        res.status == HttpStatusCode.Unauthorized || res.status == HttpStatusCode.Forbidden -> throw NeedsReauth("HTTP ${res.status.value}")
        res.status.value !in OK_RANGE -> error("HTTP ${res.status.value}")
    }
    val body = res.bodyAsText()
    check(body.length <= MAX_BODY) { "response too large" }
    return body
}

/**
 * [text] with the query and fragment of every URL in it cut off. Ktor puts the full request URL in some exception
 * messages (timeouts), and the Moodle, Artemis and TUMonline URLs carry the user's token in the query.
 */
fun redactUrls(text: String): String = URL_QUERY.replace(text) { it.groupValues[1] + "?…" }

private val URL_QUERY = Regex("""(https?://[^\s?#\]]+)[?#][^\s\],]*""")
private val OK_RANGE = 200..299
private const val MAX_BODY = 10_000_000
