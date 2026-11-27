@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.shared.model.EventKind
import app.uniplaner.shared.model.EventView
import app.uniplaner.shared.model.LectureView
import app.uniplaner.shared.model.TaskView
import app.uniplaner.shared.model.TimeGrid
import app.uniplaner.shared.model.rooms
import app.uniplaner.ui.theme.Dimens
import app.uniplaner.ui.theme.eventColors
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

private enum class CalView(
    val label: String,
) {
    AGENDA("Agenda"),
    WEEK("Week"),
}

/**
 * Agenda and week views of sessions, own events and task deadlines, always Monday to Sunday. Phones open on the
 * agenda, wide windows on the week grid. Ctrl or Cmd with the arrow keys moves by a week, with T back to today.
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
    val details = LocalDetails.current
    val shorts = courses.associate { it.id to it.short }
    val today = Fmt.today()
    val compact = LocalWindowClass.current.compact
    var view by rememberSaveable { mutableStateOf(if (compact) CalView.AGENDA else CalView.WEEK) }
    var anchor by rememberSaveable { mutableLongStateOf(today.toEpochDays()) }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    var planning by rememberSaveable { mutableStateOf(false) }
    val date = LocalDate.fromEpochDays(anchor)
    val monday = date.minus(date.dayOfWeek.ordinal, DateTimeUnit.DAY)
    val shown = events.filter { showHidden || it.visible }
    val recordings = remember(lectures, shown) { lectures.recordingsFor(shown) }
    val days = (0 until WEEK_DAYS).map { monday.plus(it, DateTimeUnit.DAY) }
    val step = WEEK_DAYS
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
        onRefresh = model::syncNow.takeIf { view == CalView.AGENDA },
        refreshing = sync.manual,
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
            val range = "${Fmt.day(days.first())} – ${Fmt.day(days.last())}"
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
                TimeGridView(days, today, shown, tasks, shorts, recordings, model::openPlayer, padding) {
                    details.open(Detail.Event(it))
                }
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

/** One day of the agenda: sessions and deadlines in time order. */
private sealed interface AgendaItem {
    val at: Long

    data class Session(
        val e: EventView,
    ) : AgendaItem {
        override val at get() = e.source.start
    }

    data class Due(
        val t: TaskView,
    ) : AgendaItem {
        override val at get() = t.due ?: 0
    }
}

@Composable
private fun Agenda(
    days: List<LocalDate>,
    today: LocalDate,
    events: List<EventView>,
    tasks: List<TaskView>,
    recordings: Map<String, LectureView>,
    onWatch: (LectureView) -> Unit,
    padding: PaddingValues,
) {
    val now = Fmt.now()
    val perDay =
        days.map { day ->
            val (dayEvents, dayTasks) = on(day, events, tasks)
            day to (dayEvents.map { AgendaItem.Session(it) } + dayTasks.map { AgendaItem.Due(it) }).sortedBy { it.at }
        }
    val row: @Composable (AgendaItem, ListItemShapes) -> Unit = { item, shapes ->
        when (item) {
            is AgendaItem.Session -> EventRow(item.e, now, shapes, recording = recordings[item.e.id], onWatch = onWatch)
            is AgendaItem.Due -> DeadlineRow(item.t, shapes)
        }
    }
    if (LocalWindowClass.current.twoPane) {
        AgendaBoard(perDay, today, now, padding, row)
        return
    }
    // Phones: today's header sits at the top, so the earlier days are above it rather than in the way. Each day is
    // a header plus its items, or a "Free" line when it has none.
    val list = rememberLazyListState()
    val todayIndex =
        perDay
            .takeWhile { it.first != today }
            .sumOf { 1 + maxOf(it.second.size, 1) }
            .takeIf { today in days } ?: 0
    LaunchedEffect(days.first(), todayIndex) { list.scrollToItem(todayIndex) }
    AppList(padding, state = list) {
        for ((day, items) in perDay) {
            item(key = "h$day") {
                Section(if (day == today) "Today · ${Fmt.dayLong(day)}" else Fmt.dayLong(day), count = items.size.takeIf { it > 0 })
            }
            if (items.isEmpty()) {
                item(key = "e$day") {
                    Text(
                        "Free",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
            group(items, { "$day/" + it.key }) { item, shapes -> row(item, shapes) }
        }
    }
}

private val AgendaItem.key get() = if (this is AgendaItem.Session) e.id else (this as AgendaItem.Due).t.id

/**
 * Wide windows: the week as a board, one tonal column per day that scrolls on its own, so the whole week reads at
 * a glance instead of as one long list. Today's column is raised and opens on what is running or next; when the
 * columns do not all fit, the board scrolls sideways and starts at today.
 */
@Composable
private fun AgendaBoard(
    days: List<Pair<LocalDate, List<AgendaItem>>>,
    today: LocalDate,
    now: Long,
    padding: PaddingValues,
    row: @Composable (AgendaItem, ListItemShapes) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val board = rememberLazyListState()
    val todayIndex = days.indexOfFirst { it.first == today }
    LaunchedEffect(days.firstOrNull()?.first) { if (todayIndex > 0) board.scrollToItem(todayIndex) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val dir = LocalLayoutDirection.current
        val start = padding.calculateStartPadding(dir)
        val end = padding.calculateEndPadding(dir)
        val n = days.size.coerceAtLeast(1)
        val width = maxOf(DAY_COLUMN, (maxWidth - start - end - BOARD_GAP * (n - 1)) / n)
        LazyRow(
            Modifier.fillMaxSize(),
            state = board,
            contentPadding = PaddingValues(start = start, end = end, top = padding.calculateTopPadding(), bottom = BOARD_GAP),
            horizontalArrangement = Arrangement.spacedBy(BOARD_GAP),
        ) {
            items(days, key = { it.first.toString() }) { (day, items) ->
                val isToday = day == today
                Surface(
                    Modifier.width(width).fillMaxHeight(),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = if (isToday) c.surfaceContainer else c.surfaceContainerLow,
                    border = if (isToday) BorderStroke(2.dp, c.primary) else null,
                ) {
                    Column {
                        BoardDayHeader(day, isToday, past = day < today, count = items.size)
                        if (items.isEmpty()) {
                            Text(
                                "Free",
                                style = MaterialTheme.typography.bodyLarge,
                                color = c.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                            )
                        } else {
                            // Today opens on the session running or next rather than on the morning's.
                            val first = if (isToday) items.indexOfFirst { it.endsAt > now }.coerceAtLeast(0) else 0
                            val list = rememberLazyListState(initialFirstVisibleItemIndex = first)
                            CompositionLocalProvider(LocalRowContainer provides c.surfaceContainerHigh) {
                                AppList(PaddingValues(start = 8.dp, end = 8.dp, bottom = 8.dp), state = list) {
                                    group(items, { it.key }) { item, shapes -> row(item, shapes) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** When an agenda item is over: a session's end, a deadline's due time. */
private val AgendaItem.endsAt get() = if (this is AgendaItem.Session) e.source.end else at

/** A board column's head: the date on a cookie (filled for today), the weekday and month beside it, the count. */
@Composable
private fun BoardDayHeader(
    day: LocalDate,
    isToday: Boolean,
    past: Boolean,
    count: Int,
) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp)
            .alpha(if (past) PAST_HEADER_ALPHA else 1f)
            .semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(if (isToday) MaterialShapes.Cookie9Sided.toShape() else CircleShape)
                .background(if (isToday) c.primary else c.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                day.day.toString(),
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = if (isToday) c.onPrimary else c.onSurface,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                if (isToday) "Today" else Fmt.dayLong(day).substringBefore(','),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = if (isToday) c.primary else c.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (isToday) Fmt.dayLong(day).substringBefore(',') else Fmt.month(day),
                style = MaterialTheme.typography.labelMedium,
                color = c.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (count > 0) {
            Surface(shape = CircleShape, color = if (isToday) c.primaryContainer else c.secondaryContainer) {
                Text(
                    count.toString(),
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = if (isToday) c.onPrimaryContainer else c.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/** Hour grid with one column per day. Overlapping sessions share the column width. */
@Suppress("LongParameterList")
@Composable
private fun TimeGridView(
    days: List<LocalDate>,
    today: LocalDate,
    events: List<EventView>,
    tasks: List<TaskView>,
    shorts: Map<String, String>,
    recordings: Map<String, LectureView>,
    onWatch: (LectureView) -> Unit,
    padding: PaddingValues,
    onOpen: (String) -> Unit,
) {
    val details = LocalDetails.current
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
    val open = (details.current as? Detail.Event)?.id
    Column(Modifier.fillMaxSize().padding(start = padding.calculateStartPadding(LocalLayoutDirection.current), end = 8.dp)) {
        // Day names plus all-day events and deadlines, which have no place on the hour grid.
        Row(Modifier.fillMaxWidth().padding(start = HOUR_LABEL, bottom = 6.dp)) {
            days.forEachIndexed { i, d ->
                val (dayEvents, dayTasks) = perDay[i]
                Column(
                    Modifier.weight(1f).padding(horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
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
                        ) { details.open(Detail.Task(t.id)) }
                    }
                    if (dayTasks.size > MAX_CHIPS) Text("+${dayTasks.size - MAX_CHIPS}", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Box(Modifier.weight(1f)) {
            Row(Modifier.fillMaxSize().verticalScroll(scroll).padding(top = 8.dp, bottom = padding.calculateBottomPadding())) {
                Column(Modifier.width(HOUR_LABEL)) {
                    (first until last).forEach { h ->
                        Text(
                            "${h.toString().padStart(2, '0')}:00",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.height(HOUR_HEIGHT).offset(y = (-6).dp),
                        )
                    }
                }
                days.forEachIndexed { i, d ->
                    DayColumn(
                        d,
                        perDay[i].first.filter { !it.source.allDay },
                        first,
                        last,
                        now,
                        shorts,
                        recordings,
                        onWatch,
                        open,
                        Modifier.weight(1f),
                        onOpen,
                    )
                }
            }
            ColumnScrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
    }
}

/** "Tue" over the day number; today's number sits on a filled cookie. */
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
            .size(36.dp)
            .clip(CircleShape)
            .background(if (isToday) c.primary else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            d.day.toString(),
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = if (isToday) c.onPrimary else c.onSurface,
        )
    }
}

@Suppress("LongParameterList")
@Composable
private fun DayColumn(
    day: LocalDate,
    events: List<EventView>,
    first: Int,
    last: Int,
    now: Long,
    shorts: Map<String, String>,
    recordings: Map<String, LectureView>,
    onWatch: (LectureView) -> Unit,
    open: String?,
    modifier: Modifier,
    onOpen: (String) -> Unit,
) {
    val origin = Fmt.startOf(day) + first * HOUR_MS
    val end = origin + (last - first) * HOUR_MS
    val c = MaterialTheme.colorScheme

    fun y(ms: Long): Dp = HOUR_HEIGHT * ((ms.coerceIn(origin, end) - origin).toFloat() / HOUR_MS)
    BoxWithConstraints(modifier.height(HOUR_HEIGHT * (last - first)).padding(horizontal = 2.dp)) {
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
            val kind = eventColors(e.source.kind, e.courseId)
            // Lectures are filled, tutorials outlined in the course's colour, so the kind reads without the label.
            val outlined = !live && e.source.kind == EventKind.TUTORIAL
            val color =
                if (live) {
                    c.onPrimary
                } else if (outlined) {
                    c.onSurface
                } else {
                    kind.content
                }
            val shape = RoundedCornerShape(BLOCK_CORNER)
            Column(
                Modifier
                    .offset(x = laneWidth * slot.lane, y = top)
                    .width(laneWidth - 2.dp)
                    .height(height - 2.dp)
                    .clip(shape)
                    .background(
                        when {
                            live -> c.primary
                            outlined -> c.surfaceContainerLow
                            else -> kind.container
                        },
                    ).then(
                        when {
                            e.id == open -> Modifier.border(2.dp, c.onSurface, shape)
                            outlined -> Modifier.border(2.dp, kind.accent, shape)
                            else -> Modifier
                        },
                    ).alpha(if (e.visible) 1f else HIDDEN_ALPHA)
                    .clickable { onOpen(e.id) }
                    .semantics { contentDescription = "${e.source.title}, ${Fmt.time(e.source.start)} to ${Fmt.time(e.source.end)}" }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                val room =
                    e.source
                        .rooms()
                        .firstOrNull()
                        ?.let { it.second ?: it.first }
                val facts = listOfNotNull(Fmt.time(e.source.start), e.source.kind.label, room)
                val title = if (wide || short == null) e.source.title else short
                val recording = recordings[e.id]?.takeIf { laneWidth >= BADGE_MIN_WIDTH && height >= BADGE_MIN_HEIGHT }
                if (recording == null) {
                    BlockText(title, color, MaterialTheme.typography.labelLargeEmphasized, 2)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        BlockText(title, color, MaterialTheme.typography.labelLargeEmphasized, 2, Modifier.weight(1f))
                        PlayBadge(recording, color) { onWatch(recording) }
                    }
                }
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
                    .offset(x = (-5).dp, y = y(now) - 6.dp)
                    .size(12.dp)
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
    modifier: Modifier = Modifier,
) = Text(text, style = style, color = color, maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = modifier)

/** A session block's own play control: opens the recording without the details sheet in between. */
@Composable
private fun PlayBadge(
    l: LectureView,
    color: Color,
    onClick: () -> Unit,
) {
    val label = watchLabel(l)
    Tip(label) {
        Box(
            Modifier
                .size(BADGE)
                .clip(CircleShape)
                .background(color.copy(alpha = BADGE_ALPHA))
                .clickable(onClickLabel = label, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (l.watched) Icons.Rounded.Replay else Icons.Rounded.PlayArrow, label, Modifier.size(BADGE_ICON), tint = color)
        }
    }
}

@Composable
private fun Chip(
    text: String,
    color: Color,
    content: Color,
    onClick: () -> Unit,
) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = content,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(color)
                .clickable(onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 3.dp),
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

private val HOUR_HEIGHT = 64.dp
private val HOUR_LABEL = 48.dp
private val MIN_BLOCK = 24.dp
private val WIDE_BLOCK = 140.dp
private val BLOCK_CORNER = 12.dp
private val BADGE = 24.dp
private val BADGE_ICON = 16.dp
private val BADGE_MIN_WIDTH = 64.dp
private val BADGE_MIN_HEIGHT = 40.dp
private const val BADGE_ALPHA = 0.16f
private const val HOUR_MS = 3_600_000L
private const val HOURS = 24
private const val DEFAULT_FIRST = 8
private const val DEFAULT_LAST = 20
private const val WEEK_DAYS = 7
private const val MAX_CHIPS = 2
private const val HIDDEN_ALPHA = 0.45f
private const val GRID_ALPHA = 0.5f
private const val PAST_HEADER_ALPHA = 0.6f
private val DAY_COLUMN = 280.dp
private val BOARD_GAP = 12.dp
