@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.shared.model.CourseView
import app.uniplaner.shared.model.Source

/** One course: numbers on top, then open tasks and sessions; recordings and settings beside. */
@Suppress("LongMethod")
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
    val connectors by model.connectors.collectAsState()
    val artemis = connectors.firstOrNull { it.source == Source.ARTEMIS }?.courses?.get(id)
    val c = courses.firstOrNull { it.id == id }
    if (c == null) {
        LaunchedEffect(id) { onBack() }
        return
    }
    val uri = LocalUriHandler.current
    val nav = LocalNavigator.current
    val now = Fmt.now()
    val upcoming = events.filter { it.courseId == id && !it.hidden && !it.seriesHidden && it.source.end > now }.sortedBy { it.source.start }
    val tasks = allTasks.filter { it.courseId == id }
    val openTasks = tasks.filter { !it.done }.sortedForWork()
    val recordings = lectures.filter { it.courseId == id }
    val backlog = recordings.backlog()
    AppPage(
        c.title,
        subtitle = c.code,
        onBack = onBack,
        maxWidth = null,
        actions = {
            artemis?.let { url ->
                Tip("Open in Artemis") {
                    IconButton(onClick = { uri.openUri(url) }) { Icon(Icons.Rounded.Code, "Open in Artemis") }
                }
            }
            c.url?.let { url ->
                Tip("Open in TUMonline") {
                    IconButton(onClick = { uri.openUri(url) }) { Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Open in TUMonline") }
                }
            }
        },
    ) { padding ->
        val head: LazyListScope.() -> Unit = {
            item(key = "stats") {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("${openTasks.size}", "open tasks", Modifier.weight(1f), Icons.Rounded.TaskAlt)
                    StatTile("${backlog.size}", "to watch", Modifier.weight(1f), Icons.Rounded.OndemandVideo) { nav.lectures(id) }
                }
            }
        }
        val overview: LazyListScope.() -> Unit = {
            item(key = "tasksH") { Section("Open tasks", count = openTasks.size.takeIf { it > 0 }) }
            if (openTasks.isEmpty()) item(key = "tasksE") { Empty("Nothing open.", Icons.AutoMirrored.Rounded.Assignment) }
            group(openTasks, { it.id }) { t, shapes -> TaskRow(model, t, shapes, now) }
            item(key = "upH") { Section("Upcoming") }
            if (upcoming.isEmpty()) item(key = "upE") { Empty("No sessions coming up.", Icons.Rounded.EventBusy) }
            group(upcoming.take(MAX_UPCOMING), { it.id }) { e, shapes -> EventRow(e, now, shapes, showDay = true) }
        }
        val recordingsColumn: LazyListScope.() -> Unit = {
            if (recordings.isEmpty()) {
                item(key = "recH") { Section("Recordings") }
                item(key = "recE") { Empty("No recordings for this course.", Icons.Rounded.OndemandVideo) }
            }
            if (recordings.isNotEmpty()) {
                item(key = "recH") {
                    Section(
                        "Recordings",
                        count = backlog.size.takeIf { it > 0 },
                        action = { SeeAll("All ${recordings.size}") { nav.lectures(id) } },
                    )
                }
                item(key = "recText") {
                    Text(
                        if (backlog.isEmpty()) "All ${recordings.size} watched" else backlog.backlogText(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
                    )
                }
                // Started ones first, then the oldest not watched: the next few to catch up on.
                val next = (recordings.continueWatching() + backlog).distinct().take(MAX_RECORDINGS)
                val numbers = recordings.numbers()
                group(next, { it.id }) { l, shapes -> LectureRow(model, l, courses, shapes, number = numbers[l.id], showCourse = false) }
            }
        }
        val materialColumn: LazyListScope.() -> Unit = {
            item(key = "setH") { Section("Course settings") }
            item(key = "settings") { CourseSettings(model, c, artemis != null) }
        }
        val extra: LazyListScope.() -> Unit = {
            recordingsColumn()
            materialColumn()
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val dir = LocalLayoutDirection.current
            val inner = maxWidth - padding.calculateStartPadding(dir) - padding.calculateEndPadding(dir)
            val columns: List<LazyListScope.() -> Unit> =
                when {
                    // Very wide: what is due, the recordings, the material and settings, each in its own column.
                    inner >= THREE_COLUMNS ->
                        listOf({
                            head()
                            overview()
                        }, recordingsColumn, materialColumn)
                    inner >= TWO_COLUMNS ->
                        listOf({
                            head()
                            overview()
                        }, extra)
                    else ->
                        listOf({
                            head()
                            overview()
                            extra()
                        })
                }
            ListColumns(padding, columns)
        }
    }
}

/**
 * Show in calendar, the short name the week grid uses (blank goes back to the automatic one) and the course's Artemis
 * calendar link.
 */
@Composable
private fun CourseSettings(
    model: AppModel,
    c: CourseView,
    artemisLinked: Boolean,
) {
    var editing by remember { mutableStateOf(false) }
    var linking by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        SwitchRow(
            "Show in calendar",
            !c.hidden,
            { model.setCourseHidden(c.id, !it) },
            ListItemDefaults.segmentedShapes(0, 3),
            "Off hides its sessions from Calendar and Today. Tasks stay.",
        )
        SegmentedListItem(
            onClick = { editing = true },
            shapes = ListItemDefaults.segmentedShapes(1, 3),
            colors = groupColors(),
            supportingContent = { Text(if (c.shortManual) c.short else "${c.short} (automatic)") },
            trailingContent = { Icon(Icons.Rounded.Edit, "Edit short name") },
        ) { Text("Short name") }
        SegmentedListItem(
            onClick = { linking = true },
            shapes = ListItemDefaults.segmentedShapes(2, 3),
            colors = groupColors(),
            supportingContent = { Text(if (artemisLinked) "Linked: deadlines, exams and tutorials show here" else "Not linked") },
            trailingContent = { Icon(Icons.Rounded.Edit, "Edit Artemis calendar link") },
        ) { Text("Artemis calendar") }
    }
    if (linking) ArtemisLinkSheet(model, c, artemisLinked) { linking = false }
    if (!editing) return
    var text by remember { mutableStateOf(if (c.shortManual) c.short else "") }
    FormSheet(
        title = "Short name",
        onDismiss = { editing = false },
        actions = {
            FormActions("Save", true, { editing = false }) {
                model.setCourseShort(c.id, text)
                editing = false
            }
        },
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.take(MAX_SHORT) },
            singleLine = true,
            placeholder = { Text(c.short) },
            supportingText = { Text("Shown in narrow calendar columns and course badges. Leave empty for automatic.") },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** One course's Artemis calendar link. The link is secret, so the server never sends it back; saving replaces it. */
@Composable
private fun ArtemisLinkSheet(
    model: AppModel,
    c: CourseView,
    linked: Boolean,
    onDismiss: () -> Unit,
) {
    var url by remember { mutableStateOf("") }
    FormSheet(
        title = "Artemis calendar",
        onDismiss = onDismiss,
        actions = {
            if (linked) {
                TextButton(onClick = {
                    model.setArtemisLink(c.id, "")
                    onDismiss()
                }) { Text("Remove link") }
            }
            FormActions("Save", url.isNotBlank(), onDismiss) {
                model.setArtemisLink(c.id, url)
                onDismiss()
            }
        },
    ) {
        Text(ARTEMIS_HOW_TO, style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(
            value = url,
            onValueChange = { url = it.trim() },
            singleLine = true,
            label = { Text(if (linked) "New calendar link" else "Calendar link") },
            supportingText = { Text("This works like a password for your data. It is stored encrypted on your server.") },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Where to find a course's Artemis calendar link; shared with the Artemis entry in Settings. */
internal const val ARTEMIS_HOW_TO =
    "In Artemis, open the course, then Calendar, then Subscribe. Tick Exercises, Exams and Tutorials and copy the link " +
        "(https://artemis.tum.de/api/calendar/courses/.../calendar-events-ics?token=...). " +
        "UniPlaner never logs in to Artemis, so it cannot interfere with online exams."

private const val MAX_UPCOMING = 12
private const val MAX_RECORDINGS = 5
private const val MAX_SHORT = 12
private val THREE_COLUMNS = 1200.dp
private val TWO_COLUMNS = 880.dp
