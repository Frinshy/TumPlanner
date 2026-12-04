package app.tumplanner

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.configureSwingGlobalsForCompose
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.tumplanner.shared.client.FileBlobStore
import app.tumplanner.ui.lectures.LocalAppWindow
import app.tumplanner.ui.shell.Shortcuts
import org.jetbrains.skia.Image
import java.awt.Dimension
import kotlin.math.roundToInt
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.nio.file.Files
import java.nio.file.Path

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    // Before anything touches AWT: this is what sets sun.java2d.uiScale on Linux, so the window gets the
    // display's real scale (Density > 1). The Gradle `run`/jpackage tasks pass
    // -Dcompose.application.configure.swing.globals=true and application {} would do this itself; an IDE
    // run configuration (hot reload) does not, and the whole UI then renders at 1x = tiny on HiDPI screens.
    configureSwingGlobalsForCompose()
    val model = createModel(FileBlobStore(dataDir()), desktopNotifier())
    val windowMemory = WindowMemory(dataDir())
    application {
        // Inside application {}: reading the screen size touches AWT, which must wait until Compose has set the
        // Linux HiDPI scale (sun.java2d.uiScale), or the whole window renders at 1x.
        val saved = remember { windowMemory.load() }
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
            title = "TumPlanner",
            icon = icon,
            state = state,
            // Escape and shortcuts that nothing in the app used, even when nothing has focus.
            onKeyEvent = Shortcuts::handle,
        ) {
            // AWT works in physical pixels: scale the dp minimum by the display density.
            val density = LocalDensity.current.density
            LaunchedEffect(Unit) {
                window.minimumSize = Dimension((MIN_WIDTH * density).roundToInt(), (MIN_HEIGHT * density).roundToInt())
                // Coming back to the window catches up with what changed meanwhile; minimised, it syncs rarely.
                window.addWindowFocusListener(
                    object : WindowAdapter() {
                        override fun windowGainedFocus(e: WindowEvent) = model.wake()
                    },
                )
                window.addWindowListener(
                    object : WindowAdapter() {
                        override fun windowIconified(e: WindowEvent) = model.setForeground(false)

                        override fun windowDeiconified(e: WindowEvent) = model.setForeground(true)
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

/**
 * Per-user app data folder: %APPDATA% on Windows, Application Support on macOS, XDG data home elsewhere. The app was
 * called UniPlaner before; its folder is moved over once, so the session and snapshot survive the rename.
 */
private fun dataDir(): Path {
    val home = System.getProperty("user.home")
    val os = System.getProperty("os.name").lowercase()
    val (base, name, legacyName) =
        when {
            "win" in os -> Triple(Path.of(System.getenv("APPDATA") ?: home), "TumPlanner", "UniPlaner")
            "mac" in os -> Triple(Path.of(home, "Library", "Application Support"), "TumPlanner", "UniPlaner")
            else ->
                Triple(
                    Path.of(System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() } ?: "$home/.local/share"),
                    "tumplanner",
                    "uniplaner",
                )
        }
    val dir = base.resolve(name)
    val legacy = base.resolve(legacyName)
    if (!Files.exists(dir) && Files.isDirectory(legacy)) runCatching { Files.move(legacy, dir) }
    return dir
}
