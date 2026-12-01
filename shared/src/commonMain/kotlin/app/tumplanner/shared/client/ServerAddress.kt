package app.tumplanner.shared.client

/**
 * A server address as the user edits it: [address] without the port (scheme, host and optional path) and [port]
 * ("" for the scheme's default).
 */
data class ServerAddress(
    val address: String,
    val port: String,
) {
    /**
     * The full URL. No scheme means http://. A [port] replaces any port written in [address].
     * Throws [IllegalArgumentException] with a message for the user if the input is not usable.
     */
    fun toUrl(): String {
        val parsed = parse(address)
        val p = port.trim().ifEmpty { parsed.port }
        if (p.isNotEmpty()) {
            val n = p.toIntOrNull()
            require(n != null && n in 1..MAX_PORT) { "The port must be a number from 1 to $MAX_PORT" }
        }
        return parsed.scheme + "://" + parsed.host + (if (p.isEmpty()) "" else ":$p") + parsed.path
    }

    companion object {
        /** Splits a stored server URL into the two fields. */
        fun of(url: String): ServerAddress {
            val parsed = parse(url)
            return ServerAddress(parsed.scheme + "://" + parsed.host + parsed.path, parsed.port)
        }

        /**
         * Whether traffic to [url] is safe from others on the network: https, or plain http that never leaves this
         * device (localhost). Plain http to anything else sends passwords and tokens readable by anyone on the way.
         */
        fun isEncrypted(url: String): Boolean {
            val parsed = runCatching { parse(url) }.getOrNull() ?: return false
            return parsed.scheme == "https" || parsed.host.lowercase() in LOOPBACK || parsed.host.startsWith("127.")
        }

        private val LOOPBACK = setOf("localhost", "[::1]")
        private const val MAX_PORT = 65535

        private class Parts(
            val scheme: String,
            val host: String,
            val port: String,
            val path: String,
        )

        private fun parse(input: String): Parts {
            val text = input.trim().trimEnd('/')
            val schemeEnd = text.indexOf("://")
            val scheme = if (schemeEnd < 0) "http" else text.substring(0, schemeEnd).lowercase()
            require(scheme == "http" || scheme == "https") { "The address must start with http:// or https://" }
            val rest = if (schemeEnd < 0) text else text.substring(schemeEnd + 3)
            val slash = rest.indexOf('/')
            val authority = if (slash < 0) rest else rest.substring(0, slash)
            val path = if (slash < 0) "" else rest.substring(slash)
            // IPv6 hosts are bracketed: [::1]:8080.
            val colon =
                if (authority.startsWith("[")) {
                    authority.indexOf("]:").let { if (it < 0) -1 else it + 1 }
                } else {
                    authority.lastIndexOf(':')
                }
            val host = if (colon < 0) authority else authority.substring(0, colon)
            val port = if (colon < 0) "" else authority.substring(colon + 1)
            require(host.isNotEmpty() && host.none { it.isWhitespace() }) { "Enter a server address, for example 192.168.1.10" }
            return Parts(scheme, host, port, path)
        }
    }
}
