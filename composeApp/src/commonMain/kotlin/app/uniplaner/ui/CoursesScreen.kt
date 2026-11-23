package app.uniplaner.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.shared.model.ArtemisProgress
import app.uniplaner.shared.model.CourseView
import app.uniplaner.shared.model.EventView
import app.uniplaner.shared.model.TaskView

/** F3 course hub, first cut: every course with its upcoming sessions and open tasks from all sources. */
@Composable
fun CoursesScreen(
    model: AppModel,
    modifier: Modifier = Modifier,
) {
    val courses by model.courses.collectAsState()
    val events by model.events.collectAsState()
    val tasks by model.tasks.collectAsState()
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val now = Fmt.now()
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    // Hiding a course only takes it out of the calendar; its own page still lists the sessions.
    val upcoming = events.filter { !it.hidden && !it.seriesHidden && it.source.end > now }.sortedBy { it.source.start }
    val openTasks = tasks.filter { !it.done }.sortedForWork()
    val course = courses.firstOrNull { it.id == selected }

    if (course == null) {
        LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
            if (courses.isEmpty()) item { Empty("No courses yet. Connect TUMonline with a token to get them.") }
            items(courses, key = { it.id }) { c ->
                CourseCard(c, upcoming.filter { it.courseId == c.id }, openTasks.filter { it.courseId == c.id }) { selected = c.id }
            }
            val unassigned = openTasks.count { it.courseId == null }
            if (unassigned > 0) item { Empty("$unassigned open task(s) without a course. Assign them in To-do with the ⋮ menu.") }
        }
    } else {
        CourseDetail(
            model,
            course,
            upcoming.filter {
                it.courseId == course.id
            },
            openTasks.filter { it.courseId == course.id },
            now,
            modifier,
            {
                open =
                    it
            },
        ) {
            selected = null
        }
    }
    open?.let { id -> EventDetailsSheet(model, id) { open = null } }
}

@Composable
private fun CourseCard(
    c: CourseView,
    upcoming: List<EventView>,
    open: List<TaskView>,
    onClick: () -> Unit,
) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(c.title, style = MaterialTheme.typography.titleMedium)
            val next =
                upcoming.firstOrNull()?.let { e ->
                    "next: ${Fmt.dueText(e.source.start)}${e.source.kind.label?.let { " · $it" }.orEmpty()}"
                }
            val tasks = if (open.isEmpty()) null else "${open.size} open task(s)"
            Text(
                listOfNotNull(c.code, next, tasks, if (c.hidden) "hidden in calendar" else null).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CourseDetail(
    model: AppModel,
    c: CourseView,
    upcoming: List<EventView>,
    open: List<TaskView>,
    now: Long,
    modifier: Modifier,
    onOpen: (String) -> Unit,
    onBack: () -> Unit,
) {
    val uri = LocalUriHandler.current
    val lectures by model.lectures.collectAsState()
    val units by model.units.collectAsState()
    val allTasks by model.tasks.collectAsState()
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "All courses") }
                Column(Modifier.weight(1f)) {
                    Text(c.title, style = MaterialTheme.typography.titleLarge)
                    c.code?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
                }
                c.url?.let { url -> TextButton(onClick = { uri.openUri(url) }) { Text("TUMonline") } }
            }
        }
        item {
            ListItem(
                supportingContent = { Text("Off hides its sessions from Calendar and Today. Tasks stay.") },
                trailingContent = { Switch(checked = !c.hidden, onCheckedChange = { model.setCourseHidden(c.id, !it) }) },
            ) { Text("Show in calendar") }
        }
        item { ShortNameItem(model, c) }
        ArtemisProgress.of(allTasks.filter { it.courseId == c.id }, now)?.let { p ->
            item { ListItem(supportingContent = { Text(p.summary()) }) { Text("Artemis points") } }
        }
        item { Section("Open tasks") }
        if (open.isEmpty()) item { Empty("Nothing open.") }
        items(open, key = { it.id }) { TaskRow(model, it) }
        item { Section("Upcoming") }
        if (upcoming.isEmpty()) item { Empty("No sessions coming up.") }
        items(upcoming.take(MAX_UPCOMING), key = { it.id }) { EventCard(it, now) { onOpen(it.id) } }
        val recordings = lectures.filter { it.courseId == c.id }
        if (recordings.isNotEmpty()) {
            val backlog = recordings.backlog()
            item { Section("Recordings") }
            item { Empty(if (backlog.isEmpty()) "All ${recordings.size} watched." else "Not watched yet: ${backlog.backlogText()}") }
            items(backlog, key = { it.id }) { LectureRow(model, it, listOf(c)) }
        }
        val material = units.filter { it.courseId == c.id }
        if (material.isNotEmpty()) {
            item { Section("Lecture material (Artemis)") }
            material.byLecture().forEach { (title, list) ->
                item(key = "lecture-${list.first().source.lectureId}") {
                    val done = list.count { it.completed }
                    Text(
                        "$title · $done of ${list.size} done",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(start = 16.dp, top = 8.dp),
                    )
                }
                items(list, key = { it.id }) { UnitRow(model, it) }
            }
        }
    }
}

/** The short name the week grid uses; blank goes back to the automatic one. */
@Composable
private fun ShortNameItem(
    model: AppModel,
    c: CourseView,
) {
    var editing by remember { mutableStateOf(false) }
    ListItem(
        supportingContent = { Text(if (c.shortManual) c.short else "${c.short} (automatic)") },
        trailingContent = { TextButton(onClick = { editing = true }) { Text("Edit") } },
    ) { Text("Short name") }
    if (!editing) return
    var text by remember { mutableStateOf(if (c.shortManual) c.short else "") }
    AlertDialog(
        onDismissRequest = { editing = false },
        title = { Text("Short name") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(MAX_SHORT) },
                singleLine = true,
                placeholder = { Text(c.short) },
                supportingText = { Text("Shown in narrow calendar columns. Leave empty for automatic.") },
            )
        },
        confirmButton = {
            TextButton(onClick = {
                model.setCourseShort(c.id, text)
                editing = false
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } },
    )
}

private const val MAX_UPCOMING = 12
private const val MAX_SHORT = 12
