package app.uniplaner.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import javafx.application.Platform
import javafx.embed.swing.JFXPanel
import javafx.scene.Scene
import javafx.scene.layout.StackPane
import javafx.scene.media.Media
import javafx.scene.media.MediaPlayer
import javafx.scene.media.MediaView
import javafx.scene.paint.Color
import javafx.util.Duration
import kotlinx.coroutines.delay

/**
 * JavaFX Media, shipped with the app like the login window's WebView. It plays TUM Live's HLS (MPEG-TS,
 * H.264 and AAC) directly; checked with a real 1080p recording, including seeking.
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
    SwingPanel(factory = { fx.panel }, modifier = modifier)
}

private class FxVideo(
    url: String,
    startSec: Double,
    rate: Float,
) : VideoPlayer {
    // Creating a JFXPanel starts the JavaFX toolkit; closing the player must not stop it again.
    val panel = JFXPanel().also { Platform.setImplicitExit(false) }

    @Volatile private var player: MediaPlayer? = null

    @Volatile var snapshot = Playback()
        private set

    init {
        Platform.runLater {
            val media = Media(url)
            val p = MediaPlayer(media)
            val view = MediaView(p).apply { isPreserveRatio = true }
            val root = StackPane(view).apply { style = "-fx-background-color: black;" }
            view.fitWidthProperty().bind(root.widthProperty())
            view.fitHeightProperty().bind(root.heightProperty())
            panel.scene = Scene(root, Color.BLACK)
            p.rate = rate.toDouble()
            p.setOnReady {
                if (startSec > 0) p.seek(Duration.seconds(startSec))
                p.play()
            }
            p.currentTimeProperty().addListener { _, _, _ -> update(p) }
            p.statusProperty().addListener { _, _, _ -> update(p) }
            p.setOnError { snapshot = snapshot.copy(error = p.error?.message ?: "cannot play", buffering = false) }
            player = p
        }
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
            player?.dispose()
            player = null
        }
}

private const val POLL_MS = 250L
