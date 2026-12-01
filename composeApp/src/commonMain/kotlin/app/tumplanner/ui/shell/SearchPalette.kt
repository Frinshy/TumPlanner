@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.tumplanner.data.AppModel
import app.tumplanner.shared.model.CourseView
import app.tumplanner.shared.model.EventView
import app.tumplanner.shared.model.LectureView
import app.tumplanner.shared.model.TaskView
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.CourseMark
import app.tumplanner.ui.components.Empty
import app.tumplanner.ui.components.LocalWindowClass
import app.tumplanner.ui.label
import app.tumplanner.ui.lectures.searchText
import app.tumplanner.ui.numbers
import app.tumplanner.ui.tasks.QuickTask
import app.tumplanner.ui.tasks.parseQuickTask

/** One hit of the search palette: where it leads and how it shows. */
private sealed interface Hit {
    val key: String

    data class Course(
        val c: CourseView,
    ) : Hit {
        override val key get() = "c" + c.id
    }

    data class Task(
        val t: TaskView,
    ) : Hit {
        override val key get() = "t" + t.id
    }

    data class Event(
        val e: EventView,
    ) : Hit {
        override val key get() = "e" + e.id
    }

    data class Recording(
        val l: LectureView,
    ) : Hit {
        override val key get() = "l" + l.id
    }

    /** A setting: opens the page it is on. */
    data class Setting(
        val s: SettingEntry,
    ) : Hit {
        override val key get() = "s" + s.title
    }

    /** What was typed, as a new task. */
    data class Add(
        val q: QuickTask,
    ) : Hit {
        override val key get() = "add"
    }
}

/**
 * Search across courses, tasks, sessions and recordings (Ctrl or Cmd + K, or the search button in every header).
 * Every word must match; Enter opens the first hit. A course opens its page, a task or session its details in Tasks
 * or Calendar, a recording the player.
 */
@Composable
fun SearchPalette(
    model: AppModel,
    onDismiss: () -> Unit,
) {
    val courses by model.courses.collectAsState()
    val tasks by model.tasks.collectAsState()
    val events by model.events.collectAsState()
    val lectures by model.lectures.collectAsState()
    val nav = LocalNavigator.current
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val now = Fmt.now()
    val numbers = remember(lectures) { lectures.numbers() }
    val tokens =
        query
            .trim()
            .lowercase()
            .split(' ')
            .filter { it.isNotEmpty() }
    // "+ …" is a new task first; any other text can still become one from the end of the list.
    val adding = query.trimStart().startsWith("+")
    val quick = remember(query, courses) { parseQuickTask(query, courses, Fmt.now(), model.prefs.value.tasks.quickDueMin)?.let(Hit::Add) }
    val found =
        remember(tokens, courses, tasks, events, lectures, adding) {
            if (tokens.isEmpty() || adding) emptyList() else search(tokens, courses, tasks, events, lectures, numbers, now)
        }
    val settings = if (adding || tokens.isEmpty()) emptyList() else searchSettings(tokens).map(Hit::Setting)
    val hits = if (adding) listOfNotNull(quick) else found + settings + listOfNotNull(quick)
    val open: (Hit) -> Unit = { h ->
        onDismiss()
        when (h) {
            is Hit.Course -> {
                nav.select(nav.tab)
                nav.open(Navigator.course(h.c.id))
            }
            is Hit.Task -> {
                nav.taskTab = if (h.t.done) TaskTab.DONE else TaskTab.TODO
                nav.show(Dest.TASKS, Detail.Task(h.t.id))
            }
            is Hit.Event -> nav.show(Dest.CALENDAR, Detail.Event(h.e.id))
            is Hit.Recording -> model.openPlayer(h.l)
            is Hit.Add -> model.addTask(h.q.title, h.q.due, h.q.courseId, h.q.important)
            is Hit.Setting -> {
                nav.select(nav.tab)
                // Customize sits on Settings, so back goes there.
                if (h.s.page == Navigator.CUSTOMIZE) nav.open(Navigator.SETTINGS)
                nav.open(h.s.page)
            }
        }
    }
    val compact = LocalWindowClass.current.compact
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Surface(
                shape = if (compact) MaterialTheme.shapes.extraSmall else MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier =
                    if (compact) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier
                            .padding(top = 72.dp)
                            .widthIn(max = PALETTE_WIDTH)
                            .fillMaxWidth()
                            .heightIn(max = PALETTE_HEIGHT)
                    },
            ) {
                Column(if (compact) Modifier.statusBarsPadding() else Modifier) {
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = { Text("Search, or + to add a task") },
                        leadingIcon = {
                            if (compact) {
                                IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Close search") }
                            } else {
                                Icon(Icons.Rounded.Search, null)
                            }
                        },
                        trailingIcon = {
                            if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear search") }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { hits.firstOrNull()?.let(open) }),
                        colors =
                            TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                        modifier = Modifier.fillMaxWidth().padding(4.dp).focusRequester(focus),
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    when {
                        tokens.isEmpty() ->
                            Text(
                                "Try a course (“ds”), a task, a room or a date (“18.11.”). Enter opens the first result. " +
                                    "Start with + to add a task: “+ DS sheet 4 fri 14”.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(20.dp),
                            )
                        hits.isEmpty() && adding ->
                            Text(
                                "Type the task after the +: “+ DS sheet 4 fri 14 !” adds it to DS, due Friday 14:00, important.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(20.dp),
                            )
                        hits.isEmpty() -> Empty("Nothing matches “${query.trim()}”.", Icons.Rounded.SearchOff)
                        else ->
                            LazyColumn(Modifier.fillMaxWidth()) {
                                items(hits, key = { it.key }) { h -> HitRow(h, courses, numbers, now) { open(h) } }
                            }
                    }
                }
            }
        }
    }
}

@Composable
private fun HitRow(
    h: Hit,
    courses: List<CourseView>,
    numbers: Map<String, Int>,
    now: Long,
    onClick: () -> Unit,
) {
    fun course(id: String?) = courses.firstOrNull { it.id == id }
    val (kind, title, detail) =
        when (h) {
            is Hit.Course -> Triple("Course", h.c.title, listOfNotNull(h.c.short, h.c.code).joinToString(" · "))
            is Hit.Task ->
                Triple(
                    if (h.t.done) "Task, done" else "Task",
                    h.t.title,
                    listOfNotNull(h.t.due?.let { Fmt.dueText(it) }, course(h.t.courseId)?.short).joinToString(" · "),
                )
            is Hit.Event ->
                Triple(
                    h.e.source.kind.label ?: "Event",
                    h.e.source.title,
                    listOfNotNull(Fmt.dueText(h.e.source.start), h.e.source.location).joinToString(" · "),
                )
            is Hit.Recording ->
                Triple(
                    "Recording",
                    h.l.source.title,
                    listOfNotNull(
                        course(h.l.courseId)?.short,
                        numbers[h.l.id]?.let { "#$it" },
                        h.l.source.start
                            ?.let { Fmt.day(Fmt.local(it).date) },
                    ).joinToString(" · "),
                )
            is Hit.Setting -> Triple("Setting", h.s.title, h.s.where)
            is Hit.Add ->
                Triple(
                    "Add task",
                    h.q.title,
                    listOfNotNull(
                        h.q.due?.let { "due ${Fmt.dueText(it)}" },
                        course(h.q.courseId)?.short,
                        "important".takeIf { h.q.important },
                    ).joinToString(" · "),
                )
        }
    ListItem(
        modifier = Modifier.padding(horizontal = 8.dp),
        onClick = onClick,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            when (h) {
                is Hit.Course -> CourseMark(h.c.id, h.c.short, size = 40.dp)
                is Hit.Task -> HitIcon(if (h.t.done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked)
                is Hit.Event -> HitIcon(Icons.Rounded.Event)
                is Hit.Recording -> HitIcon(Icons.Rounded.OndemandVideo)
                is Hit.Add -> HitIcon(Icons.Rounded.Add)
                is Hit.Setting -> HitIcon(Icons.Rounded.Tune)
            }
        },
        overlineContent = { Text(kind) },
        supportingContent = detail.takeIf { it.isNotEmpty() }?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
    ) { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
private fun HitIcon(icon: ImageVector) = Icon(icon, null, Modifier.padding(8.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)

/**
 * Courses first, then open tasks by due date, then sessions (one per series: the next one, else the last), then
 * recordings, newest first; done tasks last. Capped per kind so one kind cannot bury the rest.
 */
@Suppress("LongParameterList")
private fun search(
    tokens: List<String>,
    courses: List<CourseView>,
    tasks: List<TaskView>,
    events: List<EventView>,
    lectures: List<LectureView>,
    numbers: Map<String, Int>,
    now: Long,
): List<Hit> {
    fun matches(text: String) = text.lowercase().let { t -> tokens.all { it in t } }

    fun courseText(id: String?) = courses.firstOrNull { it.id == id }?.let { "${it.title} ${it.short} ${it.code.orEmpty()}" }.orEmpty()

    val courseHits = courses.filter { matches("${it.title} ${it.short} ${it.code.orEmpty()} ${it.sourceTitle}") }.map(Hit::Course)
    val taskHits =
        tasks
            .filter { matches("${it.title} ${it.courseName.orEmpty()} ${courseText(it.courseId)} ${it.notes.orEmpty()}") }
            .sortedWith(compareBy<TaskView> { it.done }.thenBy { it.due ?: Long.MAX_VALUE })
    val eventHits =
        events
            .filter { e ->
                val d = Fmt.local(e.source.start).date
                matches(
                    "${e.source.title} ${e.source.location.orEmpty()} ${e.source.kind.label.orEmpty()} " +
                        "${courseText(e.courseId)} ${Fmt.day(d)} ${Fmt.month(d)}",
                )
            }.groupBy { it.series }
            .values
            .mapNotNull { series ->
                series.filter { it.source.end > now }.minByOrNull { it.source.start } ?: series.maxByOrNull { it.source.start }
            }.sortedBy { if (it.source.end > now) it.source.start - now else Long.MAX_VALUE / 2 + (now - it.source.start) }
            .map(Hit::Event)
    val recordingHits =
        lectures
            .filter { matches(searchText(it, courses, numbers)) }
            .sortedByDescending { it.source.start ?: 0 }
            .map(Hit::Recording)
    return courseHits.take(MAX_PER_KIND) +
        taskHits.filter { !it.done }.take(MAX_PER_KIND).map(Hit::Task) +
        eventHits.take(MAX_PER_KIND) +
        recordingHits.take(MAX_PER_KIND) +
        taskHits.filter { it.done }.take(MAX_DONE).map(Hit::Task)
}

private const val MAX_PER_KIND = 8
private const val MAX_DONE = 4
private val PALETTE_WIDTH = 640.dp
private val PALETTE_HEIGHT = 560.dp
