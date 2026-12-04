@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.data.label
import app.tumplanner.shared.model.EventKind
import app.tumplanner.shared.model.EventView
import app.tumplanner.shared.model.LectureView
import app.tumplanner.shared.model.Source
import app.tumplanner.shared.model.TaskView
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.label
import app.tumplanner.ui.lectures.WatchButton
import app.tumplanner.ui.shell.Detail
import app.tumplanner.ui.shell.LocalDetails
import app.tumplanner.ui.theme.eventColors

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
    // Mandatory tasks stand out: a tinted row and a "!" beside the checkbox.
    val mandatory = course?.tasksMandatory == true
    val c = MaterialTheme.colorScheme
    val facts =
        listOfNotNull(
            task.due?.let { (if (overdue) "Overdue · " else "") + Fmt.dueText(it) },
            course?.short ?: task.courseName,
            "mandatory".takeIf { course?.tasksMandatory == true },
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
            colors =
                if (mandatory) {
                    // Tertiary container with its paired on-color: the default onSurface text is
                    // unreadable on the bright tertiaryContainer in dark mode.
                    ListItemDefaults.segmentedColors(
                        containerColor = c.tertiaryContainer,
                        contentColor = c.onTertiaryContainer,
                        leadingContentColor = c.onTertiaryContainer,
                        trailingContentColor = c.onTertiaryContainer,
                        supportingContentColor = c.onTertiaryContainer,
                        selectedContainerColor = c.tertiary,
                        selectedContentColor = c.onTertiary,
                        selectedLeadingContentColor = c.onTertiary,
                        selectedTrailingContentColor = c.onTertiary,
                        selectedSupportingContentColor = c.onTertiary,
                    )
                } else {
                    groupColors()
                },
            leadingContent = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Checkbox(checked = task.done, onCheckedChange = { model.setDone(task, it) })
                    if (mandatory) Icon(Icons.Rounded.PriorityHigh, "Mandatory", tint = c.onTertiaryContainer)
                }
            },
            supportingContent =
                facts.takeIf { it.isNotEmpty() }?.let {
                    {
                        Text(
                            it,
                            color =
                                when {
                                    overdue && !mandatory -> c.error
                                    mandatory -> c.onTertiaryContainer
                                    else -> c.onSurfaceVariant
                                },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
            trailingContent = {
                StarToggle(
                    task.priority > 0,
                    { model.setPriority(task, if (it) 1 else 0) },
                    onTint = if (mandatory) c.onTertiaryContainer else c.tertiary,
                    offTint = if (mandatory) c.onTertiaryContainer else c.onSurfaceVariant,
                )
            },
        ) {
            Text(
                task.title,
                textDecoration = if (task.done) TextDecoration.LineThrough else null,
                color = if (mandatory) c.onTertiaryContainer else if (task.done) c.onSurfaceVariant else c.onSurface,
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
    onTint: Color = MaterialTheme.colorScheme.tertiary,
    offTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val text = if (on) "Unmark important" else "Mark important"
    Tip(text) {
        IconToggleButton(checked = on, onCheckedChange = onChange) {
            Icon(
                if (on) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                text,
                tint = if (on) onTint else offTint,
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
                Column(Modifier.width(timeColumn), horizontalAlignment = Alignment.End) {
                    if (s.allDay) {
                        Text("All day", style = MaterialTheme.typography.labelLarge)
                    } else {
                        Text(Fmt.time(s.start), style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 1, softWrap = false)
                        Text(
                            Fmt.time(s.end),
                            style = MaterialTheme.typography.labelMedium,
                            color = c.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                        )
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
                Column(Modifier.width(timeColumn), horizontalAlignment = Alignment.End) {
                    Text(
                        t.due?.let(Fmt::time).orEmpty(),
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        maxLines = 1,
                        softWrap = false,
                    )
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

private const val SOON = 3 * 60 * 60_000L

private const val HIDDEN_ALPHA = 0.45f

internal const val PAST_ALPHA = 0.55f

private val TIME_COLUMN = 44.dp

/** "4:30 PM" needs more room than "16:30". */
private val TIME_COLUMN_12H = 64.dp
private val timeColumn get() = if (Fmt.hour12) TIME_COLUMN_12H else TIME_COLUMN

private val MARK = 4.dp

private val MARK_HEIGHT = 36.dp

private val MARK_ICON = 20.dp
