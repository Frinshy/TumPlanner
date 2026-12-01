@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.data.StudyTimer
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.CourseMark
import app.tumplanner.ui.components.FormSheet
import app.tumplanner.ui.components.Group
import app.tumplanner.ui.components.HeroCard
import app.tumplanner.ui.components.SegmentedToggle
import app.tumplanner.ui.components.Tip
import app.tumplanner.ui.components.groupColors
import app.tumplanner.ui.shell.LocalNavigator
import kotlinx.coroutines.delay

/** "4:05", "1:02:09". */
fun clockText(ms: Long): String {
    val s = (ms / SECOND).coerceAtLeast(0)
    val h = s / HOUR_S
    val m = (s % HOUR_S) / MINUTE_S
    val sec = s % MINUTE_S
    val mm = if (h > 0) m.toString().padStart(2, '0') else m.toString()
    return listOfNotNull(h.takeIf { it > 0 }?.toString(), mm, sec.toString().padStart(2, '0')).joinToString(":")
}

/** What the timer shows: time left of a focus block, else time so far. */
fun StudyTimer.shown(now: Long): String = end?.let { clockText(it - now) } ?: clockText(now - start)

/** Ticks every second while [running]. */
@Composable
private fun rememberNow(running: Boolean): Long {
    var now by remember { mutableLongStateOf(Fmt.now()) }
    LaunchedEffect(running) {
        while (running) {
            now = Fmt.now()
            delay(SECOND)
        }
    }
    return now
}

/** The timer in every header: an icon, or the running time. Opens [StudyTimerSheet]. */
@Composable
fun TimerAction(model: AppModel) {
    val t by model.timer.collectAsState()
    val nav = LocalNavigator.current
    val running = t
    if (running == null) {
        Tip("Study timer") { IconButton(onClick = { nav.timing = true }) { Icon(Icons.Rounded.Timer, "Study timer") } }
    } else {
        val now = rememberNow(true)
        TextButton(onClick = { nav.timing = true }) {
            Icon(Icons.Rounded.Timer, null, Modifier.padding(end = 6.dp))
            Text(
                if (running.onBreak) "Break ${running.shown(now)}" else running.shown(now),
                style = MaterialTheme.typography.labelLargeEmphasized,
            )
        }
    }
}

/**
 * Start a study session for a course, free or as a focus block (the user's presets, ends by itself with a
 * notification, optionally followed by a break), see it run, stop it. Below, this week's time and the last sessions.
 */
@Suppress("LongMethod")
@Composable
fun StudyTimerSheet(
    model: AppModel,
    onDismiss: () -> Unit,
) {
    val t by model.timer.collectAsState()
    val courses by model.courses.collectAsState()
    val studies by model.studies.collectAsState()
    val prefs by model.prefs.collectAsState()
    val p = prefs.timer
    var courseId by rememberSaveable { mutableStateOf(model.timerCourse()) }
    var focus by rememberSaveable { mutableIntStateOf(p.defaultMin) }
    val modes = p.presets + 0
    val running = t
    val now = rememberNow(running != null)
    val byId = courses.associateBy { it.id }
    FormSheet(
        title = "Study timer",
        onDismiss = onDismiss,
        actions = {
            TextButton(onClick = onDismiss) { Text("Close") }
            when {
                running == null -> Button(onClick = { model.startTimer(courseId, focus.takeIf { it > 0 }) }) { Text("Start") }
                running.onBreak -> {
                    TextButton(onClick = model::stopTimer) { Text("Stop") }
                    Button(onClick = model::skipBreak) { Text("Skip break") }
                }
                else -> Button(onClick = model::stopTimer) { Text("Stop and save") }
            }
        },
    ) {
        if (running != null) {
            val c = MaterialTheme.colorScheme
            HeroCard(c.primaryContainer, c.onPrimaryContainer, decoration = Icons.Rounded.Timer, shape = MaterialShapes.Cookie12Sided) {
                Text(
                    listOfNotNull(
                        when {
                            running.onBreak -> "Break, ${running.breakMin} min"
                            running.focusMin != null -> "Focus, ${running.focusMin} min"
                            else -> "Studying"
                        },
                        running.courseId?.let(byId::get)?.short,
                        if (p.pomodoro && running.focusMin != null) "round ${running.round} of ${p.longBreakEvery}" else null,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
                Text(running.shown(now), style = MaterialTheme.typography.displayMediumEmphasized)
                running.end?.let { end ->
                    LinearWavyProgressIndicator(
                        progress = { ((now - running.start).toFloat() / (end - running.start)).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    )
                    Text(
                        when {
                            !running.onBreak && p.pomodoro -> "Ends at ${Fmt.time(end)}, then a ${p.breakAfter(running.round)} min break"
                            running.onBreak && p.autoContinue && !running.endsCycle(p) ->
                                "The next block starts at ${Fmt.time(end)}"
                            else -> "Ends at ${Fmt.time(end)} with a notification"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        } else {
            Text("Course", style = MaterialTheme.typography.titleSmallEmphasized)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(courseId == null, { courseId = null }, { Text("None") })
                courses.filter { !it.hidden }.forEach { c ->
                    FilterChip(courseId == c.id, { courseId = c.id }, { Text(c.short) })
                }
            }
            Text("Mode", style = MaterialTheme.typography.titleSmallEmphasized)
            SegmentedToggle(
                modes,
                focus.takeIf { it in modes } ?: modes.first(),
                { if (it == 0) "Free" else "$it min" },
                { focus = it },
                Modifier.fillMaxWidth(),
            )
            if (p.pomodoro && focus > 0) {
                Text(
                    "With breaks: ${p.shortBreakMin} min after each block, ${p.longBreakMin} min after every ${p.longBreakEvery} blocks. " +
                        "Change this in Settings, Customize.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val today = Fmt.today()
        val monday = Fmt.weekStartOf(today)
        val week = studies.filter { it.start >= Fmt.startOf(monday) }
        Text(
            "This week: ${Fmt.duration(week.sumOf { it.minutes })}",
            style = MaterialTheme.typography.titleSmallEmphasized,
        )
        if (studies.isEmpty()) {
            Text(
                "Time you study shows in Progress, per course and against what its ECTS stand for.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Group(studies.take(RECENT)) { s, shapes ->
                SegmentedListItem(
                    onClick = {},
                    shapes = shapes,
                    colors = groupColors(),
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = { s.courseId?.let(byId::get)?.let { CourseMark(it.id, it.short, size = 36.dp) } },
                    supportingContent = { Text("${Fmt.dayOf(s.start)} ${Fmt.time(s.start)}–${Fmt.time(s.end)}") },
                    trailingContent = {
                        IconButton(onClick = { model.deleteStudy(s.id) }) { Icon(Icons.Rounded.Close, "Delete this session") }
                    },
                ) { Text(Fmt.duration(s.minutes)) }
            }
        }
    }
}

private const val RECENT = 5
private const val SECOND = 1_000L
private const val MINUTE_S = 60L
private const val HOUR_S = 3_600L
