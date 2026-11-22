package app.uniplaner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.data.label
import app.uniplaner.shared.model.Source
import app.uniplaner.shared.model.TaskView

private enum class TaskFilter(
    val label: String,
) {
    OPEN("Open"),
    OVERDUE("Overdue"),
    DONE("Done"),
}

/** Open first by due date (undated last); important ones float to the top. */
fun List<TaskView>.sortedForWork(): List<TaskView> =
    sortedWith(compareByDescending<TaskView> { it.priority > 0 }.thenBy { it.due ?: Long.MAX_VALUE }.thenBy { it.title })

@Composable
fun TasksScreen(
    model: AppModel,
    modifier: Modifier = Modifier,
) {
    val tasks by model.tasks.collectAsState()
    var filter by rememberSaveable { mutableStateOf(TaskFilter.OPEN) }
    val now = Fmt.now()
    val shown =
        when (filter) {
            TaskFilter.OPEN -> tasks.filter { !it.done }.sortedForWork()
            TaskFilter.OVERDUE -> tasks.filter { !it.done && (it.due ?: Long.MAX_VALUE) < now }.sortedForWork()
            TaskFilter.DONE -> tasks.filter { it.done }.sortedByDescending { it.due ?: 0 }
        }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { AddTaskRow(onAdd = { model.addTask(it, null) }) }
        item {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TaskFilter.entries.forEach { f ->
                    val count =
                        when (f) {
                            TaskFilter.OPEN -> tasks.count { !it.done }
                            TaskFilter.OVERDUE -> tasks.count { !it.done && (it.due ?: Long.MAX_VALUE) < now }
                            TaskFilter.DONE -> tasks.count { it.done }
                        }
                    FilterChip(selected = f == filter, onClick = { filter = f }, label = { Text("${f.label} $count") })
                }
            }
        }
        if (shown.isEmpty()) {
            item { Empty(if (filter == TaskFilter.DONE) "Nothing done yet." else "Nothing to do. Connect Moodle to get deadlines.") }
        }
        items(shown, key = { it.id }) { TaskRow(model, it) }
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
    val overdue = !task.done && (task.due ?: Long.MAX_VALUE) < Fmt.now()
    val details =
        listOfNotNull(
            task.due?.let { "due ${Fmt.dueText(it)}" },
            task.courseName,
            task.origin.takeIf { it != Source.USER }?.label,
            task.score?.let { s -> task.maxScore?.let { "$s / $it" } ?: "$s" },
        ).joinToString(" · ")
    ListItem(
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
                if (task.origin == Source.USER) IconButton(onClick = { model.deleteTask(task) }) { Icon(Icons.Filled.Delete, "Delete") }
            }
        },
    ) { Text(task.title, textDecoration = if (task.done) TextDecoration.LineThrough else null) }
}

@Composable
fun Empty(text: String) {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
