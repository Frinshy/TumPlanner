@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.shared.model.CalendarPrefs
import app.tumplanner.shared.model.PlanPrefs
import app.tumplanner.shared.model.PlayerPrefs
import app.tumplanner.shared.model.Preferences
import app.tumplanner.shared.model.TargetPrefs
import app.tumplanner.shared.model.TaskPrefs
import app.tumplanner.shared.model.TimerPrefs
import app.tumplanner.shared.model.TodayPrefs
import app.tumplanner.shared.model.WidgetPrefs
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.AppPage
import app.tumplanner.ui.components.ListColumns
import app.tumplanner.ui.components.LocalWindowClass
import app.tumplanner.ui.components.MinuteListEditor
import app.tumplanner.ui.components.Section
import app.tumplanner.ui.components.SegmentedToggle
import app.tumplanner.ui.components.SettingLabel
import app.tumplanner.ui.components.StepperRow
import app.tumplanner.ui.components.SwitchRow
import app.tumplanner.ui.components.TimeButton
import app.tumplanner.ui.components.groupColors
import app.tumplanner.ui.fmt
import app.tumplanner.ui.tasks.estimateLabel
import app.tumplanner.ui.theme.Dimens
import kotlinx.datetime.DayOfWeek

/**
 * Everything about how the app works that the user can change: the study timer, planning, study targets, the
 * calendar and times, the player, Today, tasks and the widgets. Synced ([Preferences]), so every device agrees.
 */
@Composable
fun CustomizeScreen(
    model: AppModel,
    onBack: () -> Unit,
) {
    val prefs by model.prefs.collectAsState()
    val courses by model.courses.collectAsState()
    var confirmReset by remember { mutableStateOf(false) }
    val wide = LocalWindowClass.current.twoPane
    val set = model::setPrefs
    AppPage("Customize", onBack = onBack, maxWidth = if (wide) null else Dimens.readable) { padding ->
        val first: LazyListScope.() -> Unit = {
            item(key = "intro") {
                Text(
                    "These settings sync to all your devices. Theme and notifications are set per device, in Settings.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                )
            }
            item(key = "timerH") { Section("Study timer") }
            item(key = "timer") {
                TimerSettings(prefs.timer, courses.filter { !it.hidden }.map { it.id to it.short }) { t -> set { it.copy(timer = t) } }
            }
            item(key = "planH") { Section("Plan my week") }
            item(key = "plan") { PlanSettings(prefs.plan) { p -> set { it.copy(plan = p) } } }
            item(key = "targetsH") { Section("Study targets") }
            item(key = "targets") {
                TargetSettings(prefs.targets, courses.filter { !it.hidden }.map { it.id to it.short }) { t -> set { it.copy(targets = t) } }
            }
            item(key = "tasksH") { Section("Tasks") }
            item(key = "tasks") { TaskSettings(prefs.tasks) { t -> set { it.copy(tasks = t) } } }
        }
        val second: LazyListScope.() -> Unit = {
            item(key = "todayH") { Section("Today and start") }
            item(key = "today") { TodaySettings(prefs.today) { t -> set { it.copy(today = t) } } }
            item(key = "calendarH") { Section("Calendar and time") }
            item(key = "calendar") { CalendarSettings(prefs.calendar) { c -> set { it.copy(calendar = c) } } }
            item(key = "playerH") { Section("Lecture player") }
            item(key = "player") { PlayerSettings(prefs.player) { p -> set { it.copy(player = p) } } }
            if (hasWidgets) {
                item(key = "widgetsH") { Section("Home-screen widgets") }
                item(key = "widgets") { WidgetSettings(prefs.widgets) { w -> set { it.copy(widgets = w) } } }
            }
            item(key = "reset") {
                OutlinedButton(onClick = { confirmReset = true }, modifier = Modifier.padding(top = 24.dp, bottom = 16.dp)) {
                    Icon(Icons.Rounded.RestartAlt, null, Modifier.padding(end = 8.dp))
                    Text("Reset to defaults")
                }
            }
        }
        ListColumns(
            padding,
            if (wide) {
                listOf(first, second)
            } else {
                listOf({
                    first()
                    second()
                })
            },
        )
    }
    if (confirmReset) {
        ConfirmDialog(
            title = "Reset to defaults?",
            text = "Every setting on this page goes back to how TumPlanner came, on all your devices. You can undo it right after.",
            confirm = "Reset",
            onConfirm = model::resetPrefs,
            onDismiss = { confirmReset = false },
        )
    }
}

/** Rows of one card: each gets its place in the segmented group. Null rows are left out. */
@Composable
private fun Rows(vararg rows: (@Composable (ListItemShapes) -> Unit)?) {
    val shown = rows.filterNotNull()
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        shown.forEachIndexed { i, row -> row(ListItemDefaults.segmentedShapes(i, shown.size)) }
    }
}

/** A row with a title and its control below. */
@Composable
private fun ControlRow(
    label: String,
    shapes: ListItemShapes,
    hint: String? = null,
    control: @Composable () -> Unit,
) {
    SegmentedListItem(
        shapes = shapes,
        colors = groupColors(),
        supportingContent = {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                hint?.let { Text(it) }
                control()
            }
        },
    ) { Text(label) }
}

private fun minutes(m: Int) = Fmt.duration(m)

@Composable
private fun TimerSettings(
    t: TimerPrefs,
    courses: List<Pair<String, String>>,
    onChange: (TimerPrefs) -> Unit,
) {
    val lengths = t.presets + 0

    fun label(m: Int) = if (m == 0) "Free" else "$m min"
    Rows(
        { s ->
            ControlRow("Focus lengths", s, "Offered when you start the timer, besides a free session.") {
                MinuteListEditor(
                    t.presets,
                    { onChange(t.copy(presets = it)) },
                    TimerPrefs.MAX_FOCUS,
                    TimerPrefs.MAX_PRESETS,
                    ::label,
                    "Add a focus length",
                )
            }
        },
        { s ->
            ControlRow("Starts with", s) {
                SegmentedToggle(lengths, t.defaultMin, ::label, { onChange(t.copy(defaultMin = it)) }, Modifier.fillMaxWidth())
            }
        },
        { s ->
            ControlRow("Course", s, "Picked when the timer opens.") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(t.defaultCourseId == null, { onChange(t.copy(defaultCourseId = null)) }, { Text("None") })
                    courses.forEach { (id, short) ->
                        FilterChip(t.defaultCourseId == id, { onChange(t.copy(defaultCourseId = id)) }, { Text(short) })
                    }
                }
            }
        },
        if (hasWidgets) {
            { s ->
                ControlRow("Quick Settings tile", s, "What a tap on the tile starts.") {
                    SegmentedToggle(lengths, t.tileMin, ::label, { onChange(t.copy(tileMin = it)) }, Modifier.fillMaxWidth())
                }
            }
        } else {
            null
        },
        { s ->
            SwitchRow(
                "Breaks between blocks",
                t.pomodoro,
                { onChange(t.copy(pomodoro = it)) },
                s,
                "After a focus block, a break with a notification when it ends. A cycle ends with a long break.",
            )
        },
        if (t.pomodoro) {
            { s ->
                StepperRow(
                    "Short break",
                    t.shortBreakMin,
                    { onChange(t.copy(shortBreakMin = it)) },
                    1..TimerPrefs.MAX_BREAK,
                    s,
                    format = ::minutes,
                )
            }
        } else {
            null
        },
        if (t.pomodoro) {
            { s ->
                StepperRow(
                    "Long break",
                    t.longBreakMin,
                    { onChange(t.copy(longBreakMin = it)) },
                    1..TimerPrefs.MAX_BREAK,
                    s,
                    step = 5,
                    format = ::minutes,
                )
            }
        } else {
            null
        },
        if (t.pomodoro) {
            { s ->
                StepperRow(
                    "Blocks per cycle",
                    t.longBreakEvery,
                    { onChange(t.copy(longBreakEvery = it)) },
                    2..TimerPrefs.MAX_CYCLE,
                    s,
                    hint = "The long break comes after this many.",
                )
            }
        } else {
            null
        },
        if (t.pomodoro) {
            { s ->
                SwitchRow(
                    "Start the next block by itself",
                    t.autoContinue,
                    { onChange(t.copy(autoContinue = it)) },
                    s,
                    "Within a cycle, when a break ends. Off: the timer stops and reminds you.",
                )
            }
        } else {
            null
        },
    )
}

@Composable
private fun PlanSettings(
    p: PlanPrefs,
    onChange: (PlanPrefs) -> Unit,
) {
    Rows(
        { s ->
            ControlRow("Working hours", s, "Blocks only go between these times.") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeButton("From", p.fromMin, { onChange(p.copy(fromMin = it)) })
                    TimeButton("Until", p.untilMin, { onChange(p.copy(untilMin = it)) })
                }
            }
        },
        { s ->
            ControlRow("Days", s, "The weekend can still be added for one plan.") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DayOfWeek.entries.forEach { d ->
                        val iso = d.ordinal + 1
                        val on = iso in p.days
                        FilterChip(
                            on,
                            { onChange(p.copy(days = if (on) p.days - iso else p.days + iso)) },
                            { Text(Fmt.weekday(d)) },
                            enabled = !on || p.days.size > 1,
                        )
                    }
                }
            }
        },
        { s ->
            StepperRow(
                "At most per day",
                p.dailyCapMin,
                { onChange(p.copy(dailyCapMin = it)) },
                30..12 * 60,
                s,
                step = 30,
                format = ::minutes,
            )
        },
        { s ->
            StepperRow("Longest block", p.maxBlockMin, { onChange(p.copy(maxBlockMin = it)) }, 15..4 * 60, s, step = 15, format = ::minutes)
        },
        { s ->
            StepperRow(
                "Shortest block",
                p.minBlockMin,
                { onChange(p.copy(minBlockMin = it)) },
                15..p.maxBlockMin,
                s,
                step = 5,
                format = ::minutes,
            )
        },
        { s ->
            StepperRow(
                "Break around blocks",
                p.breakMin,
                { onChange(p.copy(breakMin = it)) },
                0..60,
                s,
                step = 5,
                hint = "Kept free before and after sessions and other blocks.",
                format = ::minutes,
            )
        },
        { s ->
            StepperRow(
                "Task without an estimate",
                p.defaultTaskMin,
                { onChange(p.copy(defaultTaskMin = it)) },
                15..8 * 60,
                s,
                step = 15,
                format = ::minutes,
            )
        },
    )
}

@Composable
private fun TargetSettings(
    t: TargetPrefs,
    courses: List<Pair<String, String>>,
    onChange: (TargetPrefs) -> Unit,
) {
    Rows(
        { s ->
            StepperRow(
                "Hours per ECTS",
                t.hoursPerEcts,
                { onChange(t.copy(hoursPerEcts = it)) },
                20..40,
                s,
                hint = "TUM counts 30 hours of work for one credit.",
                format = { "$it h" },
            )
        },
        { s ->
            StepperRow("Weeks in a semester", t.semesterWeeks, { onChange(t.copy(semesterWeeks = it)) }, 1..30, s, format = { "$it weeks" })
        },
        { s ->
            ControlRow("Grade goal", s, "Preselected in Progress.") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    GOALS.forEach { g -> FilterChip(t.gradeGoal == g, { onChange(t.copy(gradeGoal = g)) }, { Text(g.fmt(1)) }) }
                }
            }
        },
        *courses
            .map<Pair<String, String>, @Composable (ListItemShapes) -> Unit> { (id, short) ->
                { s ->
                    val own = t.perCourseMin[id] ?: 0
                    StepperRow(
                        "$short, a week",
                        own,
                        { v -> onChange(t.copy(perCourseMin = if (v == 0) t.perCourseMin - id else t.perCourseMin + (id to v))) },
                        0..20 * 60,
                        s,
                        step = 30,
                        hint = if (own == 0) "From its ECTS" else "Your own target",
                        format = { if (it == 0) "Auto" else Fmt.duration(it) },
                    )
                }
            }.toTypedArray(),
    )
}

@Composable
private fun TaskSettings(
    t: TaskPrefs,
    onChange: (TaskPrefs) -> Unit,
) {
    Rows(
        { s ->
            ControlRow("Due time for a day without a time", s, "Quick add: \"sheet 4 fri\" is due on Friday at this time.") {
                TimeButton("Due at", t.quickDueMin, { onChange(t.copy(quickDueMin = it)) })
            }
        },
        { s ->
            ControlRow("Time estimates", s, "The choices on a task.") {
                MinuteListEditor(t.estimates, { onChange(t.copy(estimates = it.sorted())) }, 24 * 60, 8, ::estimateLabel, "Add an estimate")
            }
        },
        { s ->
            SwitchRow("New tasks are important", t.defaultPriority > 0, { onChange(t.copy(defaultPriority = if (it) 1 else 0)) }, s)
        },
        { s ->
            SwitchRow(
                "Clear old done tasks",
                t.hideDoneAfterDays != null,
                { onChange(t.copy(hideDoneAfterDays = if (it) DEFAULT_KEEP_DONE else null)) },
                s,
                "They leave the Done list after a while; nothing is deleted.",
            )
        },
        t.hideDoneAfterDays?.let { days ->
            { s ->
                StepperRow(
                    "Keep done tasks for",
                    days,
                    { onChange(t.copy(hideDoneAfterDays = it)) },
                    1..365,
                    s,
                    step = 7,
                    format = ::daysText,
                )
            }
        },
    )
}

@Composable
private fun TodaySettings(
    t: TodayPrefs,
    onChange: (TodayPrefs) -> Unit,
) {
    SettingLabel("Sections, top to bottom", Modifier.padding(bottom = 8.dp))
    Rows(
        *t.order
            .mapIndexed<String, @Composable (ListItemShapes) -> Unit> { i, card ->
                { s ->
                    val on = t.shows(card)
                    val name = CARD_LABELS[card] ?: card

                    fun move(by: Int) = onChange(t.copy(order = t.order.toMutableList().apply { add(i + by, removeAt(i)) }))
                    SegmentedListItem(
                        onClick = { onChange(t.copy(hidden = if (on) t.hidden + card else t.hidden - card)) },
                        shapes = s,
                        colors = groupColors(),
                        verticalAlignment = Alignment.CenterVertically,
                        leadingContent = { Switch(checked = on, onCheckedChange = null) },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { move(-1) }, enabled = i > 0) { Icon(Icons.Rounded.KeyboardArrowUp, "Move $name up") }
                                IconButton(onClick = { move(1) }, enabled = i < t.order.lastIndex) {
                                    Icon(Icons.Rounded.KeyboardArrowDown, "Move $name down")
                                }
                            }
                        },
                    ) { Text(name, color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }.toTypedArray(),
    )
    Spacer(Modifier.height(16.dp))
    Rows(
        { s ->
            ControlRow("Open the app on", s) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TodayPrefs.TABS.forEach { tab ->
                        FilterChip(t.startTab == tab, { onChange(t.copy(startTab = tab)) }, { Text(TAB_LABELS[tab] ?: tab) })
                    }
                }
            }
        },
        { s -> StepperRow("Due soon, days ahead", t.deadlineDays, { onChange(t.copy(deadlineDays = it)) }, 1..30, s, format = ::daysText) },
        { s -> StepperRow("Deadlines shown", t.maxDeadlines, { onChange(t.copy(maxDeadlines = it)) }, 1..20, s) },
        { s -> StepperRow("Exams, days ahead", t.examDays, { onChange(t.copy(examDays = it)) }, 7..365, s, step = 7, format = ::daysText) },
        { s -> StepperRow("Exams shown", t.maxExams, { onChange(t.copy(maxExams = it)) }, 1..20, s) },
    )
}

@Composable
private fun CalendarSettings(
    c: CalendarPrefs,
    onChange: (CalendarPrefs) -> Unit,
) {
    Rows(
        { s ->
            ControlRow("Opens with", s) {
                SegmentedToggle(
                    CalendarPrefs.VIEWS,
                    c.view,
                    { VIEW_LABELS[it] ?: it },
                    { onChange(c.copy(view = it)) },
                    Modifier.fillMaxWidth(),
                )
            }
        },
        { s ->
            ControlRow("Weeks start on", s) {
                SegmentedToggle(
                    WEEK_STARTS,
                    c.weekStart,
                    { Fmt.weekday(DayOfWeek(it)) },
                    { onChange(c.copy(weekStart = it)) },
                    Modifier.fillMaxWidth(),
                )
            }
        },
        { s ->
            ControlRow("Clock", s) {
                SegmentedToggle(listOf(false, true), c.hour12, {
                    if (it) "2:30 PM" else "14:30"
                }, { onChange(c.copy(hour12 = it)) }, Modifier.fillMaxWidth())
            }
        },
        { s ->
            StepperRow(
                "Day grid from",
                c.firstHour,
                { onChange(c.copy(firstHour = it)) },
                0..c.lastHour - 1,
                s,
                hint = "Sessions outside widen it.",
                format = { Fmt.clock(it * 60) },
            )
        },
        { s ->
            StepperRow("Day grid until", c.lastHour, { onChange(c.copy(lastHour = it)) }, c.firstHour + 1..24, s, format = {
                Fmt.clock(
                    it * 60,
                )
            })
        },
        { s ->
            SwitchRow("Always show the weekend", c.weekends, {
                onChange(c.copy(weekends = it))
            }, s, "Off: the week grid shows Saturday and Sunday only when something is on.")
        },
    )
}

@Composable
private fun PlayerSettings(
    p: PlayerPrefs,
    onChange: (PlayerPrefs) -> Unit,
) {
    Rows(
        { s ->
            ControlRow("Skip by", s, "Buttons, arrow keys and double-taps.") {
                SegmentedToggle(
                    PlayerPrefs.SKIP_OPTIONS,
                    p.skipSec,
                    { "$it s" },
                    { onChange(p.copy(skipSec = it)) },
                    Modifier.fillMaxWidth(),
                )
            }
        },
        { s ->
            StepperRow(
                "Offer to skip silence from",
                p.silenceSec,
                { onChange(p.copy(silenceSec = it)) },
                5..300,
                s,
                step = 5,
                format = { "$it s" },
            )
        },
        { s ->
            StepperRow(
                "Watched after",
                (p.watchedAt * PERCENT).toInt(),
                { onChange(p.copy(watchedAt = it / PERCENT)) },
                50..100,
                s,
                step = 5,
                hint = "Of the recording, up to the lecturer's cut. The last minutes are often empty.",
                format = { "$it %" },
            )
        },
        { s ->
            SwitchRow("Play the next lecture", p.autoplayNext, {
                onChange(p.copy(autoplayNext = it))
            }, s, "When one ends, the course's next recording starts.")
        },
        { s ->
            SwitchRow(
                "Speed per course",
                p.ratePerCourse,
                { onChange(p.copy(ratePerCourse = it)) },
                s,
                "Each course keeps the speed you last used for it. Off: one speed on this device.",
            )
        },
    )
}

@Composable
private fun WidgetSettings(
    w: WidgetPrefs,
    onChange: (WidgetPrefs) -> Unit,
) {
    Rows(
        { s -> StepperRow("Sessions, days ahead", w.days, { onChange(w.copy(days = it)) }, 1..30, s, format = ::daysText) },
        { s -> StepperRow("Exams, days ahead", w.examDays, { onChange(w.copy(examDays = it)) }, 7..365, s, step = 7, format = ::daysText) },
        { s -> StepperRow("Deadlines", w.maxDeadlines, { onChange(w.copy(maxDeadlines = it)) }, 1..40, s) },
        { s -> StepperRow("Recordings", w.maxRecordings, { onChange(w.copy(maxRecordings = it)) }, 1..40, s) },
    )
}

private fun daysText(d: Int) = if (d == 1) "1 day" else "$d days"

private val GOALS = listOf(1.0, 1.3, 1.5, 1.7, 2.0, 2.3, 2.5, 3.0, 3.5, 4.0)
private val WEEK_STARTS = listOf(1, 6, 7)
private const val DEFAULT_KEEP_DONE = 30
private const val PERCENT = 100.0

private val VIEW_LABELS = mapOf(CalendarPrefs.AUTO to "Automatic", CalendarPrefs.AGENDA to "Agenda", CalendarPrefs.WEEK to "Week")

private val TAB_LABELS =
    mapOf(
        TodayPrefs.TODAY to "Today",
        TodayPrefs.CALENDAR to "Calendar",
        TodayPrefs.TASKS to "Tasks",
        TodayPrefs.LECTURES to "Lectures",
        TodayPrefs.COURSES to "Courses",
    )

private val CARD_LABELS =
    mapOf(
        TodayPrefs.NOW to "Now and next",
        TodayPrefs.STATS to "Counters",
        TodayPrefs.EXAMS to "Exams",
        TodayPrefs.SCHEDULE to "Schedule",
        TodayPrefs.DEADLINES to "Due soon",
        TodayPrefs.CATCH_UP to "Catch up",
    )
