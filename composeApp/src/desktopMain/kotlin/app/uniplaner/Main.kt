package app.uniplaner

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.uniplaner.shared.client.FileBlobStore
import app.uniplaner.ui.LocalAppWindow
import app.uniplaner.ui.Shortcuts
import org.jetbrains.skia.Image
import java.awt.Dimension
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.nio.file.Path

fun main() {
    val model = createModel(FileBlobStore(dataDir()), desktopNotifier())
    val windowMemory = WindowMemory(dataDir())
    val saved = windowMemory.load()
    application {
        val icon =
            remember {
                Thread
                    .currentThread()
                    .contextClassLoader
                    .getResourceAsStream(
                        "icon.png",
                    )?.use { BitmapPainter(Image.makeFromEncoded(it.readAllBytes()).toComposeImageBitmap()) }
            }
        // Opens as it was last left (or big enough for the expanded rail and two panes); can shrink to a phone-sized column.
        val state =
            rememberWindowState(
                placement = if (saved.maximized) WindowPlacement.Maximized else WindowPlacement.Floating,
                size = saved.size,
                position = WindowPosition.Aligned(Alignment.Center),
            )
        Window(
            onCloseRequest = ::exitApplication,
            title = "UniPlaner",
            icon = icon,
            state = state,
            // Escape and shortcuts that nothing in the app used, even when nothing has focus.
            onKeyEvent = Shortcuts::handle,
        ) {
            LaunchedEffect(Unit) {
                window.minimumSize = Dimension(MIN_WIDTH, MIN_HEIGHT)
                // Coming back to the window catches up with what changed meanwhile.
                window.addWindowFocusListener(
                    object : WindowAdapter() {
                        override fun windowGainedFocus(e: WindowEvent) = model.wake()
                    },
                )
            }
            LaunchedEffect(Unit) { repaintAfterResume(window) }
            LaunchedEffect(Unit) { windowMemory.track(state) }
            CompositionLocalProvider(LocalAppWindow provides window) { App(model) }
        }
    }
}

private const val MIN_WIDTH = 360
private const val MIN_HEIGHT = 560

/** Per-user app data folder: %APPDATA% on Windows, Application Support on macOS, XDG data home elsewhere. */
private fun dataDir(): Path {
    val home = System.getProperty("user.home")
    val os = System.getProperty("os.name").lowercase()
    return when {
        "win" in os -> Path.of(System.getenv("APPDATA") ?: home, "UniPlaner")
        "mac" in os -> Path.of(home, "Library", "Application Support", "UniPlaner")
        else -> Path.of(System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() } ?: "$home/.local/share", "uniplaner")
    }
}
