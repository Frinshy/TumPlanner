@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.shared.model.ArtemisProgress
import app.uniplaner.shared.model.CourseView
import app.uniplaner.shared.model.DegreeProgress
import app.uniplaner.shared.model.EventView
import app.uniplaner.shared.model.LectureView
import app.uniplaner.shared.model.TaskView

/** F3 course hub: degree progress on top, then every course with what is next, open and unwatched. */
@Composable
fun CoursesScreen(model: AppModel) {
    val courses by model.courses.collectAsState()
    val events by model.events.collectAsState()
    val tasks by model.tasks.collectAsState()
    val lectures by model.lectures.collectAsState()
    val grades by model.grades.collectAsState()
    val sync by model.sync.collectAsState()
    val nav = LocalNavigator.current
    val now = Fmt.now()
    // Hiding a course only takes it out of the calendar; its own page still lists the sessions.
    val upcoming = events.filter { !it.hidden && !it.seriesHidden && it.source.end > now }.sortedBy { it.source.start }
    val openTasks = tasks.filter { !it.done }
    AppPage("Courses", subtitle = syncLine(sync), maxContentWidth = GRID_WIDTH, actions = { CommonActions(model) }) { padding ->
        LazyVerticalGrid(
            GridCells.Adaptive(CARD_MIN),
            Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding(),
                ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "degree", span = { GridItemSpan(maxLineSpan) }) {
                DegreeHero(DegreeProgress.of(grades)) { nav.open(Navigator.PROGRESS) }
            }
            if (courses.isEmpty()) {
                item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                    Empty("No courses yet. Connect TUMonline to get them.", Icons.Rounded.School)
                }
            }
            items(courses, key = { it.id }) { c ->
                CourseCard(
                    c,
                    upcoming.firstOrNull { it.courseId == c.id },
                    openTasks.filter { it.courseId == c.id },
                    lectures.filter { it.courseId == c.id }.backlog(),
                    ArtemisProgress.of(tasks.filter { it.courseId == c.id }, now),
                    Modifier.animateItem(),
                ) { nav.open(Navigator.course(c.id)) }
            }
            val unassigned = openTasks.count { it.courseId == null }
            if (unassigned > 0) {
                item(key = "unassigned", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        "$unassigned open task(s) have no course. Open a task to pick one.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
        }
    }
}

/** ECTS towards the degree on a wavy ring; opens the progress page. */
@Composable
private fun DegreeHero(
    d: DegreeProgress,
    onClick: () -> Unit,
) {
    val share = (d.passedEcts / d.target).toFloat().coerceIn(0f, 1f)
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Box(contentAlignment = Alignment.Center) {
                CircularWavyProgressIndicator(
                    progress = { share },
                    modifier = Modifier.size(84.dp),
                    color = MaterialTheme.colorScheme.tertiary,
                    trackColor = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = TRACK_ALPHA),
                )
                Text("${(share * PERCENT).toInt()} %", style = MaterialTheme.typography.titleMedium)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Degree progress", style = MaterialTheme.typography.labelLarge)
                Text("${d.passedEcts.fmt()} of ${d.target.fmt()} ECTS", style = MaterialTheme.typography.headlineSmall)
                val parts =
                    listOfNotNull(
                        d.average?.let { "Ø ${it.fmt(2)}" },
                        d.plannedEcts.takeIf { it > 0 }?.let { "${it.fmt()} ECTS running" },
                    )
                Text(parts.joinToString(" · ").ifEmpty { "Add your modules to track grades" }, style = MaterialTheme.typography.bodyMedium)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Open progress")
        }
    }
}

@Composable
private fun CourseCard(
    c: CourseView,
    next: EventView?,
    open: List<TaskView>,
    backlog: List<LectureView>,
    points: ArtemisProgress?,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val (shape, bg, fg) = courseBadge(c.id)
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ShapeLabel(c.short, shape, bg, fg)
                Column(Modifier.weight(1f)) {
                    Text(c.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val sub = listOfNotNull(c.code, "hidden in calendar".takeIf { c.hidden }).joinToString(" · ")
                    if (sub.isNotEmpty()) {
                        Text(sub, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            next?.let { e ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(
                        listOfNotNull(Fmt.dueText(e.source.start), e.source.kind.label).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            val pills =
                listOfNotNull(
                    open.size.takeIf { it > 0 }?.let { "$it open task${if (it == 1) "" else "s"}" },
                    backlog.size.takeIf { it > 0 }?.let { "$it to watch" },
                )
            if (pills.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pills.forEach { Pill(it) }
                }
            }
            points?.takeIf { it.reachable > 0 }?.let { p ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Artemis ${p.earned.fmt()} / ${p.reachable.fmt()} points",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LinearWavyProgressIndicator(
                        progress = { (p.earned / p.reachable).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
internal fun Pill(text: String) {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/** One course: open tasks, upcoming sessions, recordings, Artemis material and the course's own settings. */
@Composable
fun CourseScreen(
    model: AppModel,
    id: String,
    onBack: () -> Unit,
) {
    val courses by model.courses.collectAsState()
    val events by model.events.collectAsState()
    val allTasks by model.tasks.collectAsState()
    val lectures by model.lectures.collectAsState()
    val units by model.units.collectAsState()
    val c = courses.firstOrNull { it.id == id }
    if (c == null) {
        LaunchedEffect(id) { onBack() }
        return
    }
    val uri = LocalUriHandler.current
    val now = Fmt.now()
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val upcoming = events.filter { it.courseId == id && !it.hidden && !it.seriesHidden && it.source.end > now }.sortedBy { it.source.start }
    val tasks = allTasks.filter { it.courseId == id }
    val openTasks = tasks.filter { !it.done }.sortedForWork()
    val recordings = lectures.filter { it.courseId == id }
    val backlog = recordings.backlog()
    val points = ArtemisProgress.of(tasks, now)
    AppPage(
        c.title,
        subtitle = c.code,
        onBack = onBack,
        actions = {
            c.url?.let { url ->
                IconButton(onClick = { uri.openUri(url) }) { Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Open in TUMonline") }
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item(key = "stats") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Stat("Open tasks", openTasks.size.toString(), Modifier.weight(1f))
                    Stat("To watch", backlog.size.toString(), Modifier.weight(1f))
                    Stat("Artemis", points?.percent?.let { "${it.fmt()} %" } ?: "–", Modifier.weight(1f))
                }
            }
            points?.let { p ->
                item(key = "points") {
                    Text(
                        p.summary(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                }
            }
            item(key = "tasksH") { Section("Open tasks") }
            if (openTasks.isEmpty()) item(key = "tasksE") { Empty("Nothing open.") }
            group(openTasks, { it.id }) { t, shapes -> TaskRow(model, t, shapes) }
            item(key = "upH") { Section("Upcoming") }
            if (upcoming.isEmpty()) item(key = "upE") { Empty("No sessions coming up.", Icons.Rounded.EventBusy) }
            items(upcoming.take(MAX_UPCOMING), key = { it.id }) { EventCard(it, now, Modifier.animateItem()) { open = it.id } }
            if (recordings.isNotEmpty()) {
                item(
                    key = "recH",
                ) { Section("Recordings · ${if (backlog.isEmpty()) "all ${recordings.size} watched" else backlog.backlogText()}") }
                group(backlog, { it.id }) { l, shapes -> LectureRow(model, l, courses, shapes) }
            }
            val material = units.filter { it.courseId == id }
            if (material.isNotEmpty()) {
                item(key = "matH") { Section("Lecture material") }
                material.byLecture().forEach { (title, list) ->
                    item(key = "lecture-${list.first().source.lectureId}") {
                        val done = list.count { it.completed }
                        Text(
                            "$title · $done of ${list.size} done",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 6.dp),
                        )
                    }
                    group(list, { it.id }) { u, shapes -> UnitRow(model, u, shapes) }
                }
            }
            item(key = "setH") { Section("Course settings") }
            item(key = "settings") { CourseSettings(model, c) }
        }
    }
    open?.let { e -> EventDetailsSheet(model, e) { open = null } }
}

@Composable
private fun Stat(
    label: String,
    value: String,
    modifier: Modifier,
) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Show in calendar and the short name the week grid uses (blank goes back to the automatic one). */
@Composable
private fun CourseSettings(
    model: AppModel,
    c: CourseView,
) {
    var editing by remember { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        SegmentedListItem(
            checked = !c.hidden,
            onCheckedChange = { model.setCourseHidden(c.id, !it) },
            shapes = ListItemDefaults.segmentedShapes(0, 2),
            colors = groupColors(),
            supportingContent = { Text("Off hides its sessions from Calendar and Today. Tasks stay.") },
            trailingContent = { Switch(checked = !c.hidden, onCheckedChange = null) },
        ) { Text("Show in calendar") }
        SegmentedListItem(
            onClick = { editing = true },
            shapes = ListItemDefaults.segmentedShapes(1, 2),
            colors = groupColors(),
            supportingContent = { Text(if (c.shortManual) c.short else "${c.short} (automatic)") },
            trailingContent = { Icon(Icons.Rounded.Edit, "Edit short name") },
        ) { Text("Short name") }
    }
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
                supportingText = { Text("Shown in narrow calendar columns and course badges. Leave empty for automatic.") },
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

private val CARD_MIN = 320.dp
private val GRID_WIDTH = 1200.dp
private const val MAX_UPCOMING = 12
private const val MAX_SHORT = 12
private const val PERCENT = 100
private const val TRACK_ALPHA = 0.2f
