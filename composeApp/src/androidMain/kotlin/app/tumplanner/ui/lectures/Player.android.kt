package app.tumplanner.ui.lectures

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.ui.PlayerView
import app.tumplanner.data.Recordings
import kotlinx.coroutines.delay

/**
 * Media3 ExoPlayer with its HLS module; our own controls sit below, so the view shows none. A media session tells
 * the system what plays, so it shows media controls and can float the video in picture-in-picture.
 */
@OptIn(UnstableApi::class)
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
    val context = LocalContext.current
    val exo =
        remember {
            ExoPlayer
                .Builder(context)
                // Saved recordings play from disk ([Recordings]); everything else streams as before.
                .setMediaSourceFactory(DefaultMediaSourceFactory(Recordings.get(context).readOnly))
                // Lecture audio: takes audio focus (pauses music, ducks for calls) and pauses when headphones unplug.
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(),
                    true,
                ).setHandleAudioBecomingNoisy(true)
                .build()
                .apply {
                    setMediaItem(
                        MediaItem
                            .Builder()
                            .setUri(url)
                            .setMimeType(MimeTypes.APPLICATION_M3U8)
                            .setMediaMetadata(
                                MediaMetadata
                                    .Builder()
                                    .setTitle(title)
                                    .setArtist(subtitle)
                                    .build(),
                            ).build(),
                    )
                    seekTo((startSec * MS).toLong())
                    prepare()
                    playWhenReady = true
                }
        }
    DisposableEffect(exo) {
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val session =
            MediaSession
                .Builder(context, exo)
                .setId(url)
                .apply {
                    // Tapping the media notification opens the app.
                    open?.let {
                        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                        setSessionActivity(PendingIntent.getActivity(context, 0, it, flags))
                    }
                }.build()
        PlaybackService.session = session
        val service = Intent(context, PlaybackService::class.java)
        context.startService(service)
        onDispose {
            if (PlaybackService.session === session) {
                PlaybackService.session = null
                context.stopService(service)
            }
            session.release()
            exo.release()
        }
    }
    // Leaving the app pauses (picture-in-picture keeps it running: that only pauses the activity); coming back does
    // not start it again by itself.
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

/**
 * Going home while a video plays floats it in a picture-in-picture window. Android 12+ enters it by itself (auto
 * enter, with the smooth animation); older versions enter on the user-leave hint.
 */
@Composable
actual fun pictureInPicture(playing: Boolean): Boolean {
    val activity = LocalContext.current.activity() as? ComponentActivity ?: return false
    if (!activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return false
    var inPip by remember { mutableStateOf(activity.isInPictureInPictureMode) }
    val latest by rememberUpdatedState(playing)
    DisposableEffect(activity) {
        val onMode = Consumer<PictureInPictureModeChangedInfo> { inPip = it.isInPictureInPictureMode }
        val onLeave = Runnable { if (latest && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) activity.enterPip() }
        activity.addOnPictureInPictureModeChangedListener(onMode)
        activity.addOnUserLeaveHintListener(onLeave)
        onDispose {
            activity.removeOnPictureInPictureModeChangedListener(onMode)
            activity.removeOnUserLeaveHintListener(onLeave)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) activity.setPictureInPictureParams(pipParams(autoEnter = false))
        }
    }
    LaunchedEffect(activity, playing) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) activity.setPictureInPictureParams(pipParams(autoEnter = playing))
    }
    return inPip
}

private fun ComponentActivity.enterPip() {
    // Some devices report the feature but refuse (PiP turned off for the app in settings).
    runCatching { enterPictureInPictureMode(pipParams(autoEnter = true)) }
}

// shortcut: fixed 16:9 window, TUM Live recordings are 16:9; read the video size if other ratios show up.
private fun pipParams(autoEnter: Boolean): PictureInPictureParams =
    PictureInPictureParams
        .Builder()
        .setAspectRatio(Rational(16, 9))
        .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setAutoEnterEnabled(autoEnter).setSeamlessResizeEnabled(false) }
        .build()

private const val MS = 1000.0
private const val POLL_MS = 250L
