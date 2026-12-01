@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.calendar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tumplanner.shared.model.EventView
import app.tumplanner.shared.model.LectureView
import app.tumplanner.shared.model.TaskView
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.AppList
import app.tumplanner.ui.components.DeadlineRow
import app.tumplanner.ui.components.EventRow
import app.tumplanner.ui.components.LocalRowContainer
import app.tumplanner.ui.components.LocalWindowClass
import app.tumplanner.ui.components.Section
import app.tumplanner.ui.components.group
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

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
internal fun Agenda(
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
            val (dayEvents, dayTasks) = itemsOn(day, events, tasks)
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

private const val PAST_HEADER_ALPHA = 0.6f

private val DAY_COLUMN = 280.dp

private val BOARD_GAP = 12.dp
