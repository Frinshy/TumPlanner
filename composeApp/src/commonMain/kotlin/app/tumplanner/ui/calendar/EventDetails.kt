@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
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
import app.tumplanner.data.AppModel
import app.tumplanner.data.EventDraft
import app.tumplanner.data.label
import app.tumplanner.shared.model.Collections
import app.tumplanner.shared.model.EventKind
import app.tumplanner.shared.model.navigaTumUrl
import app.tumplanner.shared.model.rooms
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.AdaptiveSheet
import app.tumplanner.ui.components.CourseMark
import app.tumplanner.ui.components.EventEditorSheet
import app.tumplanner.ui.components.Group
import app.tumplanner.ui.components.InfoLine
import app.tumplanner.ui.components.LocalWindowClass
import app.tumplanner.ui.components.NotesField
import app.tumplanner.ui.components.SwitchRow
import app.tumplanner.ui.components.Tag
import app.tumplanner.ui.components.groupColors
import app.tumplanner.ui.label
import app.tumplanner.ui.recordingOf
import app.tumplanner.ui.shell.Detail
import app.tumplanner.ui.shell.LocalDetails
import app.tumplanner.ui.shell.LocalNavigator
import app.tumplanner.ui.shell.Navigator
import app.tumplanner.ui.theme.colors
import app.tumplanner.ui.watchLabel

/**
 * Details of one session: time, course, rooms with NavigaTUM links, the recording, links out, notes, and what the
 * calendar shows (this one, the series, the course). Own events get edit and delete instead.
 */
@Composable
fun EventDetailsSheet(
    model: AppModel,
    id: String,
    onDismiss: () -> Unit,
) {
    val events by model.events.collectAsState()
    val courses by model.courses.collectAsState()
    val lectures by model.lectures.collectAsState()
    val tasks by model.tasks.collectAsState()
    val details = LocalDetails.current
    // Read the live view so the switches flip right after a tap.
    val e = events.firstOrNull { it.id == id }
    if (e == null) {
        // Gone after a sync.
        LaunchedEffect(id) { onDismiss() }
        return
    }
    val s = e.source
    val course = courses.firstOrNull { it.id == e.courseId }
    val uri = LocalUriHandler.current
    var editing by remember(id) { mutableStateOf(false) }
    val nav = LocalNavigator.current
    if (editing) {
        EventEditorSheet(
            EventDraft(s.title, s.start, s.end, s.allDay, s.location.orEmpty()),
            Fmt.local(s.start).date,
            onSave = {
                model.saveEvent(e.id, it)
                editing = false
            },
            onDismiss = { editing = false },
        )
        // On phones the form replaces the sheet instead of stacking a second one on top.
        if (LocalWindowClass.current.compact) return
    }
    AdaptiveSheet(
        title = s.title,
        onDismiss = onDismiss,
        overline = s.kind.label?.let { kind -> { s.kind.colors().let { k -> Tag(kind, k.container, k.content) } } },
    ) {
        val time = if (s.allDay) "all day" else "${Fmt.time(s.start)}–${Fmt.time(s.end)}"
        InfoLine(Icons.Rounded.AccessTime, "${Fmt.dayLong(Fmt.local(s.start).date)} · $time")
        // A planned block plays the recording it is for; a held lecture plays its own recording.
        val planned = e.planFor?.let { p -> lectures.firstOrNull { it.id == p } }
        val recording = (planned ?: lectures.recordingOf(e))?.takeIf { it.stream != null }
        val plannedTask = e.planFor?.let { p -> tasks.firstOrNull { it.id == p } }
        // A held lecture of a course that is recorded, whose recording has not come in yet.
        val pending =
            recording == null &&
                s.kind == EventKind.LECTURE &&
                s.end <= Fmt.now() &&
                e.courseId != null &&
                lectures.any { it.courseId == e.courseId }
        if (pending) InfoLine(Icons.Rounded.OndemandVideo, "Recording not up yet; it shows here once TUM Live has it")
        if (recording != null || s.url != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                recording?.let { l ->
                    Button(onClick = {
                        onDismiss()
                        model.openPlayer(l)
                    }) {
                        Icon(Icons.Rounded.PlayArrow, null, Modifier.padding(end = 8.dp))
                        Text(watchLabel(l))
                    }
                    val text = if (l.watched) "Mark as not watched" else "Mark as watched"
                    OutlinedButton(onClick = { model.setWatched(l, !l.watched) }) {
                        Icon(
                            if (l.watched) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            null,
                            Modifier.padding(end = 8.dp),
                        )
                        Text(text)
                    }
                }
                s.url?.let { url ->
                    FilledTonalButton(onClick = { uri.openUri(url) }) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.padding(end = 8.dp))
                        Text("Open in ${s.origin.label}")
                    }
                }
            }
        }
        plannedTask?.let { t ->
            SegmentedListItem(
                onClick = { details.open(Detail.Task(t.id)) },
                shapes = ListItemDefaults.segmentedShapes(0, 1),
                colors = groupColors(),
                verticalAlignment = Alignment.CenterVertically,
                leadingContent = { Icon(Icons.AutoMirrored.Rounded.Assignment, null) },
                supportingContent = {
                    Text(listOfNotNull("Planned work", t.due?.let { "due ${Fmt.dueText(it)}" }).joinToString(" · "))
                },
                trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
            ) { Text(t.title, maxLines = 2) }
        }
        course?.let { c ->
            SegmentedListItem(
                onClick = {
                    onDismiss()
                    nav.open(Navigator.course(c.id))
                },
                shapes = ListItemDefaults.segmentedShapes(0, 1),
                colors = groupColors(),
                verticalAlignment = Alignment.CenterVertically,
                leadingContent = { CourseMark(c.id, c.short, size = 40.dp) },
                supportingContent = { Text("Course page") },
                trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
            ) { Text(c.title, maxLines = 2) }
        }
        val rooms = s.rooms()
        if (rooms.isNotEmpty()) {
            Group(rooms) { (name, code), shapes ->
                SegmentedListItem(
                    onClick = { code?.let { uri.openUri(navigaTumUrl(it)) } },
                    enabled = code != null,
                    shapes = shapes,
                    colors = groupColors(),
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = { Icon(Icons.Rounded.Place, null) },
                    supportingContent = code?.let { { Text(it) } },
                    trailingContent = code?.let { { Icon(Icons.Rounded.Map, "Show $name on the map") } },
                ) { Text(name) }
            }
        }
        NotesField(model, e.id, Collections.EVENT, e.notes, e.notesStamp, e.noteConflicts)
        if (e.own) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { editing = true }) {
                    Icon(Icons.Rounded.Edit, null, Modifier.padding(end = 8.dp))
                    Text("Edit")
                }
                OutlinedButton(onClick = {
                    model.deleteEvent(e)
                    onDismiss()
                }) {
                    Icon(Icons.Rounded.Delete, null, Modifier.padding(end = 8.dp))
                    Text("Delete")
                }
                // A repeating series: this one and every later one.
                val later = e.repeatId?.let { r -> events.filter { it.repeatId == r && it.source.start >= s.start } }.orEmpty()
                if (later.size > 1) {
                    OutlinedButton(onClick = {
                        model.deleteEvents(later, "${later.size} events deleted")
                        onDismiss()
                    }) { Text("Delete this and ${later.size - 1} later") }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("In the calendar", style = MaterialTheme.typography.titleSmallEmphasized, modifier = Modifier.padding(start = 4.dp))
                val kind =
                    s.kind.label
                        ?.lowercase()
                        ?.let { "${it}s" } ?: "sessions"
                val toggles =
                    listOfNotNull(
                        Toggle("This session", null, !e.hidden) { model.setHidden(e, !it) },
                        Toggle("All $kind of this series", null, !e.seriesHidden) { model.setSeriesHidden(e.series, !it) },
                        course?.let { c ->
                            Toggle("Whole course", "Off hides every session of ${c.short}", !c.hidden) { model.setCourseHidden(c.id, !it) }
                        },
                    )
                Group(toggles) { t, shapes -> SwitchRow(t.label, t.on, t.set, shapes, t.hint) }
            }
        }
    }
}

private class Toggle(
    val label: String,
    val hint: String?,
    val on: Boolean,
    val set: (Boolean) -> Unit,
)
