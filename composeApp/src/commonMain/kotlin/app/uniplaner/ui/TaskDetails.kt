package app.uniplaner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.data.label
import app.uniplaner.shared.model.Collections
import app.uniplaner.shared.model.Source
import app.uniplaner.shared.model.TaskView

/** One task: done, importance, course, time estimate, notes; title and due date for own tasks. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskDetailsSheet(
    model: AppModel,
    id: String,
    onDismiss: () -> Unit,
) {
    val tasks by model.tasks.collectAsState()
    val courses by model.courses.collectAsState()
    val task = tasks.firstOrNull { it.id == id }
    if (task == null) {
        LaunchedEffect(id) { onDismiss() }
        return
    }
    val course = courses.firstOrNull { it.id == task.courseId }
    val uri = LocalUriHandler.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                listOf(task.origin.label, course?.title ?: task.courseName ?: "No course").joinToString(" · "),
                style = MaterialTheme.typography.labelLarge,
            )
            if (task.origin == Source.USER) OwnBasics(model, task) else SourceBasics(task)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(task.done, { model.setDone(task, it) })
                Text("Done", Modifier.weight(1f))
                TextButton(onClick = { model.setPriority(task, if (task.priority > 0) 0 else 1) }) {
                    Text(if (task.priority > 0) "Important ✓" else "Mark important")
                }
                TaskMenu(model, task, courses)
            }
            Text("Time needed", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ESTIMATES.forEach { m ->
                    FilterChip(
                        selected = task.estimateMin == m,
                        onClick = { model.setEstimate(task, if (task.estimateMin == m) null else m) },
                        label = { Text(Fmt.duration(m)) },
                    )
                }
            }
            task.url?.let { url -> TextButton(onClick = { uri.openUri(url) }) { Text("Open in ${task.origin.label}") } }
            NotesField(model, task.id, Collections.TASK, task.notes, task.notesStamp, task.noteConflicts)
        }
    }
}

@Composable
private fun SourceBasics(task: TaskView) {
    Text(task.title, style = MaterialTheme.typography.headlineSmall)
    val facts =
        listOfNotNull(
            task.due?.let { "Due ${Fmt.dueText(it)}" },
            task.submitted?.let { if (it) "submitted" else "not submitted" },
            task.score?.let { s -> task.maxScore?.let { "$s / $it points" } ?: "$s points" },
        )
    if (facts.isNotEmpty()) Text(facts.joinToString(" · "), style = MaterialTheme.typography.bodyLarge)
}

/** Title and due date of an own task, saved as they change. */
@Composable
private fun OwnBasics(
    model: AppModel,
    task: TaskView,
) {
    var title by remember(task.id) { mutableStateOf(task.title) }
    var time by remember(task.id) { mutableStateOf(task.due?.let { Fmt.clock(Fmt.minuteOfDay(it)) } ?: "23:59") }
    LaunchedEffect(title) {
        kotlinx.coroutines.delay(SAVE_AFTER_MS)
        if (title.isNotBlank() && title != task.title) model.setTaskBasics(task, title, task.due)
    }
    OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    val due = task.due
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (due == null) {
            TextButton(onClick = { model.setTaskBasics(task, title, Fmt.at(Fmt.today(), Fmt.parseTime(time) ?: END_OF_DAY)) }) {
                Text("Add due date")
            }
        } else {
            DateButton(Fmt.local(due).date, { model.setTaskBasics(task, title, Fmt.at(it, Fmt.minuteOfDay(due))) })
            TimeField("Time", time, { t ->
                time = t
                Fmt.parseTime(t)?.let { model.setTaskBasics(task, title, Fmt.at(Fmt.local(due).date, it)) }
            }, Modifier.weight(1f))
            TextButton(onClick = { model.setTaskBasics(task, title, null) }) { Text("Clear") }
        }
    }
}

private val ESTIMATES = listOf(15, 30, 60, 120, 240)
private const val SAVE_AFTER_MS = 1_000L
private const val END_OF_DAY = 23 * 60 + 59
