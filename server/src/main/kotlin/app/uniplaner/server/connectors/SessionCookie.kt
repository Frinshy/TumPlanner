package app.uniplaner.server.connectors

import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import io.ktor.http.parseServerSetCookieHeader
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.util.Base64

/**
 * A pasted `jwt` session cookie (TUM Live, Artemis). The user copies it from the browser after logging in there,
 * so their password and 2FA never touch UniPlaner. Accepts the bare value or `jwt=<value>`.
 */
object SessionCookie {
    private val JWT = Regex("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+")
    private const val NAME = "jwt"
    private const val MAX_LEN = 8_192

    fun normalize(raw: String): String =
        raw
            .trim()
            .removePrefix("$NAME=")
            .substringBefore(';')
            .trim()

    /** Why [raw] is not a usable session cookie, or null. */
    fun problem(
        raw: String,
        now: Long = System.currentTimeMillis(),
    ): String? {
        val v = normalize(raw)
        val exp = expiry(v)
        return when {
            v.length > MAX_LEN || !JWT.matches(v) -> "expected the value of the \"jwt\" cookie (three parts separated by dots)"
            exp != null && exp <= now -> "this session has already expired; log in again and copy the new cookie"
            else -> null
        }
    }

    /** The `exp` claim in epoch ms, if the payload has one. */
    fun expiry(value: String): Long? =
        runCatching {
            val payload = String(Base64.getUrlDecoder().decode(value.split('.')[1].trimEnd('=')))
            Json
                .parseToJsonElement(payload)
                .jsonObject["exp"]
                ?.jsonPrimitive
                ?.longOrNull
                ?.times(MS)
        }.getOrNull()

    /** Throws [NeedsReauth] when the stored session is past its expiry, before bothering the source. */
    fun requireLive(
        value: String,
        source: String,
        now: Long = System.currentTimeMillis(),
    ) {
        expiry(value)?.let { if (it <= now) throw NeedsReauth("$source session expired; log in there again and paste the new cookie") }
    }

    fun header(value: String): String = "$NAME=$value"

    /** A renewed cookie the source sent back, if any. An empty value means the source ended the session. */
    fun renewed(res: HttpResponse): String? =
        res.headers
            .getAll(HttpHeaders.SetCookie)
            .orEmpty()
            .map { parseServerSetCookieHeader(it) }
            .firstOrNull { it.name == NAME }
            ?.value
            ?.takeIf { JWT.matches(it) }

    private const val MS = 1000L
}
