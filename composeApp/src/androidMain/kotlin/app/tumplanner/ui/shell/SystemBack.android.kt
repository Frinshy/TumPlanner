package app.tumplanner.ui.shell

import androidx.activity.BackEventCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlin.coroutines.cancellation.CancellationException

@Composable
actual fun SystemBack(onBack: () -> Unit) = BackHandler(onBack = onBack)

/** Follows the system's predictive back gesture; the back button (or gesture navigation off) only commits. */
@Composable
actual fun PredictiveBack(
    onProgress: (BackProgress) -> Unit,
    onCancel: () -> Unit,
    onBack: () -> Unit,
) {
    val progress by rememberUpdatedState(onProgress)
    val cancel by rememberUpdatedState(onCancel)
    val back by rememberUpdatedState(onBack)
    PredictiveBackHandler { events ->
        try {
            events.collect { e -> progress(BackProgress(e.progress, e.swipeEdge == BackEventCompat.EDGE_LEFT)) }
            back()
        } catch (e: CancellationException) {
            cancel()
            throw e
        }
    }
}

@Composable
actual fun TabBack(onBack: () -> Unit) = BackHandler(onBack = onBack)

actual val isMac: Boolean = false
