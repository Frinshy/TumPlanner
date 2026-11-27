@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.data.label
import app.uniplaner.shared.model.CourseView
import app.uniplaner.shared.model.EventKind
import app.uniplaner.shared.model.EventView
import app.uniplaner.shared.model.LectureView
import app.uniplaner.shared.model.Source
import app.uniplaner.shared.model.TaskView
import app.uniplaner.ui.theme.eventColors

/*
 * The rows every list is made of. Each is a segmented list item, so tasks, sessions, recordings and material look
 * alike wherever they show up. A tap opens the details (beside the list on wide windows); the row of the open
 * details is shown selected.
 */

/** One task: done box, title, due date and course, importance star. */
@Composable
fun TaskRow(
    model: AppModel,
    task: TaskView,
    shapes: ListItemShapes,
    now: Long = Fmt.now(),
) {
    val courses by model.courses.collectAsState()
    val details = LocalDetails.current
    val detail = Detail.Task(task.id)
    val overdue = !task.done && (task.due ?: Long.MAX_VALUE) < now
    val course = remember(courses, task.courseId) { courses.firstOrNull { it.id == task.courseId } }
    val facts =
        listOfNotNull(
            task.due?.let { (if (overdue) "Overdue · " else "") + Fmt.dueText(it) },
            course?.short ?: task.courseName,
            task.origin.takeIf { it != Source.USER }?.label,
            task.estimateMin?.let { "~${Fmt.duration(it)}" },
            task.checklist.takeIf { it.isNotEmpty() }?.let { c -> "${c.count { it.done }}/${c.size}" },
            "repeats".takeIf { task.repeatDays != null },
            "notes".takeIf { !task.notes.isNullOrBlank() },
            "conflict".takeIf { task.noteConflicts.isNotEmpty() },
        ).joinToString(" · ")
    TaskSwipe(
        task,
        shapes,
        enabled = LocalWindowClass.current.compact,
        onDone = { model.setDone(task, !task.done) },
        onImportant = { model.setPriority(task, if (task.priority > 0) 0 else 1) },
    ) {
        SegmentedListItem(
            selected = details.isOpen(detail) && LocalWindowClass.current.twoPane,
            onClick = { details.toggle(detail) },
            onLongClick = { model.setPriority(task, if (task.priority > 0) 0 else 1) },
            onLongClickLabel = if (task.priority > 0) "Unmark important" else "Mark important",
            shapes = shapes,
            colors = groupColors(),
            leadingContent = { Checkbox(checked = task.done, onCheckedChange = { model.setDone(task, it) }) },
            supportingContent =
                facts.takeIf { it.isNotEmpty() }?.let {
                    {
                        Text(
                            it,
                            color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
            trailingContent = { StarToggle(task.priority > 0) { model.setPriority(task, if (it) 1 else 0) } },
        ) {
            Text(
                task.title,
                textDecoration = if (task.done) TextDecoration.LineThrough else null,
                color = if (task.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Phones: swipe a task right to tick it off (or back on), left to mark it important. The row springs back; the
 * snackbar's "Undo" covers a slip. Off on wide windows, where a mouse has the checkbox and star close at hand.
 */
@Composable
private fun TaskSwipe(
    task: TaskView,
    shapes: ListItemShapes,
    enabled: Boolean,
    onDone: () -> Unit,
    onImportant: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        content()
        return
    }
    val state = rememberSwipeToDismissBoxState()
    val done by rememberUpdatedState(onDone)
    val important by rememberUpdatedState(onImportant)
    // Not SwipeToDismissBox's onDismiss: it restarts whenever the lambda changes, and the toggle itself recomposes
    // the row while it still sits dismissed, so the action fired again and again (the star flickering on and off).
    // Here it fires once per swipe, after the row has sprung back, so it doesn't jump sections while off screen.
    LaunchedEffect(state) {
        snapshotFlow { state.settledValue }.collect { direction ->
            if (direction == SwipeToDismissBoxValue.Settled) return@collect
            try {
                state.reset()
            } finally {
                if (direction == SwipeToDismissBoxValue.StartToEnd) done() else important()
            }
        }
    }
    val c = MaterialTheme.colorScheme
    SwipeToDismissBox(
        state = state,
        backgroundContent = {
            val toDone = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            val container = if (toDone) c.primaryContainer else c.tertiaryContainer
            val content = if (toDone) c.onPrimaryContainer else c.onTertiaryContainer
            val icon = if (toDone) Icons.Rounded.CheckCircle else Icons.Rounded.Star
            val label =
                when {
                    toDone -> if (task.done) "Not done" else "Done"
                    else -> if (task.priority > 0) "Not important" else "Important"
                }
            Row(
                Modifier
                    .fillMaxSize()
                    .clip(shapes.shape)
                    .background(container)
                    .padding(horizontal = 24.dp),
                horizontalArrangement = if (toDone) Arrangement.Start else Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, tint = content)
                Text(label, color = content, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 12.dp))
            }
        },
    ) { content() }
}

@Composable
private fun StarToggle(
    on: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val text = if (on) "Unmark important" else "Mark important"
    Tip(text) {
        IconToggleButton(checked = on, onCheckedChange = onChange) {
            Icon(
                if (on) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                text,
                tint = if (on) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * One session: start and end on the leading edge over a mark in the colour of its kind, then kind, title and
 * room. Past sessions fade, the running one is highlighted. [showDay] adds the date (lists across days).
 */
@Composable
fun EventRow(
    e: EventView,
    now: Long,
    shapes: ListItemShapes,
    showDay: Boolean = false,
    recording: LectureView? = null,
    onWatch: (LectureView) -> Unit = {},
) {
    val details = LocalDetails.current
    val detail = Detail.Event(e.id)
    val s = e.source
    val live = now in s.start until s.end
    val past = s.end <= now
    val kind = eventColors(s.kind, e.courseId)
    val c = MaterialTheme.colorScheme
    val status =
        when {
            live -> "Now"
            s.start > now && s.start - now < SOON -> Fmt.relative(s.start)
            else -> null
        }
    SegmentedListItem(
        selected = live || (details.isOpen(detail) && LocalWindowClass.current.twoPane),
        onClick = { details.toggle(detail) },
        shapes = shapes,
        colors = groupColors(),
        modifier =
            Modifier.alpha(
                when {
                    !e.visible -> HIDDEN_ALPHA
                    // A recording still to watch keeps a past session at full strength.
                    past && recording?.watched != false -> PAST_ALPHA
                    else -> 1f
                },
            ),
        leadingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.width(TIME_COLUMN), horizontalAlignment = Alignment.End) {
                    if (s.allDay) {
                        Text("All day", style = MaterialTheme.typography.labelLarge)
                    } else {
                        Text(Fmt.time(s.start), style = MaterialTheme.typography.titleSmallEmphasized)
                        Text(Fmt.time(s.end), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                    }
                }
                Box(
                    Modifier
                        .width(MARK)
                        .height(MARK_HEIGHT)
                        .background(if (s.kind == EventKind.OTHER) c.outline else kind.accent, CircleShape),
                )
            }
        },
        overlineContent =
            listOfNotNull(
                s.start.takeIf { showDay }?.let { Fmt.day(Fmt.local(it).date) },
                s.kind.label,
                status,
            ).takeIf { it.isNotEmpty() }?.let { parts ->
                { Text(parts.joinToString(" · "), color = if (live) c.primary else c.onSurfaceVariant) }
            },
        supportingContent = s.location?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        trailingContent = recording?.let { l -> { WatchButton(l) { onWatch(l) } } },
    ) { Text(s.title, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

/** Plays a session's recording straight from a list; a ring shows how far it was watched. */
@Composable
fun WatchButton(
    l: LectureView,
    onClick: () -> Unit,
) {
    val label = watchLabel(l)
    Tip(label) {
        Box(contentAlignment = Alignment.Center) {
            val started = !l.watched && l.progress > 0
            if (started) {
                CircularProgressIndicator(
                    progress = { l.progress.toFloat() },
                    modifier = Modifier.size(WATCH_RING),
                    strokeWidth = 3.dp,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
            }
            FilledTonalIconButton(onClick = onClick, modifier = Modifier.size(WATCH_BUTTON)) {
                Icon(if (l.watched) Icons.Rounded.Replay else Icons.Rounded.PlayArrow, label)
            }
        }
    }
}

/** A task due on a day, for day lists (agenda): the same row frame as a session, with the due time. */
@Composable
fun DeadlineRow(
    t: TaskView,
    shapes: ListItemShapes,
) {
    val details = LocalDetails.current
    val detail = Detail.Task(t.id)
    val c = MaterialTheme.colorScheme
    SegmentedListItem(
        selected = details.isOpen(detail) && LocalWindowClass.current.twoPane,
        onClick = { details.toggle(detail) },
        shapes = shapes,
        colors = groupColors(),
        modifier = Modifier.alpha(if (t.done) PAST_ALPHA else 1f),
        leadingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.width(TIME_COLUMN), horizontalAlignment = Alignment.End) {
                    Text(t.due?.let(Fmt::time).orEmpty(), style = MaterialTheme.typography.titleSmallEmphasized)
                    Text("due", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                }
                Icon(Icons.AutoMirrored.Rounded.Assignment, null, Modifier.size(MARK_ICON), tint = c.secondary)
            }
        },
        overlineContent = { Text(listOfNotNull("Deadline", t.origin.label).joinToString(" · "), color = c.onSurfaceVariant) },
        trailingContent = if (t.done) ({ Icon(Icons.Rounded.CheckCircle, "Done", tint = c.primary) }) else null,
    ) {
        Text(
            t.title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textDecoration = if (t.done) TextDecoration.LineThrough else null,
        )
    }
}

/**
 * One recording: the course badge (or its number within the course when the list is one course already), title,
 * date, length, a bar for how far it is watched, and the watched mark (sent back to TUM Live). Tap to play.
 */
@Composable
fun LectureRow(
    model: AppModel,
    l: LectureView,
    courses: List<CourseView>,
    shapes: ListItemShapes,
    number: Int? = null,
    showCourse: Boolean = true,
    selected: Boolean = false,
) {
    val course = courses.firstOrNull { it.id == l.courseId }
    val started = !l.watched && l.progress > 0
    val downloads by model.offline.downloads.collectAsState()
    val details =
        listOfNotNull(
            course?.short?.takeIf { showCourse } ?: l.source.courseName.takeIf { showCourse && course == null },
            l.source.start?.let { "${Fmt.day(Fmt.local(it).date)} ${Fmt.time(it)}" },
            l.source.durationSec?.let { Fmt.duration(it / SEC_PER_MIN) },
            l.remainingMin.takeIf { started }?.let { "${Fmt.duration(it)} left" },
            downloads[l.id]?.label(),
        ).joinToString(" · ")
    val playable = l.stream != null
    SegmentedListItem(
        selected = selected,
        onClick = { if (playable) model.openPlayer(l) },
        shapes = shapes,
        colors = groupColors(),
        leadingContent = {
            val label = if (showCourse) course?.short ?: l.source.courseName?.take(3) ?: "?" else number?.let { "#$it" } ?: "–"
            Box(Modifier.alpha(if (l.watched) PAST_ALPHA else 1f)) {
                CourseMark(course?.id ?: l.source.courseName.orEmpty(), label)
            }
        },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(details, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (started) {
                    LinearProgressIndicator(
                        progress = { l.progress.toFloat() },
                        modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                        drawStopIndicator = {},
                    )
                }
                if (!playable) {
                    Text("Not playable in the app", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        trailingContent = {
            val text = if (l.watched) "Mark as not watched" else "Mark as watched"
            Tip(text) {
                IconToggleButton(checked = l.watched, onCheckedChange = { model.setWatched(l, it) }) {
                    Icon(
                        if (l.watched) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        text,
                        tint = if (l.watched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    ) {
        Text(
            l.source.title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = if (l.watched) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * One recording as a card: the course's colour and shape with a play mark, course and number, the watched mark,
 * a bar for how far it is watched, then title and date. Tap to play. The wide-window form of [LectureRow].
 */
@Composable
fun LectureCard(
    model: AppModel,
    l: LectureView,
    course: CourseView?,
    number: Int?,
    modifier: Modifier = Modifier,
    showCourse: Boolean = true,
) {
    val playable = l.stream != null
    val started = !l.watched && l.progress > 0
    Surface(
        onClick = { if (playable) model.openPlayer(l) },
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier,
    ) {
        Column {
            val b = courseBadge(course?.id ?: l.source.courseName.orEmpty())
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(CARD_ART)
                    .background(b.container)
                    .alpha(if (l.watched) PAST_ALPHA else 1f),
            ) {
                ShapeIcon(Icons.Rounded.PlayArrow, b.shape, b.content, b.container, Modifier.align(Alignment.Center), size = 52.dp)
                Text(
                    listOfNotNull(
                        course?.short?.takeIf { showCourse } ?: l.source.courseName?.takeIf { showCourse },
                        number?.let { "#$it" },
                    ).joinToString(" "),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = b.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.TopStart).padding(14.dp),
                )
                val text = if (l.watched) "Mark as not watched" else "Mark as watched"
                Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                    Tip(text) {
                        IconToggleButton(checked = l.watched, onCheckedChange = { model.setWatched(l, it) }) {
                            Icon(if (l.watched) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, text, tint = b.content)
                        }
                    }
                }
            }
            if (started) {
                LinearProgressIndicator(
                    progress = { l.progress.toFloat() },
                    modifier = Modifier.fillMaxWidth(),
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    l.source.title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = if (l.watched) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    listOfNotNull(
                        l.source.start?.let { "${Fmt.day(Fmt.local(it).date)} ${Fmt.time(it)}" },
                        if (started) {
                            "${Fmt.duration(
                                l.remainingMin,
                            )} left"
                        } else {
                            l.source.durationSec?.let { Fmt.duration(it / SEC_PER_MIN) }
                        },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                if (!playable) {
                    Text("Not playable in the app", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

/**
 * Recordings to pick up again as an expressive multi-browse carousel: the first one large, the next ones peeking
 * in smaller, so the row shows there is more without being a plain endless strip.
 */
@Composable
fun LectureCarousel(
    model: AppModel,
    lectures: List<LectureView>,
    courses: List<CourseView>,
    numbers: Map<String, Int>,
    modifier: Modifier = Modifier,
) {
    val state = rememberCarouselState { lectures.size }
    HorizontalMultiBrowseCarousel(
        state = state,
        preferredItemWidth = CAROUSEL_ITEM,
        itemSpacing = 8.dp,
        modifier = modifier.fillMaxWidth().height(CAROUSEL_HEIGHT),
    ) { i ->
        val l = lectures[i]
        LectureCard(
            model,
            l,
            courses.firstOrNull { it.id == l.courseId },
            numbers[l.id],
            Modifier.fillMaxSize().maskClip(MaterialTheme.shapes.largeIncreased),
        )
    }
}

private const val SOON = 3 * 60 * 60_000L
private const val SEC_PER_MIN = 60
private const val HIDDEN_ALPHA = 0.45f
private const val PAST_ALPHA = 0.55f
private val TIME_COLUMN = 44.dp
private val MARK = 4.dp
private val MARK_HEIGHT = 36.dp
private val MARK_ICON = 20.dp
private val CARD_ART = 112.dp
private val CAROUSEL_ITEM = 260.dp
private val CAROUSEL_HEIGHT = 206.dp

private val WATCH_BUTTON = 40.dp
private val WATCH_RING = 46.dp
