package app.uniplaner.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.data.label
import app.uniplaner.shared.model.CourseView
import app.uniplaner.shared.model.Source
import app.uniplaner.shared.model.TaskView

private enum class TaskFilter(
    val label: String,
) {
    OPEN("Open"),
    SOON("Due soon"),
    OVERDUE("Overdue"),
    DONE("Done"),

    /** Recordings not watched yet. */
    CATCH_UP("Catch up"),
}

/** Open first by due date (undated last); important ones float to the top. */
fun List<TaskView>.sortedForWork(): List<TaskView> =
    sortedWith(compareByDescending<TaskView> { it.priority > 0 }.thenBy { it.due ?: Long.MAX_VALUE }.thenBy { it.title })

private fun TaskFilter.matches(
    t: TaskView,
    now: Long,
): Boolean =
    when (this) {
        TaskFilter.OPEN -> !t.done
        TaskFilter.SOON -> !t.done && t.due != null && t.due!! in now until now + SOON_MS
        TaskFilter.OVERDUE -> !t.done && (t.due ?: Long.MAX_VALUE) < now
        TaskFilter.DONE -> t.done
        TaskFilter.CATCH_UP -> false
    }

@Composable
fun TasksScreen(
    model: AppModel,
    modifier: Modifier = Modifier,
) {
    val tasks by model.tasks.collectAsState()
    val courses by model.courses.collectAsState()
    val lectures by model.lectures.collectAsState()
    val backlog = lectures.backlog()
    var filter by rememberSaveable { mutableStateOf(TaskFilter.OPEN) }
    var byCourse by rememberSaveable { mutableStateOf(false) }
    val now = Fmt.now()
    val matching = tasks.filter { filter.matches(it, now) }
    val shown = if (filter == TaskFilter.DONE) matching.sortedByDescending { it.due ?: 0 } else matching.sortedForWork()
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { AddTaskRow(onAdd = { model.addTask(it, null) }) }
        item {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TaskFilter.entries.forEach { f ->
                    if (f == TaskFilter.CATCH_UP && lectures.isEmpty()) return@forEach
                    val count = if (f == TaskFilter.CATCH_UP) backlog.size else tasks.count { f.matches(it, now) }
                    FilterChip(selected = f == filter, onClick = { filter = f }, label = { Text("${f.label} $count") })
                }
                FilterChip(selected = byCourse, onClick = { byCourse = !byCourse }, label = { Text("By course") })
            }
        }
        if (filter == TaskFilter.CATCH_UP) {
            item {
                Text(
                    if (backlog.isEmpty()) "All recordings watched." else backlog.backlogText(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            if (byCourse) {
                val titles = courses.associate { it.id to it.title }
                backlog
                    .groupBy { l -> l.courseId?.let(titles::get) ?: l.source.courseName }
                    .entries
                    .sortedWith(compareBy(nullsLast()) { it.key })
                    .forEach { (title, group) ->
                        item(key = "l$title") { Section(title ?: "No course") }
                        items(group, key = { it.id }) { LectureRow(model, it, courses) }
                    }
            } else {
                items(backlog, key = { it.id }) { LectureRow(model, it, courses) }
            }
            return@LazyColumn
        }
        if (filter != TaskFilter.DONE) {
            val total = shown.sumOf { it.estimateMin ?: 0 }
            val unknown = shown.count { it.estimateMin == null }
            if (total > 0) {
                item {
                    Text(
                        "About ${Fmt.duration(total)} of work" + if (unknown > 0) ", $unknown without estimate" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
        }
        if (shown.isEmpty()) {
            item { Empty(if (filter == TaskFilter.DONE) "Nothing done yet." else "Nothing to do. Connect Moodle to get deadlines.") }
        }
        if (byCourse) {
            val titles = courses.associate { it.id to it.title }
            shown
                .groupBy { t -> t.courseId?.let(titles::get) }
                .entries
                .sortedWith(compareBy(nullsLast()) { it.key })
                .forEach { (title, group) ->
                    item(key = "h$title") { Section(title ?: "No course") }
                    items(group, key = { it.id }) { TaskRow(model, it) }
                }
        } else {
            items(shown, key = { it.id }) { TaskRow(model, it) }
        }
    }
}

@Composable
private fun AddTaskRow(onAdd: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val submit = {
        if (text.isNotBlank()) onAdd(text)
        text = ""
    }
    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("New task") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = submit) { Icon(Icons.Filled.Add, "Add task") }
    }
}

@Composable
fun TaskRow(
    model: AppModel,
    task: TaskView,
) {
    val courses by model.courses.collectAsState()
    val overdue = !task.done && (task.due ?: Long.MAX_VALUE) < Fmt.now()
    val course = courses.firstOrNull { it.id == task.courseId }
    val details =
        listOfNotNull(
            task.due?.let { "due ${Fmt.dueText(it)}" },
            course?.title ?: task.courseName,
            task.origin.takeIf { it != Source.USER }?.label,
            task.score?.let { s -> task.maxScore?.let { "$s / $it" } ?: "$s" },
            task.estimateMin?.let { "~${Fmt.duration(it)}" },
            "notes".takeIf { !task.notes.isNullOrBlank() },
            "conflict".takeIf { task.noteConflicts.isNotEmpty() },
        ).joinToString(" · ")
    var open by remember { mutableStateOf(false) }
    if (open) TaskDetailsSheet(model, task.id) { open = false }
    ListItem(
        modifier = Modifier.clickable { open = true },
        leadingContent = { Checkbox(checked = task.done, onCheckedChange = { model.setDone(task, it) }) },
        supportingContent =
            details.takeIf { it.isNotEmpty() }?.let {
                { Text(it, color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
            },
        trailingContent = {
            Row {
                IconButton(onClick = { model.setPriority(task, if (task.priority > 0) 0 else 1) }) {
                    val important = task.priority > 0
                    Icon(
                        Icons.Filled.Star,
                        if (important) "Unmark important" else "Mark important",
                        tint = if (important) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    )
                }
                TaskMenu(model, task, courses)
            }
        },
    ) { Text(task.title, textDecoration = if (task.done) TextDecoration.LineThrough else null) }
}

/** Course assignment (manual override wins over matching) and delete for own tasks. */
@Composable
internal fun TaskMenu(
    model: AppModel,
    task: TaskView,
    courses: List<CourseView>,
) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, "More") }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        fun pick(id: String?) {
            model.setCourse(task, id)
            open = false
        }
        Text("Course", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
        courses.forEach { c ->
            DropdownMenuItem(
                text = { Text(c.title) },
                onClick = { pick(c.id) },
                trailingIcon = { if (task.courseId == c.id) Icon(Icons.Filled.Check, "Current") },
            )
        }
        DropdownMenuItem(text = { Text("No course") }, onClick = { pick("") })
        if (task.courseManual) DropdownMenuItem(text = { Text("Match automatically") }, onClick = { pick(null) })
        if (task.origin == Source.USER) {
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Delete") },
                leadingIcon = { Icon(Icons.Filled.Delete, null) },
                onClick = {
                    model.deleteTask(task)
                    open = false
                },
            )
        }
    }
}

@Composable
fun Empty(text: String) {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private const val SOON_MS = 7 * 24 * 3_600_000L
