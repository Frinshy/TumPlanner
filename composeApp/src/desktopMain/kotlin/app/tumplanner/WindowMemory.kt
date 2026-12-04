package app.tumplanner

import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.withContext
import java.awt.GraphicsEnvironment
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties

/**
 * The window's size and whether it was maximized, kept between launches in `window.properties` next to the app data.
 * Not part of the blob store, so it stays out of backups. Position is left to the window manager (Wayland ignores it).
 */
internal class WindowMemory(
    dir: Path,
) {
    private val file = dir.resolve("window.properties")

    data class Saved(
        val size: DpSize,
        val maximized: Boolean,
    )

    fun load(): Saved {
        val screen = screenSize()
        val fallback = DpSize(minOf(DEFAULT_WIDTH, screen.width * 0.85f), minOf(DEFAULT_HEIGHT, screen.height * 0.85f))
        val props = runCatching { Properties().apply { Files.newInputStream(file).use(::load) } }.getOrNull()
        val w = props?.getProperty("width")?.toFloatOrNull()
        val h = props?.getProperty("height")?.toFloatOrNull()
        // A saved size from a bigger monitor that is gone now would open partly off screen; never smaller
        // than a phone-sized column. All in dp, so it scales with the display density.
        val size = clamp(if (w != null && h != null) DpSize(w.dp, h.dp) else fallback, screen)
        return Saved(size, props?.getProperty("maximized") == "true")
    }

    private fun clamp(
        size: DpSize,
        screen: DpSize,
    ) = DpSize(
        maxOf(MIN_WIDTH, minOf(size.width, screen.width)),
        maxOf(MIN_HEIGHT, minOf(size.height, screen.height)),
    )

    /** Writes the size whenever it settles. Only floating sizes count, so un-maximizing goes back to the last one. */
    @OptIn(FlowPreview::class)
    suspend fun track(state: WindowState) {
        var floating = state.size
        snapshotFlow { state.placement to state.size }
            .filter { (placement, _) -> placement != WindowPlacement.Fullscreen }
            .distinctUntilChanged()
            .debounce(500)
            .collect { (placement, size) ->
                if (placement == WindowPlacement.Floating) floating = size
                save(floating, placement == WindowPlacement.Maximized)
            }
    }

    private suspend fun save(
        size: DpSize,
        maximized: Boolean,
    ) = withContext(Dispatchers.IO) {
        runCatching {
            Files.createDirectories(file.parent)
            val props = Properties()
            props.setProperty("width", size.width.value.toString())
            props.setProperty("height", size.height.value.toString())
            props.setProperty("maximized", maximized.toString())
            Files.newOutputStream(file).use { props.store(it, null) }
        }
    }

    /** Usable area of the main screen, in the same logical units as dp. */
    private fun screenSize(): DpSize =
        runCatching {
            val bounds = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
            DpSize(bounds.width.dp, bounds.height.dp)
        }.getOrElse { DpSize(DEFAULT_WIDTH, DEFAULT_HEIGHT) }

    private companion object {
        val DEFAULT_WIDTH = 1440.dp
        val DEFAULT_HEIGHT = 960.dp
        val MIN_WIDTH = 360.dp
        val MIN_HEIGHT = 560.dp
    }
}
