package app.tumplanner.ui.lectures

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.window.WindowPlacement
import app.tumplanner.ui.shell.isMac
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent

/** The app window, so the player can make it fullscreen. Set in `main`. */
val LocalAppWindow = staticCompositionLocalOf<ComposeWindow?> { null }

/** Frames are drawn by Compose (see [VideoSurface]), so anything can go over them. */
actual val videoOverlay: Boolean = true

/**
 * Fullscreen through the screen device, not `WindowState.placement`: no placement means "leave fullscreen and keep
 * the rest". `Maximized` does not leave fullscreen at all and `Floating` also un-maximizes the window. The device
 * only drops the fullscreen state, and the window manager restores the window as it was, maximized or not.
 * The window manager's own key (F11, a title bar button) can leave fullscreen too; [onExit] keeps the player in step.
 */
@Composable
actual fun FullscreenEffect(onExit: () -> Unit) {
    val window = LocalAppWindow.current ?: return
    val exit by rememberUpdatedState(onExit)
    DisposableEffect(window) {
        var entered = false
        val listener =
            object : ComponentAdapter() {
                override fun componentResized(e: ComponentEvent) {
                    if (window.isFullscreen()) {
                        entered = true
                    } else if (entered) {
                        entered = false
                        exit()
                    }
                }
            }
        window.setFullscreen(true)
        window.addComponentListener(listener)
        onDispose {
            window.removeComponentListener(listener)
            window.setFullscreen(false)
        }
    }
}

/** No picture-in-picture on desktop. */
@Composable
actual fun pictureInPicture(playing: Boolean): Boolean = false

private fun ComposeWindow.isFullscreen() = placement == WindowPlacement.Fullscreen

private fun ComposeWindow.setFullscreen(on: Boolean) {
    if (isFullscreen() == on) return
    if (isMac) {
        // macOS has its own fullscreen space; Compose drives it natively and leaving it restores the window.
        placement = if (on) WindowPlacement.Fullscreen else WindowPlacement.Floating
        return
    }
    graphicsConfiguration.device.fullScreenWindow = if (on) this else null
}
