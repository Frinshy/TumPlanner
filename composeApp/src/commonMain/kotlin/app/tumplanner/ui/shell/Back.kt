package app.tumplanner.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

/**
 * "Go back" closes what is on top: the player, a page, a login flow. On Android that is the back gesture or
 * button, on desktop the Escape key. The last [SystemBack] composed wins.
 */
@Composable
expect fun SystemBack(onBack: () -> Unit)

/**
 * [SystemBack] that also reports the back gesture while it is in progress, where the platform has a predictive
 * one (Android): [onProgress] gets how far the finger has come (0 to 1) and whether it swipes from the left edge,
 * [onCancel] runs when the finger lets go without going back. Elsewhere only [onBack] runs.
 */
@Composable
expect fun PredictiveBack(
    onProgress: (BackProgress) -> Unit,
    onCancel: () -> Unit,
    onBack: () -> Unit,
)

/** How far a predictive back gesture has come. */
data class BackProgress(
    val fraction: Float,
    val fromLeft: Boolean,
)

/**
 * Back on a tab other than Today goes to Today, then leaves the app. Only Android does this, where back is
 * how users leave; Escape on desktop only closes things.
 */
@Composable
expect fun TabBack(onBack: () -> Unit)

/**
 * Keyboard shortcuts (Ctrl or Cmd plus a key) for hardware keyboards: desktop, web, tablets with a keyboard.
 * The app root passes every key press here that nothing focused used. Main thread only.
 */
object Shortcuts {
    private val handlers = mutableListOf<(KeyEvent) -> Boolean>()

    /** True when a registered handler used [e]. */
    fun handle(e: KeyEvent): Boolean {
        if (e.type != KeyEventType.KeyDown) return false
        if (e.key == Key.Escape) return BackDispatcher.back()
        if (!e.isCtrlPressed && !e.isMetaPressed) return false
        return handlers.asReversed().any { it(e) }
    }

    @Composable
    fun Register(handler: (KeyEvent) -> Boolean) {
        val latest by rememberUpdatedState(handler)
        DisposableEffect(Unit) {
            val h = { e: KeyEvent -> latest(e) }
            handlers.add(h)
            onDispose { handlers.remove(h) }
        }
    }

    /** "Ctrl+N", or "⌘N" on a Mac; for tooltips. */
    fun label(key: String) = if (isMac) "⌘$key" else "Ctrl+$key"
}

/** Whether shortcuts use Cmd instead of Ctrl. */
expect val isMac: Boolean

/** Back handlers for platforms without their own back stack. Main thread only. */
object BackDispatcher {
    private val handlers = mutableListOf<() -> Unit>()

    /** Runs the newest handler; false when there is none, so the key can do something else. */
    fun back(): Boolean {
        val h = handlers.lastOrNull() ?: return false
        h()
        return true
    }

    @Composable
    fun Register(onBack: () -> Unit) {
        val latest by rememberUpdatedState(onBack)
        DisposableEffect(Unit) {
            val h = { latest() }
            handlers.add(h)
            onDispose { handlers.remove(h) }
        }
    }
}
