package app.uniplaner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.data.label
import app.uniplaner.shared.model.EventKind
import app.uniplaner.shared.model.EventView
import app.uniplaner.shared.model.TaskView
import app.uniplaner.shared.model.TimeGrid
import app.uniplaner.shared.model.rooms
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

private enum class CalView(
    val label: String,
) {
    AGENDA("Agenda"),
    DAY("Day"),
    WEEK("Week"),
}

/** F2: agenda, day and week views of sessions, own events and task deadlines. Tap a session for rooms, notes and hiding. */
@Composable
fun CalendarScreen(
    model: AppModel,
    modifier: Modifier = Modifier,
) {
    val events by model.events.collectAsState()
    val tasks by model.tasks.collectAsState()
    val courses by model.courses.collectAsState()
    val shorts = courses.associate { it.id to it.short }
    val today = Fmt.today()
    var view by rememberSaveable { mutableStateOf(CalView.WEEK) }
    var anchor by rememberSaveable { mutableLongStateOf(today.toEpochDays()) }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val date = LocalDate.fromEpochDays(anchor)
    val monday = date.minus(date.dayOfWeek.ordinal, DateTimeUnit.DAY)
    val shown = events.filter { showHidden || it.visible }
    val days =
        when (view) {
            CalView.DAY -> listOf(date)
            else -> (0 until WEEK_DAYS).map { monday.plus(it, DateTimeUnit.DAY) }
        }
    val step = if (view == CalView.DAY) 1 else WEEK_DAYS
    val isCurrent = if (view == CalView.DAY) date == today else monday == today.minus(today.dayOfWeek.ordinal, DateTimeUnit.DAY)
    val hiddenCount = events.count { !it.visible }

    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                CalView.entries.forEach { v ->
                    SegmentedButton(
                        selected = view == v,
                        onClick = { view = v },
                        shape = SegmentedButtonDefaults.itemShape(v.ordinal, CalView.entries.size),
                    ) { Text(v.label) }
                }
            }
            if (hiddenCount > 0 || showHidden) {
                FilterChip(
                    selected = showHidden,
                    onClick = { showHidden = !showHidden },
                    label = { Text("Hidden ($hiddenCount)") },
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { anchor -= step }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous") }
            Text(
                if (days.size == 1) Fmt.day(days[0]) else "${Fmt.day(days.first())} – ${Fmt.day(days.last())}",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { anchor = today.toEpochDays() }, enabled = !isCurrent) { Text("Today") }
            IconButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, "New event") }
            IconButton(onClick = { anchor += step }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next") }
        }
        when (view) {
            CalView.AGENDA -> Agenda(days, today, shown, tasks) { open = it }
            CalView.DAY -> TimeGridView(days, today, shown, tasks, shorts) { open = it }
            CalView.WEEK -> {
                // Weekends only when something happens on them.
                val busy =
                    days.filter { d ->
                        d.dayOfWeek < DayOfWeek.SATURDAY ||
                            on(d, shown, tasks).let { it.first.isNotEmpty() || it.second.isNotEmpty() }
                    }
                TimeGridView(busy, today, shown, tasks, shorts) { open = it }
            }
        }
    }
    open?.let { id -> EventDetailsSheet(model, id) { open = null } }
    if (adding) {
        // New events land on the shown day, or today when this week is shown.
        val day = if (view == CalView.DAY || !isCurrent) date else today
        EventEditorDialog(
            null,
            day,
            onSave = {
                model.saveEvent(null, it)
                adding = false
            },
            onDismiss = { adding = false },
        )
    }
}

/** Events overlapping [day] and tasks due on it. */
private fun on(
    day: LocalDate,
    events: List<EventView>,
    tasks: List<TaskView>,
): Pair<List<EventView>, List<TaskView>> {
    val from = Fmt.startOf(day)
    val to = Fmt.startOf(day.plus(1, DateTimeUnit.DAY))
    return events.filter { it.source.start < to && it.source.end > from }.sortedBy { it.source.start } to
        tasks.filter { t -> t.due?.let { it in from until to } == true }.sortedBy { it.due }
}

@Composable
private fun Agenda(
    days: List<LocalDate>,
    today: LocalDate,
    events: List<EventView>,
    tasks: List<TaskView>,
    onOpen: (String) -> Unit,
) {
    val now = Fmt.now()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        for (day in days) {
            val (dayEvents, dayTasks) = on(day, events, tasks)
            item(key = "h$day") { Section(if (day == today) "${Fmt.day(day)} · today" else Fmt.day(day)) }
            if (dayEvents.isEmpty() && dayTasks.isEmpty()) item(key = "e$day") { Empty("Free") }
            items(dayEvents, key = { "$day/${it.id}" }) { EventCard(it, now) { onOpen(it.id) } }
            items(dayTasks, key = { "$day/${it.id}" }) { t -> DeadlineItem(t) }
        }
    }
}

@Composable
private fun DeadlineItem(t: TaskView) {
    ListItem(
        overlineContent = { Text("Deadline ${t.due?.let(Fmt::time).orEmpty()} · ${t.origin.label}") },
        supportingContent = t.courseName?.let { { Text(it) } },
        modifier = Modifier.padding(horizontal = 4.dp),
    ) { Text(t.title) }
}

/** Hour grid with one column per day. Overlapping sessions share the column width. */
@Composable
private fun TimeGridView(
    days: List<LocalDate>,
    today: LocalDate,
    events: List<EventView>,
    tasks: List<TaskView>,
    shorts: Map<String, String>,
    onOpen: (String) -> Unit,
) {
    val perDay = days.map { on(it, events, tasks) }
    val timed = perDay.flatMap { it.first }.filter { !it.source.allDay }
    val (first, last) = hourRange(timed)
    val now = Fmt.now()
    Column(Modifier.fillMaxSize()) {
        // Day names plus all-day events and deadlines, which have no place on the hour grid.
        Row(Modifier.fillMaxWidth().padding(start = HOUR_LABEL, end = 4.dp)) {
            days.forEachIndexed { i, d ->
                val (dayEvents, dayTasks) = perDay[i]
                Column(Modifier.weight(1f).padding(horizontal = 1.dp)) {
                    Text(
                        if (days.size == 1) "" else "${Fmt.weekday(d.dayOfWeek)} ${d.day}.",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (d == today) FontWeight.Bold else null,
                        color = if (d == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    dayEvents.filter { it.source.allDay }.forEach {
                        Chip(
                            it.source.title,
                            MaterialTheme.colorScheme.tertiaryContainer,
                        ) { onOpen(it.id) }
                    }
                    dayTasks.take(MAX_CHIPS).forEach { t ->
                        Chip("${t.due?.let(Fmt::time)} ${t.title}", MaterialTheme.colorScheme.errorContainer, null)
                    }
                    if (dayTasks.size > MAX_CHIPS) Text("+${dayTasks.size - MAX_CHIPS}", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(end = 4.dp, bottom = 24.dp)) {
            Column(Modifier.width(HOUR_LABEL)) {
                (first until last).forEach { h ->
                    Text(
                        "${h.toString().padStart(2, '0')}:00",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.height(HOUR_HEIGHT).padding(start = 6.dp),
                    )
                }
            }
            days.forEachIndexed { i, d ->
                DayColumn(d, perDay[i].first.filter { !it.source.allDay }, first, last, now, shorts, Modifier.weight(1f), onOpen)
            }
        }
    }
}

@Composable
private fun DayColumn(
    day: LocalDate,
    events: List<EventView>,
    first: Int,
    last: Int,
    now: Long,
    shorts: Map<String, String>,
    modifier: Modifier,
    onOpen: (String) -> Unit,
) {
    val origin = Fmt.startOf(day) + first * HOUR_MS
    val end = origin + (last - first) * HOUR_MS

    fun y(ms: Long): Dp = HOUR_HEIGHT * ((ms.coerceIn(origin, end) - origin).toFloat() / HOUR_MS)
    BoxWithConstraints(modifier.height(HOUR_HEIGHT * (last - first)).padding(horizontal = 1.dp)) {
        val width = maxWidth
        (0 until last - first).forEach { h ->
            HorizontalDivider(Modifier.offset(y = HOUR_HEIGHT * h), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }
        TimeGrid.layout(events, { it.source.start }, { it.source.end }).forEach { slot ->
            val e = slot.item
            val top = y(slot.start)
            val height = (y(slot.end) - top).coerceAtLeast(MIN_BLOCK)
            val laneWidth = width / slot.lanes
            val live = now in e.source.start until e.source.end
            val wide = laneWidth >= WIDE_BLOCK
            val short = e.courseId?.let(shorts::get)
            Column(
                Modifier
                    .offset(x = laneWidth * slot.lane, y = top)
                    .width(laneWidth - 2.dp)
                    .height(height - 2.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (live) MaterialTheme.colorScheme.primary else e.source.kind.container())
                    .alpha(if (e.visible) 1f else HIDDEN_ALPHA)
                    .clickable { onOpen(e.id) }
                    .padding(4.dp),
            ) {
                val color = if (live) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                val room =
                    e.source
                        .rooms()
                        .firstOrNull()
                        ?.let { it.second ?: it.first }
                val facts = listOfNotNull(Fmt.time(e.source.start), e.source.kind.label, room)
                BlockText(if (wide || short == null) e.source.title else short, color, MaterialTheme.typography.labelMedium, 2)
                // Narrow blocks: one fact per line, so nothing breaks mid-word.
                if (wide) BlockText(facts.joinToString(" · "), color) else facts.forEach { BlockText(it, color) }
            }
        }
        if (now in origin until end) {
            Box(
                Modifier
                    .offset(y = y(now))
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(MaterialTheme.colorScheme.error),
            )
        }
    }
}

@Composable
private fun BlockText(
    text: String,
    color: androidx.compose.ui.graphics.Color,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.labelSmall,
    lines: Int = 1,
) = Text(text, style = style, color = color, maxLines = lines, overflow = TextOverflow.Ellipsis)

@Composable
private fun Chip(
    text: String,
    color: androidx.compose.ui.graphics.Color,
    onClick: (() -> Unit)?,
) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = 1.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(color)
                .let { if (onClick != null) it.clickable(onClick = onClick) else it }
                .padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

@Composable
private fun EventKind.container() =
    when (this) {
        EventKind.LECTURE -> MaterialTheme.colorScheme.primaryContainer
        EventKind.TUTORIAL -> MaterialTheme.colorScheme.tertiaryContainer
        EventKind.EXAM -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
    }

/** 8 to 20 by default, widened to fit every session shown. */
private fun hourRange(events: List<EventView>): Pair<Int, Int> {
    var first = DEFAULT_FIRST
    var last = DEFAULT_LAST
    for (e in events) {
        val s = Fmt.local(e.source.start)
        val end = Fmt.local(e.source.end)
        first = minOf(first, s.hour)
        if (end.date == s.date) last = maxOf(last, end.hour + if (end.minute > 0) 1 else 0) else last = HOURS
    }
    return first to last.coerceAtMost(HOURS)
}

private val HOUR_HEIGHT = 56.dp
private val HOUR_LABEL = 44.dp
private val MIN_BLOCK = 20.dp
private val WIDE_BLOCK = 140.dp
private const val HOUR_MS = 3_600_000L
private const val HOURS = 24
private const val DEFAULT_FIRST = 8
private const val DEFAULT_LAST = 20
private const val WEEK_DAYS = 7
private const val MAX_CHIPS = 2
private const val HIDDEN_ALPHA = 0.45f
