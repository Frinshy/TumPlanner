@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.shared.model.CalendarPrefs
import app.tumplanner.shared.model.EventView
import app.tumplanner.shared.model.TaskView
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.AppPage
import app.tumplanner.ui.components.EventEditorSheet
import app.tumplanner.ui.components.LocalWindowClass
import app.tumplanner.ui.components.SegmentedToggle
import app.tumplanner.ui.components.Tip
import app.tumplanner.ui.recordingsFor
import app.tumplanner.ui.shell.CommonActions
import app.tumplanner.ui.shell.Detail
import app.tumplanner.ui.shell.LocalDetails
import app.tumplanner.ui.shell.Shortcuts
import app.tumplanner.ui.syncLine
import app.tumplanner.ui.theme.Dimens
import app.tumplanner.ui.today.PlanWeekSheet
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

private enum class CalView(
    val label: String,
) {
    AGENDA("Agenda"),
    WEEK("Week"),
}

/**
 * Agenda and week views of sessions, own events and task deadlines, a week from the day the user's weeks start on.
 * Opens on the view the user picked; by default phones on the agenda, wide windows on the week grid. Ctrl or Cmd with the arrow keys moves by a week, with T back to today.
 * [create] opens the new-event form on the shown day.
 */
@Composable
fun CalendarScreen(
    model: AppModel,
    create: Boolean,
    onCreateHandled: () -> Unit,
) {
    val events by model.events.collectAsState()
    val tasks by model.tasks.collectAsState()
    val courses by model.courses.collectAsState()
    val lectures by model.lectures.collectAsState()
    val sync by model.sync.collectAsState()
    val prefs by model.prefs.collectAsState()
    val p = prefs.calendar
    val details = LocalDetails.current
    val shorts = courses.associate { it.id to it.short }
    val today = Fmt.today()
    val compact = LocalWindowClass.current.compact
    var view by rememberSaveable {
        mutableStateOf(
            when (p.view) {
                CalendarPrefs.AGENDA -> CalView.AGENDA
                CalendarPrefs.WEEK -> CalView.WEEK
                else -> if (compact) CalView.AGENDA else CalView.WEEK
            },
        )
    }
    var anchor by rememberSaveable { mutableLongStateOf(today.toEpochDays()) }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    var planning by rememberSaveable { mutableStateOf(false) }
    val date = LocalDate.fromEpochDays(anchor)
    val first = Fmt.weekStartOf(date)
    val shown = events.filter { showHidden || it.visible }
    val recordings = remember(lectures, shown) { lectures.recordingsFor(shown) }
    val days = (0 until WEEK_DAYS).map { first.plus(it, DateTimeUnit.DAY) }
    val step = WEEK_DAYS
    // The week grid leaves out empty weekend days when the user wants that; its header names only the days it shows.
    val gridDays = if (p.weekends) days else days.filter { it.dayOfWeek.ordinal < WORKDAYS || busyOn(it, shown, tasks) }
    val headerDays = if (view == CalView.WEEK) gridDays else days
    val isCurrent = today in days
    val hiddenCount = events.count { !it.visible }
    Shortcuts.Register { e ->
        when (e.key) {
            Key.DirectionLeft -> anchor -= step
            Key.DirectionRight -> anchor += step
            Key.T -> anchor = today.toEpochDays()
            else -> return@Register false
        }
        true
    }

    AppPage(
        title = "${Fmt.month(days.first())} ${days.first().year}",
        subtitle = syncLine(sync),
        maxWidth = if (view == CalView.AGENDA && !LocalWindowClass.current.twoPane) Dimens.readable else null,
        actions = {
            val over = days.last() < today
            val planText = if (over) "Plan my week (this week is over)" else "Plan my week"
            Tip(planText) {
                IconButton(onClick = { planning = true }, enabled = !over) { Icon(Icons.Rounded.EventAvailable, planText) }
            }
            if (hiddenCount > 0 || showHidden) {
                val text = if (showHidden) "Stop showing $hiddenCount hidden sessions" else "Show $hiddenCount hidden sessions"
                Tip(text) {
                    IconToggleButton(checked = showHidden, onCheckedChange = { showHidden = it }) {
                        Icon(if (showHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, text)
                    }
                }
            }
            CommonActions(model)
        },
        toolbar = { side ->
            val range = "${Fmt.day(headerDays.first())} – ${Fmt.day(headerDays.last())}"
            val nav: @Composable () -> Unit = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val unit = "week"
                    Tip("Previous $unit (${Shortcuts.label("←")})") {
                        FilledTonalIconButton(onClick = { anchor -= step }) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous $unit")
                        }
                    }
                    Tip("Next $unit (${Shortcuts.label("→")})") {
                        FilledTonalIconButton(onClick = { anchor += step }) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next $unit")
                        }
                    }
                    Tip("Go to today (${Shortcuts.label("T")})") {
                        OutlinedButton(onClick = { anchor = today.toEpochDays() }, enabled = !isCurrent) { Text("Today") }
                    }
                    Text(
                        range,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
            val views: @Composable (Modifier, Boolean) -> Unit = { m, fill ->
                SegmentedToggle(CalView.entries, view, { it.label }, { view = it }, m, fill = fill)
            }
            if (compact) {
                Column(Modifier.fillMaxWidth().padding(side).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    views(Modifier.fillMaxWidth(), true)
                    nav()
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(side).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { nav() }
                    views(Modifier, false)
                }
            }
        },
    ) { padding ->
        when (view) {
            CalView.AGENDA -> Agenda(days, today, shown, tasks, recordings, model::openPlayer, padding)
            CalView.WEEK ->
                TimeGridView(
                    gridDays,
                    today,
                    shown,
                    tasks,
                    shorts,
                    recordings,
                    model::openPlayer,
                    padding,
                    p.firstHour to p.lastHour,
                ) { details.open(Detail.Event(it)) }
        }
    }
    if (planning) PlanWeekSheet(model, days) { planning = false }
    if (create) {
        // New events land on today when this week is shown, else on the shown week's day.
        val day = if (isCurrent) today else date
        EventEditorSheet(
            null,
            day,
            onSave = {
                model.saveEvent(null, it)
                onCreateHandled()
            },
            onDismiss = onCreateHandled,
            onSaveSeries = {
                model.saveEventSeries(it)
                onCreateHandled()
            },
        )
    }
}

/** Events overlapping [day] and tasks due on it. */
internal fun itemsOn(
    day: LocalDate,
    events: List<EventView>,
    tasks: List<TaskView>,
): Pair<List<EventView>, List<TaskView>> {
    val from = Fmt.startOf(day)
    val to = Fmt.startOf(day.plus(1, DateTimeUnit.DAY))
    return events.filter { it.source.start < to && it.source.end > from }.sortedBy { it.source.start } to
        tasks.filter { t -> t.due?.let { it in from until to } == true }.sortedBy { it.due }
}

/** Anything on [day]: weekend days without it leave the week grid when the user wants that. */
private fun busyOn(
    day: LocalDate,
    events: List<EventView>,
    tasks: List<TaskView>,
) = itemsOn(day, events, tasks).let { (e, t) -> e.isNotEmpty() || t.isNotEmpty() }

private const val WEEK_DAYS = 7
private const val WORKDAYS = 5
