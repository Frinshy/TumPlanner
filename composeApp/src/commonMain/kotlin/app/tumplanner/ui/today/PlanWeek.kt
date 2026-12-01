@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.shared.model.CourseView
import app.tumplanner.shared.model.EventView
import app.tumplanner.shared.model.LectureView
import app.tumplanner.shared.model.OVERDUE_WINDOW_MS
import app.tumplanner.shared.model.StudyPlanner
import app.tumplanner.shared.model.TaskView
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.backlog
import app.tumplanner.ui.components.CourseMark
import app.tumplanner.ui.components.Empty
import app.tumplanner.ui.components.FormActions
import app.tumplanner.ui.components.FormSheet
import app.tumplanner.ui.components.Group
import app.tumplanner.ui.components.SegmentedToggle
import app.tumplanner.ui.components.groupColors
import app.tumplanner.ui.fmt
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** What goes into a plan for the week of [days], and the plan itself. Pure, so it can be tested. */
internal data class WeekPlanInput(
    val work: List<StudyPlanner.Work>,
    val busy: List<Pair<Long, Long>>,
    val windows: List<Pair<Long, Long>>,
    /** Earlier planned blocks still ahead in this week; a new plan replaces them. */
    val replace: List<EventView>,
)

@Suppress("LongParameterList")
internal fun weekPlanInput(
    days: List<LocalDate>,
    now: Long,
    events: List<EventView>,
    tasks: List<TaskView>,
    lectures: List<LectureView>,
    courses: List<CourseView>,
    rate: Float,
    withTasks: Boolean,
    withRecordings: Boolean,
    weekends: Boolean,
): WeekPlanInput {
    val weekStart = Fmt.startOf(days.first())
    val weekEnd = Fmt.startOf(days.last().plus(1, DateTimeUnit.DAY))
    val windows =
        days
            .filter { weekends || it.dayOfWeek.ordinal < WORKDAYS }
            .map { d -> Fmt.startOf(d) + DAY_FROM_MIN * MINUTE to Fmt.startOf(d) + DAY_UNTIL_MIN * MINUTE }
            .filter { it.second > now }
    val inWeek = events.filter { it.source.end > weekStart && it.source.start < weekEnd }
    val replace = inWeek.filter { it.planFor != null && it.own && it.source.start >= now }
    val busy =
        inWeek
            .filter { it.visible && !it.source.allDay && it !in replace }
            .map { it.source.start to it.source.end }
    val shorts = courses.associate { it.id to it.short }
    val work =
        buildList {
            if (withTasks) {
                tasks
                    .filter { t ->
                        !t.done &&
                            t.due.let { d ->
                                if (d == null) t.priority > 0 else d >= now - OVERDUE_WINDOW_MS && d < weekEnd + TASK_LOOKAHEAD_MS
                            }
                    }.forEach { t ->
                        // Overdue work still has to be done: aim for the end of the week instead of the past.
                        val due = t.due?.let { if (it <= now) weekEnd else it }
                        add(
                            StudyPlanner.Work(
                                t.id,
                                t.title,
                                t.estimateMin ?: DEFAULT_TASK_MIN,
                                StudyPlanner.Kind.TASK,
                                due,
                                t.priority,
                                t.courseId,
                            ),
                        )
                    }
            }
            if (withRecordings) {
                lectures.backlog().filter { it.stream != null }.forEach { l ->
                    val title = listOfNotNull(l.courseId?.let(shorts::get), l.source.title).joinToString(": ")
                    add(StudyPlanner.Work(l.id, title, watchMinutes(l, rate), StudyPlanner.Kind.RECORDING, courseId = l.courseId))
                }
            }
        }
    return WeekPlanInput(work, busy, windows, replace)
}

/** Minutes [l] still takes at [rate], rounded up to 5; an unknown length counts as a 90 min lecture. */
internal fun watchMinutes(
    l: LectureView,
    rate: Float,
): Int {
    val left = if (l.source.durationSec == null) DEFAULT_LECTURE_MIN else l.remainingMin
    val at = (left / rate.coerceAtLeast(MIN_RATE)).toInt()
    return ((at + ROUND - 1) / ROUND * ROUND).coerceAtLeast(ROUND)
}

/**
 * "Plan my week": fills the free time of the week of [days] with blocks for open tasks and recordings to watch,
 * shows them by day so single blocks can be left out, then adds them to the calendar.
 */
@Suppress("LongMethod")
@Composable
fun PlanWeekSheet(
    model: AppModel,
    days: List<LocalDate>,
    onDismiss: () -> Unit,
) {
    val events by model.events.collectAsState()
    val tasks by model.tasks.collectAsState()
    val lectures by model.lectures.collectAsState()
    val courses by model.courses.collectAsState()
    val rate by model.rate.collectAsState()
    var capIndex by rememberSaveable { mutableIntStateOf(CAPS.indexOf(DEFAULT_CAP)) }
    var withTasks by rememberSaveable { mutableStateOf(true) }
    var withRecordings by rememberSaveable { mutableStateOf(true) }
    var weekends by rememberSaveable { mutableStateOf(false) }
    // Planned once per settings change, not per minute: the blocks must not move while the user picks.
    val now = remember(capIndex, withTasks, withRecordings, weekends) { Fmt.now() }
    val input =
        remember(events, tasks, lectures, courses, rate, now) {
            weekPlanInput(days, now, events, tasks, lectures, courses, rate, withTasks, withRecordings, weekends)
        }
    val plan =
        remember(input, capIndex) {
            StudyPlanner.plan(input.work, input.busy, StudyPlanner.Settings(input.windows, dailyCapMin = CAPS[capIndex]), now)
        }
    var skipped by remember(plan) { mutableStateOf(setOf<Int>()) }
    val chosen = plan.blocks.filterIndexed { i, _ -> i !in skipped }
    val byId = courses.associateBy { it.id }

    FormSheet(
        title = "Plan my week",
        onDismiss = onDismiss,
        actions = {
            FormActions(
                confirm = if (chosen.isEmpty()) "Add to calendar" else "Add ${chosen.size} to calendar",
                enabled = chosen.isNotEmpty(),
                onCancel = onDismiss,
            ) {
                model.savePlan(chosen, input.replace)
                onDismiss()
            }
        },
    ) {
        Text(
            "Fills your free time between ${Fmt.clock(DAY_FROM_MIN)} and ${Fmt.clock(DAY_UNTIL_MIN)} with open tasks " +
                "and recordings, deadlines first. " +
                (if (rate != 1f) "Recordings count at your ${rate.toDouble().fmt()}× speed; " else "") +
                "tasks without an estimate count as ${Fmt.duration(DEFAULT_TASK_MIN)}.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("At most per day", style = MaterialTheme.typography.titleSmallEmphasized)
            SegmentedToggle(CAPS.indices.toList(), capIndex, { Fmt.duration(CAPS[it]) }, { capIndex = it }, Modifier.fillMaxWidth())
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(withTasks, { withTasks = !withTasks }, { Text("Tasks") })
            FilterChip(withRecordings, { withRecordings = !withRecordings }, { Text("Recordings") })
            FilterChip(weekends, { weekends = !weekends }, { Text("Weekend") })
        }
        if (plan.blocks.isEmpty()) {
            Empty(
                when {
                    input.windows.isEmpty() -> "This week is over."
                    input.work.isEmpty() -> "Nothing to plan: no open tasks or recordings."
                    else -> "No free time left this week."
                },
                Icons.Rounded.EventAvailable,
            )
        }
        val total = chosen.sumOf { it.minutes }
        if (plan.blocks.isNotEmpty()) {
            Text(
                listOfNotNull(
                    "${chosen.size} blocks, ${Fmt.duration(total)}",
                    input.replace.size
                        .takeIf { it > 0 }
                        ?.let { "replaces $it planned earlier" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.titleSmallEmphasized,
            )
        }
        val indexed = plan.blocks.withIndex().groupBy { Fmt.local(it.value.start).date }
        for ((day, blocks) in indexed) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    Fmt.dayLong(day),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 4.dp),
                )
                Group(blocks) { (i, b), shapes ->
                    val on = i !in skipped
                    val course = b.work.courseId?.let(byId::get)
                    SegmentedListItem(
                        onClick = { skipped = if (on) skipped + i else skipped - i },
                        shapes = shapes,
                        colors = groupColors(),
                        verticalAlignment = Alignment.CenterVertically,
                        leadingContent = {
                            if (course != null) {
                                CourseMark(course.id, course.short, size = 40.dp)
                            } else {
                                val icon =
                                    if (b.work.kind == StudyPlanner.Kind.RECORDING) {
                                        Icons.Rounded.OndemandVideo
                                    } else {
                                        Icons.AutoMirrored.Rounded.Assignment
                                    }
                                Icon(icon, null)
                            }
                        },
                        overlineContent = {
                            Text("${Fmt.time(b.start)}–${Fmt.time(b.end)} · ${Fmt.duration(b.minutes)}")
                        },
                        supportingContent = {
                            val what = if (b.work.kind == StudyPlanner.Kind.RECORDING) "Watch" else "Task"
                            Text(
                                listOfNotNull(
                                    what,
                                    "part ${b.part} of ${b.parts}".takeIf { b.parts > 1 },
                                    b.work.due
                                        ?.takeIf { b.work.kind == StudyPlanner.Kind.TASK }
                                        ?.let { "due ${Fmt.dueText(it)}" },
                                ).joinToString(" · "),
                            )
                        },
                        trailingContent = { Checkbox(checked = on, onCheckedChange = null) },
                    ) {
                        Text(
                            b.work.title,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if (plan.unplanned.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Did not fit", style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.error)
                plan.unplanned.forEach { (w, left) ->
                    Text(
                        "${w.title} · ${Fmt.duration(left)} left" + (w.due?.let { " · due ${Fmt.dueText(it)}" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private val CAPS = listOf(2 * 60, 3 * 60, 4 * 60, 6 * 60)
private const val DEFAULT_CAP = 3 * 60
private const val DAY_FROM_MIN = 9 * 60
private const val DAY_UNTIL_MIN = 20 * 60
private const val WORKDAYS = 5
private const val MINUTE = 60_000L
private const val DEFAULT_TASK_MIN = 60
private const val DEFAULT_LECTURE_MIN = 90
private const val TASK_LOOKAHEAD_MS = 7L * 24 * 3_600_000
private const val ROUND = 5
private const val MIN_RATE = 0.5f
