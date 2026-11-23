@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.data.label
import app.uniplaner.shared.model.Collections
import app.uniplaner.shared.model.Source
import app.uniplaner.shared.model.TaskView

/** One task: done, importance, course, time estimate, notes; title and due date for own tasks. */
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
    val uri = LocalUriHandler.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(task.origin.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            if (task.origin == Source.USER) OwnBasics(model, task) else SourceBasics(task)
            // Done and important as one connected pair of toggles.
            Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                ToggleButton(
                    checked = task.done,
                    onCheckedChange = { model.setDone(task, it) },
                    shapes = connectedShapes(0, 2),
                    modifier = Modifier.weight(1f),
                ) { Text(if (task.done) "Done ✓" else "Mark done") }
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
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Course", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                CoursePicker(model, task, courses)
            }
            Text("Time needed", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                ESTIMATES.forEachIndexed { i, m ->
                    ToggleButton(
                        checked = task.estimateMin == m,
                        onCheckedChange = { model.setEstimate(task, if (task.estimateMin == m) null else m) },
                        shapes = connectedShapes(i, ESTIMATES.size),
                        contentPadding = PaddingValues(horizontal = 4.dp),
                        modifier = Modifier.weight(1f).semantics { contentDescription = Fmt.duration(m) },
                    ) { Text(if (m < HOUR) "${m}m" else "${m / HOUR}h", maxLines = 1) }
                }
            }
            task.url?.let { url ->
                FilledTonalButton(onClick = { uri.openUri(url) }) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.padding(end = 8.dp))
                    Text("Open in ${task.origin.label}")
                }
            }
            NotesField(model, task.id, Collections.TASK, task.notes, task.notesStamp, task.noteConflicts)
            if (task.origin == Source.USER) {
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
private const val HOUR = 60
private const val SAVE_AFTER_MS = 1_000L
private const val END_OF_DAY = 23 * 60 + 59
