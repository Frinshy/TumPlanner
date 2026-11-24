package app.uniplaner.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.sun.media.jfxmedia.control.VideoDataBuffer
import com.sun.media.jfxmedia.control.VideoFormat
import com.sun.media.jfxmedia.events.NewFrameEvent
import com.sun.media.jfxmedia.events.VideoRendererListener
import javafx.application.Platform
import javafx.scene.media.Media
import javafx.scene.media.MediaPlayer
import javafx.util.Duration
import kotlinx.coroutines.delay
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * JavaFX Media, shipped with the app like the login window's WebView. It plays TUM Live's HLS (MPEG-TS, H.264 and
 * AAC) directly. The frames are copied out of the decoder and drawn by Compose, not shown in a Swing panel: a Swing
 * panel always covers Compose (on Linux even with interop blending), so nothing could be drawn over the video.
 */
@Composable
actual fun VideoSurface(
    url: String,
    startSec: Double,
    rate: Float,
    modifier: Modifier,
    onPlayer: (VideoPlayer) -> Unit,
    onState: (Playback) -> Unit,
) {
    val fx = remember { FxVideo(url, startSec, rate) }
    DisposableEffect(fx) { onDispose { fx.dispose() } }
    LaunchedEffect(fx, rate) { fx.rate(rate) }
    LaunchedEffect(fx) {
        onPlayer(fx)
        while (true) {
            onState(fx.snapshot)
            delay(POLL_MS)
        }
    }
    val bitmap = remember { Bitmap() }
    val image = remember(bitmap) { bitmap.asComposeImageBitmap() }
    var shown by remember { mutableIntStateOf(0) }
    DisposableEffect(bitmap) { onDispose { bitmap.close() } }
    // Take the newest decoded frame once per display frame; older ones were skipped by the decoder thread.
    LaunchedEffect(fx) {
        while (true) {
            withFrameNanos { }
            val f = fx.takeFrame() ?: continue
            val info = ImageInfo(f.width, f.height, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
            if (bitmap.width != f.width || bitmap.height != f.height) bitmap.allocPixels(info)
            bitmap.installPixels(info, f.bytes, f.stride)
            fx.recycle(f)
            shown++
        }
    }
    Canvas(modifier) {
        if (shown == 0 || bitmap.width == 0) return@Canvas
        // Fit the frame into the box, keeping its aspect ratio.
        val scale = min(size.width / bitmap.width, size.height / bitmap.height)
        val w = (bitmap.width * scale).roundToInt()
        val h = (bitmap.height * scale).roundToInt()
        val at = Offset((size.width - w) / 2, (size.height - h) / 2)
        drawImage(
            image,
            srcSize = IntSize(bitmap.width, bitmap.height),
            dstOffset = IntOffset(at.x.roundToInt(), at.y.roundToInt()),
            dstSize = IntSize(w, h),
            filterQuality = FilterQuality.Medium,
        )
    }
}

/** One decoded frame as premultiplied BGRA rows. */
private class Frame(
    val bytes: ByteArray,
    val width: Int,
    val height: Int,
    val stride: Int,
)

private class FxVideo(
    url: String,
    startSec: Double,
    rate: Float,
) : VideoPlayer {
    @Volatile private var player: MediaPlayer? = null

    @Volatile var snapshot = Playback()
        private set

    private val latest = AtomicReference<Frame?>(null)

    /** Spent frame buffers, so a playing video does not allocate a new one per frame. */
    private val spare = ArrayBlockingQueue<ByteArray>(SPARE_BUFFERS)

    private val frames =
        object : VideoRendererListener {
            override fun videoFrameUpdated(e: NewFrameEvent) {
                val src = e.frameData ?: return
                val bgra = if (src.format == VideoFormat.BGRA_PRE) src else src.convertToFormat(VideoFormat.BGRA_PRE) ?: return
                try {
                    copy(bgra)
                } finally {
                    if (bgra !== src) bgra.releaseFrame()
                }
            }

            override fun releaseVideoFrames() = Unit
        }

    init {
        startToolkit()
        Platform.runLater {
            val p = MediaPlayer(Media(url))
            p.rate = rate.toDouble()
            p.setOnReady {
                jfxPlayer(p)?.videoRenderControl?.addVideoRendererListener(frames)
                if (startSec > 0) p.seek(Duration.seconds(startSec))
                p.play()
            }
            p.currentTimeProperty().addListener { _, _, _ -> update(p) }
            p.statusProperty().addListener { _, _, _ -> update(p) }
            p.setOnError { snapshot = snapshot.copy(error = p.error?.message ?: "cannot play", buffering = false) }
            player = p
        }
    }

    private fun copy(frame: VideoDataBuffer) {
        val stride = frame.getStrideForPlane(VideoDataBuffer.PACKED_FORMAT_PLANE)
        val size = stride * frame.height
        val bytes = spare.poll()?.takeIf { it.size == size } ?: ByteArray(size)
        frame
            .getBufferForPlane(VideoDataBuffer.PACKED_FORMAT_PLANE)
            .duplicate()
            .apply { rewind() }
            .get(bytes, 0, size)
        latest.getAndSet(Frame(bytes, frame.width, frame.height, stride))?.let { recycle(it) }
    }

    fun takeFrame(): Frame? = latest.getAndSet(null)

    fun recycle(f: Frame) {
        spare.offer(f.bytes)
    }

    private fun update(p: MediaPlayer) {
        val status = p.status
        snapshot =
            Playback(
                positionSec = p.currentTime.toSeconds(),
                durationSec = p.totalDuration?.toSeconds()?.takeIf { it.isFinite() && it > 0 } ?: 0.0,
                playing = status == MediaPlayer.Status.PLAYING,
                buffering = status == MediaPlayer.Status.STALLED || status == MediaPlayer.Status.UNKNOWN,
                error = p.error?.message,
            )
    }

    override fun play() = Platform.runLater { player?.play() }

    override fun pause() = Platform.runLater { player?.pause() }

    override fun seek(sec: Double) = Platform.runLater { player?.seek(Duration.seconds(sec)) }

    fun rate(r: Float) = Platform.runLater { player?.rate = r.toDouble() }

    fun dispose() =
        Platform.runLater {
            player?.let { p -> jfxPlayer(p)?.videoRenderControl?.removeVideoRendererListener(frames) }
            player?.dispose()
            player = null
        }
}

/** The decoder behind a JavaFX MediaPlayer: the same hook JavaFX's own MediaView takes its frames from. */
private fun jfxPlayer(p: MediaPlayer): com.sun.media.jfxmedia.MediaPlayer? =
    runCatching {
        MediaPlayer::class.java
            .getDeclaredMethod("retrieveJfxPlayer")
            .apply { isAccessible = true }
            .invoke(p) as? com.sun.media.jfxmedia.MediaPlayer
    }.getOrNull()

/** Starts JavaFX once; the login window may have started it already. Closing the player must not stop it. */
private fun startToolkit() {
    Platform.setImplicitExit(false)
    try {
        Platform.startup {}
    } catch (
        @Suppress("SwallowedException") e: IllegalStateException,
    ) {
        // Already running.
    }
}

private const val POLL_MS = 250L
private const val SPARE_BUFFERS = 3
