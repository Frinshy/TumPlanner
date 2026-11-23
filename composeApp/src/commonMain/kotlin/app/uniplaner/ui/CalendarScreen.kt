@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.data.label
import app.uniplaner.shared.model.EventView
import app.uniplaner.shared.model.TaskView
import app.uniplaner.shared.model.TimeGrid
import app.uniplaner.shared.model.rooms
import app.uniplaner.ui.theme.colors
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

/**
 * F2: agenda, day and week views of sessions, own events and task deadlines. Tap a session for rooms, notes and
 * hiding. [create] opens the new-event dialog on the shown day.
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
    val sync by model.sync.collectAsState()
    val shorts = courses.associate { it.id to it.short }
    val today = Fmt.today()
    var view by rememberSaveable { mutableStateOf(CalView.WEEK) }
    var anchor by rememberSaveable { mutableLongStateOf(today.toEpochDays()) }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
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
    val title = "${Fmt.month(days.first())} ${days.first().year}"

    AppPage(
        title = title,
        subtitle = syncLine(sync),
        collapsing = false,
        maxContentWidth = null,
        actions = {
            if (!isCurrent) IconButton(onClick = { anchor = today.toEpochDays() }) { Icon(Icons.Rounded.Today, "Go to today") }
            CommonActions(model)
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                    CalView.entries.forEachIndexed { i, v ->
                        ToggleButton(
                            checked = view == v,
                            onCheckedChange = { view = v },
                            shapes = connectedShapes(i, CalView.entries.size),
                            modifier = Modifier.weight(1f),
                        ) { Text(v.label, maxLines = 1) }
                    }
                }
                if (hiddenCount > 0 || showHidden) {
                    IconToggleButton(checked = showHidden, onCheckedChange = { showHidden = it }) {
                        Icon(
                            if (showHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                            if (showHidden) "Stop showing $hiddenCount hidden sessions" else "Show $hiddenCount hidden sessions",
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { anchor -= step }) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, if (view == CalView.DAY) "Previous day" else "Previous week")
                }
                Text(
                    if (days.size == 1) Fmt.dayLong(days[0]) else "${Fmt.day(days.first())} – ${Fmt.day(days.last())}",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { anchor += step }) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, if (view == CalView.DAY) "Next day" else "Next week")
                }
            }
            val bottom = padding.calculateBottomPadding()
            when (view) {
                CalView.AGENDA -> Agenda(days, today, shown, tasks, bottom) { open = it }
                CalView.DAY -> TimeGridView(days, today, shown, tasks, shorts, bottom) { open = it }
                CalView.WEEK -> {
                    // Weekends only when something happens on them.
                    val busy =
                        days.filter { d ->
                            d.dayOfWeek < DayOfWeek.SATURDAY ||
                                on(d, shown, tasks).let { it.first.isNotEmpty() || it.second.isNotEmpty() }
                        }
                    TimeGridView(busy, today, shown, tasks, shorts, bottom) { open = it }
                }
            }
        }
    }
    open?.let { id -> EventDetailsSheet(model, id) { open = null } }
    if (create) {
        // New events land on the shown day, or today when this week is shown.
        val day = if (view == CalView.DAY || !isCurrent) date else today
        EventEditorDialog(
            null,
            day,
            onSave = {
                model.saveEvent(null, it)
                onCreateHandled()
            },
            onDismiss = onCreateHandled,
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
    bottom: Dp,
    onOpen: (String) -> Unit,
) {
    val now = Fmt.now()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottom)) {
        for (day in days) {
            val (dayEvents, dayTasks) = on(day, events, tasks)
            item(key = "h$day") { Section(if (day == today) "Today · ${Fmt.dayLong(day)}" else Fmt.dayLong(day)) }
            if (dayEvents.isEmpty() && dayTasks.isEmpty()) {
                item(key = "e$day") {
                    Text(
                        "Free",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                }
            }
            items(dayEvents, key = { "$day/${it.id}" }) { EventCard(it, now) { onOpen(it.id) } }
            items(dayTasks, key = { "$day/${it.id}" }) { t -> DeadlineItem(t) }
        }
    }
}

@Composable
private fun DeadlineItem(t: TaskView) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Rounded.Assignment, null)
            Column(Modifier.weight(1f)) {
                Text(
                    listOfNotNull("Due ${t.due?.let(Fmt::time).orEmpty()}", t.origin.label, t.courseName).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(t.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (t.done) Icon(Icons.Rounded.EventAvailable, "Done")
        }
    }
}

/** Hour grid with one column per day. Overlapping sessions share the column width. */
@Composable
private fun TimeGridView(
    days: List<LocalDate>,
    today: LocalDate,
    events: List<EventView>,
    tasks: List<TaskView>,
    shorts: Map<String, String>,
    bottom: Dp,
    onOpen: (String) -> Unit,
) {
    val perDay = days.map { on(it, events, tasks) }
    val timed = perDay.flatMap { it.first }.filter { !it.source.allDay }
    val (first, last) = hourRange(timed)
    val now = Fmt.now()
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    // Open on the current hour rather than at the top of the day.
    LaunchedEffect(first) {
        val hour = Fmt.local(now).hour
        if (hour > first + 1) scroll.scrollTo(with(density) { (HOUR_HEIGHT * (hour - first - 1)).roundToPx() })
    }
    Column(Modifier.fillMaxSize()) {
        // Day names plus all-day events and deadlines, which have no place on the hour grid.
        Row(Modifier.fillMaxWidth().padding(start = HOUR_LABEL, end = 4.dp, bottom = 4.dp)) {
            days.forEachIndexed { i, d ->
                val (dayEvents, dayTasks) = perDay[i]
                Column(Modifier.weight(1f).padding(horizontal = 1.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (days.size > 1) DayHeader(d, d == today)
                    dayEvents.filter { it.source.allDay }.forEach {
                        Chip(it.source.title, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer) {
                            onOpen(it.id)
                        }
                    }
                    dayTasks.take(MAX_CHIPS).forEach { t ->
                        Chip(
                            "${t.due?.let(Fmt::time)} ${t.title}",
                            MaterialTheme.colorScheme.secondaryContainer,
                            MaterialTheme.colorScheme.onSecondaryContainer,
                            null,
                        )
                    }
                    if (dayTasks.size > MAX_CHIPS) Text("+${dayTasks.size - MAX_CHIPS}", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxSize().verticalScroll(scroll).padding(end = 4.dp, top = 8.dp, bottom = bottom)) {
            Column(Modifier.width(HOUR_LABEL)) {
                (first until last).forEach { h ->
                    Text(
                        "${h.toString().padStart(2, '0')}:00",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.height(HOUR_HEIGHT).offset(y = (-6).dp).padding(start = 6.dp),
                    )
                }
            }
            days.forEachIndexed { i, d ->
                DayColumn(d, perDay[i].first.filter { !it.source.allDay }, first, last, now, shorts, Modifier.weight(1f), onOpen)
            }
        }
    }
}

/** "Tue" over the day number; today's number sits in a filled circle. */
@Composable
private fun DayHeader(
    d: LocalDate,
    isToday: Boolean,
) {
    val c = MaterialTheme.colorScheme
    Text(
        Fmt.weekday(d.dayOfWeek),
        style = MaterialTheme.typography.labelMedium,
        color = if (isToday) c.primary else c.onSurfaceVariant,
    )
    Box(
        Modifier
            .padding(vertical = 2.dp)
            .size(32.dp)
            .clip(CircleShape)
            .background(if (isToday) c.primary else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            d.day.toString(),
            style = MaterialTheme.typography.titleSmall,
            color = if (isToday) c.onPrimary else c.onSurface,
        )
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
    val c = MaterialTheme.colorScheme

    fun y(ms: Long): Dp = HOUR_HEIGHT * ((ms.coerceIn(origin, end) - origin).toFloat() / HOUR_MS)
    BoxWithConstraints(modifier.height(HOUR_HEIGHT * (last - first)).padding(horizontal = 1.dp)) {
        val width = maxWidth
        (0 until last - first).forEach { h ->
            HorizontalDivider(Modifier.offset(y = HOUR_HEIGHT * h), color = c.outlineVariant.copy(alpha = GRID_ALPHA))
        }
        TimeGrid.layout(events, { it.source.start }, { it.source.end }).forEach { slot ->
            val e = slot.item
            val top = y(slot.start)
            val height = (y(slot.end) - top).coerceAtLeast(MIN_BLOCK)
            val laneWidth = width / slot.lanes
            val live = now in e.source.start until e.source.end
            val wide = laneWidth >= WIDE_BLOCK
            val short = e.courseId?.let(shorts::get)
            val kind = e.source.kind.colors()
            val color = if (live) c.onPrimary else kind.content
            Column(
                Modifier
                    .offset(x = laneWidth * slot.lane, y = top)
                    .width(laneWidth - 2.dp)
                    .height(height - 2.dp)
                    .clip(RoundedCornerShape(BLOCK_CORNER))
                    .background(if (live) c.primary else kind.container)
                    .alpha(if (e.visible) 1f else HIDDEN_ALPHA)
                    .clickable { onOpen(e.id) }
                    .semantics { contentDescription = "${e.source.title}, ${Fmt.time(e.source.start)} to ${Fmt.time(e.source.end)}" }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            ) {
                val room =
                    e.source
                        .rooms()
                        .firstOrNull()
                        ?.let { it.second ?: it.first }
                val facts = listOfNotNull(Fmt.time(e.source.start), e.source.kind.label, room)
                BlockText(if (wide || short == null) e.source.title else short, color, MaterialTheme.typography.labelLarge, 2)
                // Narrow blocks: one fact per line, so nothing breaks mid-word.
                if (wide) BlockText(facts.joinToString(" · "), color) else facts.forEach { BlockText(it, color) }
            }
        }
        if (now in origin until end) {
            Box(
                Modifier
                    .offset(y = y(now) - 1.dp)
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(c.error),
            )
            Box(
                Modifier
                    .offset(x = (-4).dp, y = y(now) - 5.dp)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(c.error),
            )
        }
    }
}

@Composable
private fun BlockText(
    text: String,
    color: Color,
    style: TextStyle = MaterialTheme.typography.labelSmall,
    lines: Int = 1,
) = Text(text, style = style, color = color, maxLines = lines, overflow = TextOverflow.Ellipsis)

@Composable
private fun Chip(
    text: String,
    color: Color,
    content: Color,
    onClick: (() -> Unit)?,
) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = content,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = 1.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(color)
                .let { if (onClick != null) it.clickable(onClick = onClick) else it }
                .padding(horizontal = 4.dp, vertical = 2.dp),
    )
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

private val HOUR_HEIGHT = 60.dp
private val HOUR_LABEL = 48.dp
private val MIN_BLOCK = 22.dp
private val WIDE_BLOCK = 140.dp
private val BLOCK_CORNER = 10.dp
private const val HOUR_MS = 3_600_000L
private const val HOURS = 24
private const val DEFAULT_FIRST = 8
private const val DEFAULT_LAST = 20
private const val WEEK_DAYS = 7
private const val MAX_CHIPS = 2
private const val HIDDEN_ALPHA = 0.45f
private const val GRID_ALPHA = 0.5f
