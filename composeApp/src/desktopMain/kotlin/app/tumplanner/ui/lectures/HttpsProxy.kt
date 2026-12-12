package app.tumplanner.ui.lectures

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.Executors

/**
 * A localhost HTTP proxy in front of libmpv. The bundled libmpv (mpv-natives) is built without TLS, so it cannot
 * open https:// URLs itself ("No protocol handler found to open URL https://…") — and TUM Live's HLS playlists are
 * https, so every lecture spun on the loading indicator forever. The JVM has TLS, so mpv instead loads
 * `http://127.0.0.1:<port>/proxy/<host>/<path>?<query>` and this proxy fetches the https:// upstream for it.
 *
 * Relative URIs in an HLS playlist resolve against the playlist's proxy URL, so segments and sub-playlists keep
 * flowing through the proxy untouched; absolute http(s) URIs and `URI="…"` attributes (keys, maps) are rewritten
 * into proxy URLs as well. Range requests are forwarded, so seeking works.
 */
internal object HttpsProxy {
    private val server: HttpServer by lazy { start() }

    private val client =
        HttpClient
            .newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build()

    /** The URL mpv loads for [upstream]; non-https URLs pass through unchanged. */
    fun wrap(upstream: String): String {
        if (!upstream.startsWith("https://")) return upstream
        return "http://127.0.0.1:${server.address.port}/proxy/${upstream.removePrefix("https://")}"
    }

    private fun start(): HttpServer {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        s.executor =
            Executors.newCachedThreadPool { r ->
                Thread(r, "https-proxy").apply { isDaemon = true }
            }
        s.createContext("/proxy/") { ex ->
            try {
                val raw = ex.requestURI
                val target = "https://" + raw.rawPath.removePrefix("/proxy/") + (raw.rawQuery?.let { "?$it" } ?: "")
                proxy(ex, target)
            } catch (e: Exception) {
                runCatching { ex.sendResponseHeaders(502, -1) }
                ex.close()
            }
        }
        s.start()
        return s
    }

    private fun proxy(
        ex: HttpExchange,
        target: String,
    ) {
        val b =
            HttpRequest
                .newBuilder(URI(target))
                .timeout(Duration.ofSeconds(60))
                .header("User-Agent", USER_AGENT)
                .GET()
        ex.requestHeaders.getFirst("Range")?.let { b.header("Range", it) }
        val resp = client.send(b.build(), HttpResponse.BodyHandlers.ofInputStream())
        try {
            val headers = ex.responseHeaders
            for (name in FORWARDED) {
                resp.headers().firstValue(name).ifPresent { headers.add(name, it) }
            }
            if (isPlaylist(target, resp)) {
                val text = resp.body().use { it.readBytes().toString(Charsets.UTF_8) }
                val bytes = rewritePlaylist(text, URI(target)).toByteArray(Charsets.UTF_8)
                headers.set("Content-Type", PLAYLIST_TYPE)
                ex.sendResponseHeaders(resp.statusCode(), bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            } else {
                val len =
                    resp
                        .headers()
                        .firstValue("Content-Length")
                        .map(String::toLong)
                        .orElse(-1L)
                ex.sendResponseHeaders(resp.statusCode(), len)
                resp.body().use { input -> ex.responseBody.use { out -> input.copyTo(out) } }
            }
        } finally {
            ex.close()
        }
    }

    private fun isPlaylist(
        target: String,
        resp: HttpResponse<*>,
    ): Boolean {
        val type = resp.headers().firstValue("Content-Type").orElse("")
        return type.contains("mpegurl") || type.contains("m3u8") || target.substringBefore('?').endsWith(".m3u8")
    }

    /** Every URI line and every `URI="…"` attribute becomes an absolute proxy URL. */
    private fun rewritePlaylist(
        text: String,
        base: URI,
    ): String =
        text
            .lineSequence()
            .map { line ->
                val t = line.trim()
                when {
                    t.isEmpty() -> line
                    t.startsWith("#") ->
                        URI_ATTR.replace(t) { m ->
                            """URI="${wrapResolved(base, m.groupValues[1])}""""
                        }
                    else -> wrapResolved(base, t)
                }
            }.joinToString("\n") + "\n"

    private fun wrapResolved(
        base: URI,
        uri: String,
    ): String {
        val abs = runCatching { base.resolve(uri).toASCIIString() }.getOrDefault(uri)
        return wrap(abs)
    }

    private const val USER_AGENT = "Mozilla/5.0 (X11; Linux x86_64) TumPlanner"
    private const val PLAYLIST_TYPE = "application/vnd.apple.mpegurl"
    private val URI_ATTR = Regex("""URI="([^"]+)""")
    private val FORWARDED =
        listOf("Content-Type", "Content-Length", "Accept-Ranges", "Content-Range", "Cache-Control", "ETag", "Last-Modified")
}
