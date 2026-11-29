package app.tumplanner

import androidx.compose.ui.awt.ComposeWindow
import kotlinx.coroutines.delay
import java.awt.Component
import java.awt.Container
import java.awt.Frame

/**
 * Watches for the computer waking from suspend and lays the window out again afterwards.
 *
 * On Linux (seen on GNOME under XWayland) the window can come back drawn at a stale size: the content fills only part
 * of the window and the rest is left blank, until something makes it resize. Waking is spotted by the clocks: the wall
 * clock moves on while suspended, the monotonic clock behind `nanoTime` does not. The screens can still be settling
 * just after waking, so the fix runs a few times over the next seconds. Runs on the window's (Swing) dispatcher.
 */
suspend fun repaintAfterResume(window: ComposeWindow) {
    var wall = System.currentTimeMillis()
    var mono = System.nanoTime()
    while (true) {
        delay(TICK_MS)
        val nowWall = System.currentTimeMillis()
        val nowMono = System.nanoTime()
        val slept = (nowWall - wall) - (nowMono - mono) / 1_000_000
        wall = nowWall
        mono = nowMono
        if (slept < SLEPT_MS) continue
        for (wait in SETTLE_MS) {
            delay(wait)
            relayout(window)
        }
    }
}

/** Lays the window out from scratch; a floating window is also resized by a pixel and back, which redraws it fully. */
private fun relayout(window: ComposeWindow) {
    invalidateTree(window.contentPane)
    window.validate()
    val placed = (window.extendedState and Frame.MAXIMIZED_BOTH) != 0 || window.graphicsConfiguration?.device?.fullScreenWindow == window
    if (!placed) {
        val size = window.size
        window.setSize(size.width, size.height + 1)
        window.size = size
    }
    window.repaint()
}

private fun invalidateTree(component: Component) {
    component.invalidate()
    if (component is Container) component.components.forEach(::invalidateTree)
}

private const val TICK_MS = 2_000L
private const val SLEPT_MS = 5_000L
private val SETTLE_MS = listOf(500L, 1_500L, 3_000L)
