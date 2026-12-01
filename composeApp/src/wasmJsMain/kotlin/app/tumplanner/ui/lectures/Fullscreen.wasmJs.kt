@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package app.tumplanner.ui.lectures

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.browser.document
import org.w3c.dom.events.Event

/** The browser draws the video element above the app canvas; the controls go under it. */
actual val videoOverlay: Boolean = false

/** The whole page goes fullscreen, so the app's layout (video plus control bar) fills the screen. */
@Composable
actual fun FullscreenEffect(onExit: () -> Unit) {
    val exit by rememberUpdatedState(onExit)
    DisposableEffect(Unit) {
        enterFullscreen()
        // The browser's own Escape leaves fullscreen without asking the app.
        val listener: (Event) -> Unit = { if (!isFullscreen()) exit() }
        document.addEventListener("fullscreenchange", listener)
        onDispose {
            document.removeEventListener("fullscreenchange", listener)
            if (isFullscreen()) leaveFullscreen()
        }
    }
}

/** The browser offers its own picture-in-picture on the video element. */
@Composable
actual fun pictureInPicture(playing: Boolean): Boolean = false

private fun enterFullscreen(): Unit =
    js("{ if (document.documentElement.requestFullscreen) document.documentElement.requestFullscreen().catch(function () {}); }")

private fun leaveFullscreen(): Unit = js("{ document.exitFullscreen().catch(function () {}); }")

private fun isFullscreen(): Boolean = js("document.fullscreenElement != null")
