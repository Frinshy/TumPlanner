package app.tumplanner

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Quick Settings tile for the study timer: tapping starts the focus block chosen in the settings (free when 0; the
 * default course) or stops the running timer and saves the time. The tile shows whether one runs.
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
                combine(model.timer, model.prefs) { t, p -> (t != null) to p.timer.tileMin }
                    .collect { (running, min) -> show(running, min) }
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
            val p = model.prefs.value.timer
            if (model.timer.value == null) model.startTimer(model.timerCourse(), p.tileMin.takeIf { it > 0 }) else model.stopTimer()
        }
    }

    private fun show(
        running: Boolean,
        focusMin: Int,
    ) {
        val tile = qsTile ?: return
        tile.state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle =
                if (running) {
                    "Running · tap to stop"
                } else if (focusMin > 0) {
                    "$focusMin min focus"
                } else {
                    "Free session"
                }
        }
        tile.updateTile()
    }
}
