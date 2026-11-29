package app.tumplanner

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Quick Settings tile for the study timer: tapping starts a 25 min focus block (no course) or stops the running
 * timer and saves the time. The tile shows whether one runs.
 */
class TimerTileService : TileService() {
    private val scope = CoroutineScope(Dispatchers.Main)
    private var watching: Job? = null
    private val model get() = (application as TumPlannerApp).model

    override fun onStartListening() {
        super.onStartListening()
        watching =
            scope.launch {
                model.ready.first { it }
                model.timer.collect { show(it != null) }
            }
    }

    override fun onStopListening() {
        watching?.cancel()
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            model.ready.first { it }
            if (model.timer.value == null) model.startTimer(null, FOCUS_MIN) else model.stopTimer()
        }
    }

    private fun show(running: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (running) "Running · tap to stop" else "$FOCUS_MIN min focus"
        }
        tile.updateTile()
    }

    private companion object {
        const val FOCUS_MIN = 25
    }
}
