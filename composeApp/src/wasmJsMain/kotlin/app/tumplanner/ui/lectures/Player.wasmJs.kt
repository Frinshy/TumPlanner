@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package app.tumplanner.ui.lectures

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.HtmlElementView
import kotlinx.browser.document
import kotlinx.coroutines.delay
import org.w3c.dom.HTMLMediaElement
import org.w3c.dom.HTMLVideoElement

/** hls.js (the npm package's default export). */
@JsModule("hls.js")
external class Hls : JsAny {
    fun loadSource(url: String)

    fun attachMedia(media: HTMLMediaElement)

    fun destroy()

    companion object {
        fun isSupported(): Boolean
    }
}

/**
 * An HTML `<video>` over the canvas. Safari plays HLS itself; other browsers go through hls.js. TUM Live's edge
 * sends `Access-Control-Allow-Origin: *`, so the web app can load the playlist and segments.
 */
@Composable
actual fun VideoSurface(
    url: String,
    title: String,
    subtitle: String,
    startSec: Double,
    rate: Float,
    modifier: Modifier,
    onPlayer: (VideoPlayer) -> Unit,
    onState: (Playback) -> Unit,
) {
    val web = remember { WebVideo(url, startSec) }
    LaunchedEffect(web, rate) { web.video.playbackRate = rate.toDouble() }
    LaunchedEffect(web) {
        onPlayer(web)
        while (true) {
            onState(web.snapshot())
            delay(POLL_MS)
        }
    }
    HtmlElementView(factory = { web.video }, modifier = modifier, onRelease = { web.dispose() })
}

private class WebVideo(
    url: String,
    startSec: Double,
) : VideoPlayer {
    val video = (document.createElement("video") as HTMLVideoElement)
    private var hls: Hls? = null
    private var failure: String? = null

    init {
        video.style.width = "100%"
        video.style.height = "100%"
        video.style.backgroundColor = "black"
        video.setAttribute("playsinline", "")
        video.addEventListener("loadedmetadata", {
            if (startSec > 0) video.currentTime = startSec
            video.play()
        })
        video.addEventListener("error", { failure = "media error ${video.error?.code ?: 0}" })
        if (playsHlsNatively(video)) {
            video.src = url
        } else if (Hls.isSupported()) {
            hls =
                Hls().also {
                    it.loadSource(url)
                    it.attachMedia(video)
                }
        } else {
            failure = "this browser cannot play HLS"
        }
    }

    fun snapshot() =
        Playback(
            positionSec = video.currentTime,
            durationSec = video.duration.takeIf { it.isFinite() && it > 0 } ?: 0.0,
            playing = !video.paused && !video.ended,
            buffering = failure == null && video.readyState < HAVE_FUTURE_DATA,
            error = failure,
        )

    override fun play() {
        video.play()
    }

    override fun pause() = video.pause()

    override fun seek(sec: Double) {
        video.currentTime = sec
    }

    fun dispose() {
        hls?.destroy()
        hls = null
        video.pause()
        video.removeAttribute("src")
        video.load()
    }
}

private fun playsHlsNatively(video: HTMLVideoElement): Boolean = js("video.canPlayType('application/vnd.apple.mpegurl') !== ''")

private const val HAVE_FUTURE_DATA: Short = 3
private const val POLL_MS = 250L
