@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.data.label
import app.uniplaner.shared.model.CourseView
import app.uniplaner.shared.model.Source
import app.uniplaner.shared.model.TaskView
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

private enum class TaskTab(
    val label: String,
) {
    TODO("To do"),

    /** Recordings not watched yet. */
    WATCH("Recordings"),
    DONE("Done"),
}

/** Open first by due date (undated last); important ones float to the top. */
fun List<TaskView>.sortedForWork(): List<TaskView> =
    sortedWith(compareByDescending<TaskView> { it.priority > 0 }.thenBy { it.due ?: Long.MAX_VALUE }.thenBy { it.title })

/** Open tasks in the buckets people plan by: overdue, today, tomorrow, this week, later, no date. */
private fun buckets(
    tasks: List<TaskView>,
    now: Long,
): List<Pair<String, List<TaskView>>> {
    val today = Fmt.local(now).date
    val tomorrow = Fmt.startOf(today.plus(1, DateTimeUnit.DAY))
    val dayAfter = Fmt.startOf(today.plus(2, DateTimeUnit.DAY))
    val weekEnd = Fmt.startOf(today.plus(WEEK_DAYS, DateTimeUnit.DAY))
    val (important, rest) = tasks.partition { it.priority > 0 }
    val groups =
        rest.groupBy { t ->
            val due = t.due
            when {
                due == null -> "No due date"
                due < now -> "Overdue"
                due < tomorrow -> "Today"
                due < dayAfter -> "Tomorrow"
                due < weekEnd -> "Next 7 days"
                else -> "Later"
            }
        }
    val order = listOf("Overdue", "Today", "Tomorrow", "Next 7 days", "Later", "No due date")
    return listOfNotNull(important.takeIf { it.isNotEmpty() }?.let { "Important" to it.sortedForWork() }) +
        order.mapNotNull { k -> groups[k]?.let { k to it.sortedForWork() } }
}

/** F4: own and imported tasks, the recording backlog, and what is done. [create] opens the new-task sheet. */
@Composable
fun TasksScreen(
    model: AppModel,
    create: Boolean,
    onCreateHandled: () -> Unit,
) {
    val tasks by model.tasks.collectAsState()
    val courses by model.courses.collectAsState()
    val lectures by model.lectures.collectAsState()
    val sync by model.sync.collectAsState()
    val backlog = lectures.backlog()
    var tab by rememberSaveable { mutableStateOf(TaskTab.TODO) }
    var byCourse by rememberSaveable { mutableStateOf(false) }
    val now = Fmt.now()
    val open = tasks.filter { !it.done }
    val total = open.sumOf { it.estimateMin ?: 0 }
    val subtitle =
        syncLine(sync) ?: when {
            open.isEmpty() -> "All done"
            total > 0 -> "${open.size} open · about ${Fmt.duration(total)} of work"
            else -> "${open.size} open"
        }
    AppPage("Tasks", subtitle = subtitle, actions = { CommonActions(model) }) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item(key = "tabs") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                        TaskTab.entries.forEachIndexed { i, t ->
                            val count =
                                when (t) {
                                    TaskTab.TODO -> open.size
                                    TaskTab.WATCH -> backlog.size
                                    TaskTab.DONE -> null
                                }
                            ToggleButton(
                                checked = tab == t,
                                onCheckedChange = { tab = t },
                                shapes = connectedShapes(i, TaskTab.entries.size),
                                modifier = Modifier.weight(1f),
                            ) { Text(if (count != null && count > 0) "${t.label} $count" else t.label, maxLines = 1) }
                        }
                    }
                    IconToggleButton(checked = byCourse, onCheckedChange = { byCourse = it }) {
                        Icon(Icons.Rounded.School, if (byCourse) "Group by due date" else "Group by course")
                    }
                }
            }
            when (tab) {
                TaskTab.TODO -> {
                    val groups =
                        if (byCourse) {
                            byCourse(open.sortedForWork(), courses) {
                                it.courseId?.let { id ->
                                    courses
                                        .firstOrNull { c ->
                                            c.id ==
                                                id
                                        }?.title
                                }
                            }
                        } else {
                            buckets(open, now)
                        }
                    if (groups.isEmpty()) {
                        item(key = "empty") {
                            Empty(
                                if (tasks.isEmpty()) {
                                    "Nothing to do yet. Connect Moodle and Artemis to get deadlines, or add your own."
                                } else {
                                    "All done. Nice."
                                },
                                Icons.Rounded.DoneAll,
                            )
                        }
                    }
                    groups.forEach { (title, list) ->
                        item(key = "h$title") { Section("$title · ${list.size}", Modifier.animateItem()) }
                        group(list, { it.id }) { t, shapes -> TaskRow(model, t, shapes) }
                    }
                }
                TaskTab.WATCH -> {
                    if (backlog.isEmpty()) {
                        item(key = "empty") {
                            Empty(
                                if (lectures.isEmpty()) "Connect TUM Live to see recordings here." else "All recordings watched.",
                                Icons.Rounded.OndemandVideo,
                            )
                        }
                    } else {
                        item(key = "sum") {
                            Text(
                                backlog.backlogText(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                            )
                        }
                    }
                    val titles = courses.associate { it.id to it.title }
                    val groups =
                        if (byCourse) {
                            backlog
                                .groupBy { l -> l.courseId?.let(titles::get) ?: l.source.courseName }
                                .entries
                                .sortedWith(compareBy(nullsLast()) { it.key })
                                .map { (it.key ?: "No course") to it.value }
                        } else {
                            listOf("" to backlog)
                        }
                    groups.forEach { (title, list) ->
                        if (title.isNotEmpty()) item(key = "lh$title") { Section(title) }
                        group(list, { it.id }) { l, shapes -> LectureRow(model, l, courses, shapes) }
                    }
                }
                TaskTab.DONE -> {
                    val done = tasks.filter { it.done }.sortedByDescending { it.due ?: 0 }
                    if (done.isEmpty()) item(key = "empty") { Empty("Nothing done yet.", Icons.Rounded.Inbox) }
                    if (byCourse) {
                        byCourse(done, courses) {
                            it.courseId?.let { id ->
                                courses.firstOrNull { c -> c.id == id }?.title
                            }
                        }.forEach { (title, list) ->
                            item(key = "dh$title") { Section(title) }
                            group(list, { it.id }) { t, shapes -> TaskRow(model, t, shapes) }
                        }
                    } else {
                        group(done, { it.id }) { t, shapes -> TaskRow(model, t, shapes) }
                    }
                }
            }
        }
    }
    if (create) NewTaskSheet(onAdd = { title, due -> model.addTask(title, due) }, onDismiss = onCreateHandled)
}

private fun byCourse(
    tasks: List<TaskView>,
    courses: List<CourseView>,
    title: (TaskView) -> String?,
): List<Pair<String, List<TaskView>>> =
    tasks
        .groupBy(title)
        .entries
        .sortedWith(compareBy(nullsLast()) { it.key })
        .map { (it.key ?: "No course") to it.value }

/** Shapes for the [i]th of [n] buttons in a connected button group. */
@Composable
internal fun connectedShapes(
    i: Int,
    n: Int,
) = when (i) {
    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
    n - 1 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
}

/** A new own task: title, and optionally when it is due. */
@Composable
private fun NewTaskSheet(
    onAdd: (String, Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by rememberSaveable { mutableStateOf("") }
    var day by rememberSaveable { mutableStateOf<Long?>(null) }
    var time by rememberSaveable { mutableStateOf("23:59") }
    val today = Fmt.today()
    val date = day?.let { LocalDate.fromEpochDays(it) }
    val minutes = Fmt.parseTime(time)
    val ok = title.isNotBlank() && (date == null || minutes != null)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val submit = {
        if (ok) {
            onAdd(title, date?.let { Fmt.at(it, minutes ?: END_OF_DAY) })
            onDismiss()
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("New task", style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("What needs doing?") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            Text("Due", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = date == null, onClick = { day = null }, label = { Text("No date") })
                FilterChip(selected = date == today, onClick = { day = today.toEpochDays() }, label = { Text("Today") })
                val tomorrow = today.plus(1, DateTimeUnit.DAY)
                FilterChip(selected = date == tomorrow, onClick = { day = tomorrow.toEpochDays() }, label = { Text("Tomorrow") })
                DateButton(date ?: today, { day = it.toEpochDays() })
            }
            if (date != null) TimeField("Time", time, { time = it }, Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                OutlinedButton(onClick = onDismiss) { Text("Cancel") }
                Button(onClick = submit, enabled = ok) { Text("Add task") }
            }
        }
    }
}

/** One task: done box, title, due date and course, importance star. Tap opens the details sheet. */
@Composable
fun TaskRow(
    model: AppModel,
    task: TaskView,
    shapes: ListItemShapes,
) {
    val courses by model.courses.collectAsState()
    var nowTick by remember { mutableLongStateOf(Fmt.now()) }
    LaunchedEffect(task.due) { nowTick = Fmt.now() }
    val overdue = !task.done && (task.due ?: Long.MAX_VALUE) < nowTick
    val course = courses.firstOrNull { it.id == task.courseId }
    val details =
        listOfNotNull(
            task.due?.let { (if (overdue) "overdue · " else "") + Fmt.dueText(it) },
            course?.short ?: task.courseName,
            task.origin.takeIf { it != Source.USER }?.label,
            task.score?.let { s -> task.maxScore?.let { "$s / $it" } ?: "$s" },
            task.estimateMin?.let { "~${Fmt.duration(it)}" },
            "notes".takeIf { !task.notes.isNullOrBlank() },
            "conflict".takeIf { task.noteConflicts.isNotEmpty() },
        ).joinToString(" · ")
    var open by remember { mutableStateOf(false) }
    if (open) TaskDetailsSheet(model, task.id) { open = false }
    SegmentedListItem(
        onClick = { open = true },
        shapes = shapes,
        colors = groupColors(),
        leadingContent = { Checkbox(checked = task.done, onCheckedChange = { model.setDone(task, it) }) },
        supportingContent =
            details.takeIf { it.isNotEmpty() }?.let {
                {
                    Text(
                        it,
                        color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
        trailingContent = {
            val important = task.priority > 0
            IconToggleButton(checked = important, onCheckedChange = { model.setPriority(task, if (it) 1 else 0) }) {
                Icon(
                    if (important) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                    if (important) "Unmark important" else "Mark important",
                    tint = if (important) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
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

/** The task's course as a button; the menu assigns another (a manual pick wins over matching). */
@Composable
internal fun CoursePicker(
    model: AppModel,
    task: TaskView,
    courses: List<CourseView>,
) {
    var open by remember { mutableStateOf(false) }
    val current = courses.firstOrNull { it.id == task.courseId }
    OutlinedButton(onClick = { open = true }) {
        Icon(Icons.Rounded.School, null, Modifier.padding(end = 8.dp))
        Text(current?.short ?: "No course", maxLines = 1)
    }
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

private const val WEEK_DAYS = 7
private const val END_OF_DAY = 23 * 60 + 59
