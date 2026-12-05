@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.shared.model.CourseView
import app.tumplanner.shared.model.TaskView
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.AppList
import app.tumplanner.ui.components.AppPage
import app.tumplanner.ui.components.Board
import app.tumplanner.ui.components.Empty
import app.tumplanner.ui.components.LocalWindowClass
import app.tumplanner.ui.components.NewTaskSheet
import app.tumplanner.ui.components.PillField
import app.tumplanner.ui.components.Section
import app.tumplanner.ui.components.SegmentedToggle
import app.tumplanner.ui.components.TaskRow
import app.tumplanner.ui.components.Tip
import app.tumplanner.ui.components.group
import app.tumplanner.ui.isMandatory
import app.tumplanner.ui.shell.CommonActions
import app.tumplanner.ui.shell.LocalNavigator
import app.tumplanner.ui.shell.Shortcuts
import app.tumplanner.ui.shell.TaskTab
import app.tumplanner.ui.sortedForWork
import app.tumplanner.ui.syncLine
import app.tumplanner.ui.theme.Dimens
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus

/** Open tasks in the buckets people plan by: important, overdue, today, tomorrow, this week, later, no date. */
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

private fun byCourse(
    tasks: List<TaskView>,
    courses: List<CourseView>,
): List<Pair<String, List<TaskView>>> =
    tasks
        .groupBy { t -> t.courseId?.let { id -> courses.firstOrNull { it.id == id }?.title } }
        .entries
        .sortedWith(compareBy(nullsLast()) { it.key })
        .map { (it.key ?: "No course") to it.value }

/**
 * Own and imported tasks. A quick-add field on top (Enter adds; Ctrl or Cmd + N opens the full form), then the
 * open tasks by when they are due or by course; done ones in their own view. [create] opens the new-task form.
 */
@Composable
fun TasksScreen(
    model: AppModel,
    create: Boolean,
    onCreateHandled: () -> Unit,
) {
    val tasks by model.tasks.collectAsState()
    val courses by model.courses.collectAsState()
    val sync by model.sync.collectAsState()
    val nav = LocalNavigator.current
    val tab = nav.taskTab
    var byCourse by rememberSaveable { mutableStateOf(false) }
    var mandatoryOnly by rememberSaveable { mutableStateOf(false) }
    // Splitting, sorting and grouping run once per change of the data, not on every recomposition (scroll, typing).
    val now = remember(tasks) { Fmt.now() }
    val open = remember(tasks, courses, mandatoryOnly) { tasks.filter { !it.done && (!mandatoryOnly || it.isMandatory(courses)) } }
    val prefs by model.prefs.collectAsState()
    // Done tasks older than the user's limit leave the list; nothing is deleted.
    val keepDone = prefs.tasks.hideDoneAfterDays?.let { Fmt.now() - it * DAY_MS }
    val done =
        remember(tasks, courses, keepDone, mandatoryOnly) {
            tasks
                .filter {
                    it.done &&
                        (keepDone == null || (it.doneAt ?: Long.MAX_VALUE) >= keepDone) &&
                        (!mandatoryOnly || it.isMandatory(courses))
                }.sortedByDescending { it.due ?: 0 }
        }
    val total = remember(open) { open.sumOf { it.estimateMin ?: 0 } }
    val subtitle =
        syncLine(sync) ?: when {
            open.isEmpty() -> "All done"
            total > 0 -> "${open.size} open · about ${Fmt.duration(total)} of work"
            else -> "${open.size} open"
        }
    val quickAdd = remember { FocusRequester() }
    // Wide windows show the groups as a board, one column each.
    val board = LocalWindowClass.current.twoPane
    Shortcuts.Register { e ->
        if (e.key != Key.F) return@Register false
        runCatching { quickAdd.requestFocus() }
        true
    }
    AppPage(
        "Tasks",
        subtitle = subtitle,
        maxWidth = if (board) null else Dimens.readable,
        actions = {
            if (tab == TaskTab.TODO) {
                FilterChip(
                    selected = mandatoryOnly,
                    onClick = { mandatoryOnly = !mandatoryOnly },
                    label = { Text("Mandatory") },
                    leadingIcon = { Icon(Icons.Rounded.PriorityHigh, null) },
                )
            }
            val grouping = if (byCourse) "Group by due date" else "Group by course"
            Tip(grouping) {
                IconToggleButton(checked = byCourse, onCheckedChange = { byCourse = it }) {
                    Icon(if (byCourse) Icons.Rounded.School else Icons.Rounded.CalendarMonth, grouping)
                }
            }
            CommonActions(model)
        },
        toolbar = { side ->
            val toggle: @Composable (Modifier, Boolean) -> Unit = { m, fill ->
                SegmentedToggle(
                    TaskTab.entries,
                    tab,
                    { t ->
                        when (t) {
                            TaskTab.TODO -> if (open.isEmpty()) t.label else "${t.label} · ${open.size}"
                            TaskTab.DONE -> if (done.isEmpty()) t.label else "${t.label} · ${done.size}"
                        }
                    },
                    { nav.taskTab = it },
                    m,
                    fill = fill,
                )
            }
            if (board) {
                // Wide: the view switch and the quick-add field share one row above the board.
                Row(
                    Modifier.fillMaxWidth().padding(side).padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    toggle(Modifier.weight(1f).widthIn(max = TOGGLE_WIDTH), true)
                    if (tab == TaskTab.TODO) QuickAdd(quickAdd, Modifier.weight(QUICK_ADD_WEIGHT)) { model.addTask(it, null) }
                }
            } else {
                toggle(Modifier.fillMaxWidth().padding(side).padding(vertical = 8.dp), true)
            }
        },
    ) { padding ->
        val groups =
            remember(open, done, courses, tab, byCourse, board) {
                when (tab) {
                    TaskTab.TODO -> if (byCourse) byCourse(open.sortedForWork(), courses) else buckets(open, now)
                    TaskTab.DONE ->
                        if (byCourse || board) byCourse(done, courses) else listOf("Done" to done).filter { it.second.isNotEmpty() }
                }
            }
        val empty: @Composable () -> Unit = {
            when {
                tab == TaskTab.DONE -> Empty("Nothing done yet.", Icons.Rounded.Inbox)
                tasks.isEmpty() ->
                    Empty(
                        "Nothing to do yet. Connect Moodle and Artemis to get deadlines, or add your own.",
                        Icons.Rounded.DoneAll,
                    )
                mandatoryOnly -> Empty("No mandatory tasks open.", Icons.Rounded.PriorityHigh)
                else -> Empty("All done. Nice.", Icons.Rounded.DoneAll)
            }
        }
        if (board && groups.isNotEmpty()) {
            val c = MaterialTheme.colorScheme
            Board(
                groups,
                padding,
                { it.id },
                accent = { title ->
                    when (title) {
                        "Overdue" -> c.error
                        "Important" -> c.tertiary
                        "Today" -> c.primary
                        else -> null
                    }
                },
            ) { t, shapes -> TaskRow(model, t, shapes, now) }
        } else {
            AppList(padding) {
                if (!board &&
                    tab == TaskTab.TODO
                ) {
                    item(key = "add") { QuickAdd(quickAdd, Modifier.padding(top = 8.dp)) { model.addTask(it, null) } }
                }
                if (groups.isEmpty()) item(key = "empty") { empty() }
                groups.forEach { (title, list) ->
                    item(key = "h$title") { Section(title, Modifier.animateItem(), count = list.size) }
                    group(list, { it.id }) { t, shapes -> TaskRow(model, t, shapes, now) }
                }
            }
        }
    }
    if (create) NewTaskSheet(onAdd = { title, due -> model.addTask(title, due) }, onDismiss = onCreateHandled)
}

/** A pill-shaped field: type a task and press Enter. Ctrl or Cmd + F jumps here. */
@Composable
private fun QuickAdd(
    focus: FocusRequester,
    modifier: Modifier,
    onAdd: (String) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    val submit = {
        if (text.isNotBlank()) {
            onAdd(text.trim())
            text = ""
        }
    }
    PillField(
        text,
        { text = it },
        "Add a task",
        Icons.Rounded.Add,
        modifier.focusRequester(focus),
        trailing = {
            if (text.isNotBlank()) {
                Tip("Add (Enter)") { IconButton(onClick = submit) { Icon(Icons.AutoMirrored.Rounded.Send, "Add task") } }
            }
        },
        imeAction = ImeAction.Done,
        onAction = submit,
    )
}

private const val WEEK_DAYS = 7
private const val DAY_MS = 24 * 3_600_000L
private val TOGGLE_WIDTH = 320.dp
private const val QUICK_ADD_WEIGHT = 1.6f
