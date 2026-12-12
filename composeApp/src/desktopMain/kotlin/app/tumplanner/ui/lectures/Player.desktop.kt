package app.tumplanner.ui.lectures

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
import kotlinx.coroutines.delay
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * libmpv (see [MpvVideo]), shipped with the app as a single native library. It plays TUM Live's HLS directly, and
 * because mpv time-stretches audio at higher speeds, the voice keeps its pitch. Frames come out of mpv's software
 * renderer and are drawn by Compose, not shown in a native window: a native video window always covers Compose
 * (on Linux even with interop blending), so nothing could be drawn over the video.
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
    // libmpv is built without TLS and cannot open https itself; play through the localhost proxy (see HttpsProxy).
    val playUrl = remember(url) { HttpsProxy.wrap(url) }
    val mpv = remember(playUrl) { MpvVideo(playUrl, startSec, rate) }
    DisposableEffect(mpv) { onDispose { mpv.dispose() } }
    LaunchedEffect(mpv, rate) { mpv.rate(rate) }
    LaunchedEffect(mpv) {
        onPlayer(mpv)
        while (true) {
            onState(mpv.snapshot)
            delay(POLL_MS)
        }
    }
    val bitmap = remember { Bitmap() }
    val image = remember(bitmap) { bitmap.asComposeImageBitmap() }
    var shown by remember { mutableIntStateOf(0) }
    DisposableEffect(bitmap) { onDispose { bitmap.close() } }
    // Take the newest rendered frame once per display frame; older ones were skipped by the mpv thread.
    LaunchedEffect(mpv) {
        while (true) {
            withFrameNanos { }
            val f = mpv.takeFrame() ?: continue
            val info = ImageInfo(f.width, f.height, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
            if (bitmap.width != f.width || bitmap.height != f.height) bitmap.allocPixels(info)
            bitmap.installPixels(info, f.bytes, f.stride)
            mpv.recycle(f)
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

private const val POLL_MS = 250L
