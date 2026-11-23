package app.uniplaner

import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import app.uniplaner.shared.client.FileBlobStore
import org.jetbrains.skia.Image
import java.nio.file.Path

fun main() {
    val model = createModel(FileBlobStore(dataDir()), desktopNotifier())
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
        Window(onCloseRequest = ::exitApplication, title = "UniPlaner", icon = icon) { App(model) }
    }
}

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
