package app.uniplaner.server

import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Short-lived, unguessable links for files the server fetches on the user's behalf (Artemis slides). The system
 * PDF viewer or browser opens them without our login, so the random token is the only credential: it lasts
 * [ttlMs] and is kept in memory only (a restart ends every link).
 */
class FileLinks(
    private val ttlMs: Long = TTL_MS,
    private val now: () -> Long = System::currentTimeMillis,
) {
    data class Target(
        val user: UUID,
        val artemisUnit: Long,
    )

    private class Entry(
        val target: Target,
        val expiresAt: Long,
    )

    private val links = ConcurrentHashMap<String, Entry>()
    private val random = SecureRandom()

    /** Returns the token and when it expires. */
    fun create(target: Target): Pair<String, Long> {
        val t = now()
        links.values.removeIf { it.expiresAt <= t }
        val bytes = ByteArray(TOKEN_BYTES).also(random::nextBytes)
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        val expires = t + ttlMs
        links[token] = Entry(target, expires)
        return token to expires
    }

    fun resolve(token: String): Target? = links[token]?.takeIf { it.expiresAt > now() }?.target

    private companion object {
        const val TTL_MS = 10 * 60_000L
        const val TOKEN_BYTES = 32
    }
}
