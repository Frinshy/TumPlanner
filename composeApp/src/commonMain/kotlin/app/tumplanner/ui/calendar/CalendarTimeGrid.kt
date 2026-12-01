@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.tumplanner.shared.model.EventKind
import app.tumplanner.shared.model.EventView
import app.tumplanner.shared.model.LectureView
import app.tumplanner.shared.model.TaskView
import app.tumplanner.shared.model.TimeGrid
import app.tumplanner.shared.model.rooms
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.ColumnScrollbar
import app.tumplanner.ui.components.Tip
import app.tumplanner.ui.label
import app.tumplanner.ui.shell.Detail
import app.tumplanner.ui.shell.LocalDetails
import app.tumplanner.ui.theme.eventColors
import app.tumplanner.ui.watchLabel
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** Hour grid with one column per day. Overlapping sessions share the column width. */
@Suppress("LongParameterList")
@Composable
internal fun TimeGridView(
    days: List<LocalDate>,
    today: LocalDate,
    events: List<EventView>,
    tasks: List<TaskView>,
    shorts: Map<String, String>,
    recordings: Map<String, LectureView>,
    onWatch: (LectureView) -> Unit,
    padding: PaddingValues,
    hours: Pair<Int, Int> = DEFAULT_FIRST to DEFAULT_LAST,
    onOpen: (String) -> Unit,
) {
    val details = LocalDetails.current
    val perDay = days.map { itemsOn(it, events, tasks) }
    val timed = perDay.flatMap { it.first }.filter { it.onTimeGrid() }
    val (first, last) = hourRange(timed, hours)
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
        // Day names plus all-day and multi-day events and deadlines, which have no place on the hour grid.
        Row(Modifier.fillMaxWidth().padding(start = HOUR_LABEL, bottom = 6.dp)) {
            days.forEachIndexed { i, d ->
                val (dayEvents, dayTasks) = perDay[i]
                Column(
                    Modifier.weight(1f).padding(horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (days.size > 1) DayHeader(d, d == today)
                    dayEvents.filterNot { it.onTimeGrid() }.forEach {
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
                            if (Fmt.hour12) Fmt.hour(h) else "${h.toString().padStart(2, '0')}:00",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.height(HOUR_HEIGHT).offset(y = (-6).dp),
                        )
                    }
                }
                days.forEachIndexed { i, d ->
                    DayColumn(
                        d,
                        perDay[i].first.filter { it.onTimeGrid() },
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

/**
 * Whether [this] goes on the hour grid. All-day events and ones lasting a day or more (a week-long practice exam) go
 * to the row above it instead: on the grid they would fill every day column from top to bottom in a lane of their own.
 * Shorter events across midnight stay on the grid.
 */
internal fun EventView.onTimeGrid(): Boolean = !source.allDay && source.end - source.start < DAY_MS

/** [hours] (8 to 20 unless the user picked others), widened to fit every session shown. */
private fun hourRange(
    events: List<EventView>,
    hours: Pair<Int, Int>,
): Pair<Int, Int> {
    var (first, last) = hours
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

private const val DAY_MS = 24 * HOUR_MS

private const val HOURS = 24

private const val DEFAULT_FIRST = 8

private const val DEFAULT_LAST = 20

private const val MAX_CHIPS = 2

private const val HIDDEN_ALPHA = 0.45f

private const val GRID_ALPHA = 0.5f
