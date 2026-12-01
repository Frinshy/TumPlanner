@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.data.label
import app.tumplanner.shared.model.CheckItem
import app.tumplanner.shared.model.Collections
import app.tumplanner.shared.model.CourseView
import app.tumplanner.shared.model.Reminders
import app.tumplanner.shared.model.Source
import app.tumplanner.shared.model.TaskView
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.AdaptiveSheet
import app.tumplanner.ui.components.CourseMark
import app.tumplanner.ui.components.DateButton
import app.tumplanner.ui.components.END_OF_DAY
import app.tumplanner.ui.components.Group
import app.tumplanner.ui.components.InfoLine
import app.tumplanner.ui.components.NotesField
import app.tumplanner.ui.components.ReminderChips
import app.tumplanner.ui.components.SegmentedToggle
import app.tumplanner.ui.components.Tag
import app.tumplanner.ui.components.TimeButton
import app.tumplanner.ui.components.Tip
import app.tumplanner.ui.components.connectedShapes
import app.tumplanner.ui.components.groupColors

/** One task: done and important, course, time estimate, notes; title and due date for own tasks. */
@Composable
fun TaskDetailsSheet(
    model: AppModel,
    id: String,
    onDismiss: () -> Unit,
) {
    val tasks by model.tasks.collectAsState()
    val courses by model.courses.collectAsState()
    val prefs by model.prefs.collectAsState()
    val estimates = prefs.tasks.estimates
    val task = tasks.firstOrNull { it.id == id }
    if (task == null) {
        LaunchedEffect(id) { onDismiss() }
        return
    }
    val uri = LocalUriHandler.current
    val own = task.origin == Source.USER
    AdaptiveSheet(
        // Own tasks edit their title in the form below; the header then names what this is.
        title = if (own) "Your task" else task.title,
        onDismiss = onDismiss,
        overline = { Tag(task.origin.label) },
    ) {
        if (own) OwnBasics(model, task) else SourceBasics(task)
        // Done and important as one connected pair of toggles.
        Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
            ToggleButton(
                checked = task.done,
                onCheckedChange = { model.setDone(task, it) },
                shapes = connectedShapes(0, 2),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Rounded.Check, null, Modifier.padding(end = 8.dp))
                Text(if (task.done) "Done" else "Mark done")
            }
            ToggleButton(
                checked = task.priority > 0,
                onCheckedChange = { model.setPriority(task, if (it) 1 else 0) },
                shapes = connectedShapes(1, 2),
                modifier = Modifier.weight(1f),
            ) {
                Icon(if (task.priority > 0) Icons.Rounded.Star else Icons.Outlined.StarOutline, null, Modifier.padding(end = 8.dp))
                Text("Important")
            }
        }
        CoursePicker(model, task, courses)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Time needed", style = MaterialTheme.typography.titleSmallEmphasized, modifier = Modifier.padding(start = 4.dp))
            val pick = { m: Int -> model.setEstimate(task, if (task.estimateMin == m) null else m) }
            if (estimates.size <= CONNECTED_ESTIMATES) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                    estimates.forEachIndexed { i, m ->
                        ToggleButton(
                            checked = task.estimateMin == m,
                            onCheckedChange = { pick(m) },
                            shapes = connectedShapes(i, estimates.size),
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            modifier = Modifier.weight(1f).semantics { contentDescription = Fmt.duration(m) },
                        ) { Text(estimateLabel(m), maxLines = 1) }
                    }
                }
            } else {
                // More than fit one row on a phone: chips that wrap.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    estimates.forEach { m ->
                        FilterChip(
                            selected = task.estimateMin == m,
                            onClick = { pick(m) },
                            label = { Text(estimateLabel(m)) },
                            modifier = Modifier.semantics { contentDescription = Fmt.duration(m) },
                        )
                    }
                }
            }
        }
        Checklist(model, task)
        if (task.due != null && !task.done) TaskReminders(model, task)
        if (own) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Repeat", style = MaterialTheme.typography.titleSmallEmphasized, modifier = Modifier.padding(start = 4.dp))
                SegmentedToggle(
                    TASK_REPEATS,
                    task.repeatDays ?: 0,
                    { d -> TASK_REPEAT_LABELS[d] ?: "$d days" },
                    { d -> model.setRepeatDays(task, d.takeIf { it > 0 }) },
                    Modifier.fillMaxWidth(),
                )
                task.repeatDays?.let { days ->
                    Text(
                        "Ticking it off adds the next one, due ${REPEAT_GAP[days] ?: "$days days"} later.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
        }
        task.url?.let { url ->
            FilledTonalButton(onClick = { uri.openUri(url) }) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.padding(end = 8.dp))
                Text("Open in ${task.origin.label}")
            }
        }
        NotesField(model, task.id, Collections.TASK, task.notes, task.notesStamp, task.noteConflicts)
        if (own) {
            OutlinedButton(onClick = {
                model.deleteTask(task)
                onDismiss()
            }) {
                Icon(Icons.Rounded.Delete, null, Modifier.padding(end = 8.dp))
                Text("Delete task")
            }
        }
    }
}

@Composable
private fun SourceBasics(task: TaskView) {
    val facts =
        listOfNotNull(
            task.due?.let { "Due ${Fmt.dueText(it)}" },
        )
    if (facts.isNotEmpty()) InfoLine(Icons.Rounded.AccessTime, facts.joinToString(" · "))
}

/** Title and due date of an own task, saved as they change. */
@Composable
private fun OwnBasics(
    model: AppModel,
    task: TaskView,
) {
    var title by remember(task.id) { mutableStateOf(task.title) }
    val latest by rememberUpdatedState(task)
    val save by rememberUpdatedState {
        if (title.isNotBlank() && title.trim() != latest.title) model.setTaskBasics(latest, title, latest.due)
    }
    LaunchedEffect(title) {
        kotlinx.coroutines.delay(SAVE_AFTER_MS)
        save()
    }
    // Closing the sheet before the delay runs out must not drop the edit.
    DisposableEffect(task.id) { onDispose { save() } }
    OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    val due = task.due
    if (due == null) {
        OutlinedButton(onClick = { model.setTaskBasics(task, title, Fmt.at(Fmt.today(), END_OF_DAY)) }) {
            Icon(Icons.Rounded.AccessTime, null, Modifier.padding(end = 8.dp))
            Text("Add due date")
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DateButton(Fmt.local(due).date, { model.setTaskBasics(task, title, Fmt.at(it, Fmt.minuteOfDay(due))) }, Modifier.weight(1f))
            TimeButton(
                "Due at",
                Fmt.minuteOfDay(due),
                { model.setTaskBasics(task, title, Fmt.at(Fmt.local(due).date, it)) },
                Modifier.weight(1f),
            )
            Tip("Remove due date") {
                IconButton(onClick = { model.setTaskBasics(task, title, null) }) { Icon(Icons.Rounded.Close, "Remove due date") }
            }
        }
    }
}

/** The task's course as a row; the menu assigns another (a manual pick wins over matching). */
@Composable
private fun CoursePicker(
    model: AppModel,
    task: TaskView,
    courses: List<CourseView>,
) {
    var open by remember { mutableStateOf(false) }
    val current = courses.firstOrNull { it.id == task.courseId }
    Box {
        SegmentedListItem(
            onClick = { open = true },
            shapes = ListItemDefaults.segmentedShapes(0, 1),
            colors = groupColors(),
            verticalAlignment = Alignment.CenterVertically,
            leadingContent = {
                if (current != null) CourseMark(current.id, current.short, size = 40.dp) else Icon(Icons.Rounded.School, null)
            },
            supportingContent = { Text(if (task.courseManual) "Picked by you" else "Course") },
            trailingContent = { Icon(Icons.Rounded.ArrowDropDown, "Change course") },
        ) { Text(current?.title ?: "No course", maxLines = 2) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            fun pick(id: String?) {
                model.setCourse(task, id)
                open = false
            }
            courses.forEach { c ->
                DropdownMenuItem(
                    text = { Text(c.title) },
                    onClick = { pick(c.id) },
                    trailingIcon = { if (task.courseId == c.id) Icon(Icons.Rounded.Check, "Current") },
                )
            }
            DropdownMenuItem(text = { Text("No course") }, onClick = { pick("") })
            if (task.courseManual) {
                DropdownMenuItem(
                    text = { Text("Match automatically") },
                    leadingIcon = { Icon(Icons.Rounded.Done, null) },
                    onClick = { pick(null) },
                )
            }
        }
    }
}

/** Steps of the task as a checklist: tick, add, remove. Saved on the task, so it syncs. */
@Composable
private fun Checklist(
    model: AppModel,
    task: TaskView,
) {
    val items = task.checklist
    var adding by remember(task.id) { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val done = items.count { it.done }
        Text(
            if (items.isEmpty()) "Checklist" else "Checklist · $done of ${items.size}",
            style = MaterialTheme.typography.titleSmallEmphasized,
            modifier = Modifier.padding(start = 4.dp),
        )
        Group(items.withIndex().toList()) { (i, item), shapes ->
            SegmentedListItem(
                onClick = { model.setChecklist(task, items.toMutableList().also { it[i] = item.copy(done = !item.done) }) },
                shapes = shapes,
                colors = groupColors(),
                verticalAlignment = Alignment.CenterVertically,
                leadingContent = { Checkbox(checked = item.done, onCheckedChange = null) },
                trailingContent = {
                    IconButton(onClick = { model.setChecklist(task, items.filterIndexed { j, _ -> j != i }) }) {
                        Icon(Icons.Rounded.Close, "Remove step")
                    }
                },
            ) {
                Text(
                    item.text,
                    textDecoration = if (item.done) TextDecoration.LineThrough else null,
                    color = if (item.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        val add = {
            if (adding.isNotBlank()) {
                model.setChecklist(task, items + CheckItem(adding.trim()))
                adding = ""
            }
        }
        OutlinedTextField(
            adding,
            { adding = it },
            placeholder = { Text("Add a step") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { add() }),
            trailingIcon = { if (adding.isNotBlank()) IconButton(onClick = add) { Icon(Icons.Rounded.Add, "Add step") } },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private val TASK_REPEATS = listOf(0, 1, 7, 14)
private val TASK_REPEAT_LABELS = mapOf(0 to "Never", 1 to "Daily", 7 to "Weekly", 14 to "2 weeks")
private val REPEAT_GAP = mapOf(1 to "a day", 7 to "a week", 14 to "2 weeks")

/** When this task reminds: as the notification settings say, its own times, or not at all. */
@Composable
private fun TaskReminders(
    model: AppModel,
    task: TaskView,
) {
    val notify by model.notify.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Reminders", style = MaterialTheme.typography.titleSmallEmphasized, modifier = Modifier.padding(start = 4.dp))
        val own = task.remindMin
        val mode =
            when {
                own == null -> REMIND_DEFAULT
                own.isEmpty() -> REMIND_NONE
                else -> REMIND_OWN
            }
        SegmentedToggle(
            listOf(REMIND_DEFAULT, REMIND_OWN, REMIND_NONE),
            mode,
            { it },
            {
                when (it) {
                    REMIND_DEFAULT -> model.setTaskReminders(task, null)
                    REMIND_NONE -> model.setTaskReminders(task, emptyList())
                    // Starts from the usual times, to change from there.
                    else -> if (mode != REMIND_OWN) model.setTaskReminders(task, notify.offsets)
                }
            },
            Modifier.fillMaxWidth(),
        )
        when (mode) {
            REMIND_OWN -> ReminderChips(own.orEmpty(), { model.setTaskReminders(task, it) }, keepOne = true)
            else ->
                Text(
                    when {
                        mode == REMIND_NONE -> "No reminders for this task."
                        !notify.deadlines -> "Deadline reminders are off in Settings."
                        else -> notify.offsets.sortedDescending().joinToString(", ") { Reminders.span(it) } + " before, as in Settings."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp),
                )
        }
    }
}

/** Up to this many estimates sit side by side as one button group; more wrap as chips. */
private const val CONNECTED_ESTIMATES = 6

private const val REMIND_DEFAULT = "Usual"
private const val REMIND_OWN = "Own times"
private const val REMIND_NONE = "None"

/** "15m", "2h", "1h30". */
internal fun estimateLabel(m: Int): String =
    when {
        m < HOUR -> "${m}m"
        m % HOUR == 0 -> "${m / HOUR}h"
        else -> "${m / HOUR}h${(m % HOUR).toString().padStart(2, '0')}"
    }

private const val HOUR = 60
private const val SAVE_AFTER_MS = 1_000L
