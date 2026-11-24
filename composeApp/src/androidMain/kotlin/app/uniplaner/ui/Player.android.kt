package app.uniplaner.ui

import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

/** Media3 ExoPlayer with its HLS module; our own controls sit below, so the view shows none. */
@OptIn(UnstableApi::class)
@Composable
actual fun VideoSurface(
    url: String,
    startSec: Double,
    rate: Float,
    modifier: Modifier,
    onPlayer: (VideoPlayer) -> Unit,
    onState: (Playback) -> Unit,
) {
    val context = LocalContext.current
    val exo =
        remember {
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(
                    MediaItem
                        .Builder()
                        .setUri(url)
                        .setMimeType(MimeTypes.APPLICATION_M3U8)
                        .build(),
                )
                seekTo((startSec * MS).toLong())
                prepare()
                playWhenReady = true
            }
        }
    DisposableEffect(exo) { onDispose { exo.release() } }
    // Leaving the app pauses; coming back does not start it again by itself.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(exo, lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) exo.pause() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(exo, rate) { exo.setPlaybackSpeed(rate) }
    LaunchedEffect(exo) {
        onPlayer(
            object : VideoPlayer {
                override fun play() = exo.play()

                override fun pause() = exo.pause()

                override fun seek(sec: Double) = exo.seekTo((sec * MS).toLong())
            },
        )
        while (true) {
            onState(
                Playback(
                    positionSec = exo.currentPosition / MS,
                    durationSec = exo.duration.takeIf { it > 0 }?.let { it / MS } ?: 0.0,
                    playing = exo.isPlaying,
                    buffering = exo.playbackState == Player.STATE_BUFFERING || exo.playbackState == Player.STATE_IDLE,
                    error = exo.playerError?.message,
                ),
            )
            delay(POLL_MS)
        }
    }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                keepScreenOn = true
                player = exo
            }
        },
    )
}

private const val MS = 1000.0
private const val POLL_MS = 250L
