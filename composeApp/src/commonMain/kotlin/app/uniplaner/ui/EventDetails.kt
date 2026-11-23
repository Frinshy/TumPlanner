@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.data.EventDraft
import app.uniplaner.data.label
import app.uniplaner.shared.model.Collections
import app.uniplaner.shared.model.navigaTumUrl
import app.uniplaner.shared.model.rooms
import app.uniplaner.ui.theme.colors

/**
 * Details of one session: rooms with NavigaTUM links, links out, notes, and hiding (this one, the series, the course).
 * Own events get edit and delete instead of hiding.
 */
@Composable
fun EventDetailsSheet(
    model: AppModel,
    id: String,
    onDismiss: () -> Unit,
) {
    val events by model.events.collectAsState()
    val courses by model.courses.collectAsState()
    // Read the live view so the hide buttons flip right after a tap.
    val e = events.firstOrNull { it.id == id }
    if (e == null) {
        // Gone after a sync.
        LaunchedEffect(id) { onDismiss() }
        return
    }
    val s = e.source
    val course = courses.firstOrNull { it.id == e.courseId }
    val uri = LocalUriHandler.current
    var editing by remember { mutableStateOf(false) }
    val nav = LocalNavigator.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            s.kind.label?.let { kind ->
                val k = s.kind.colors()
                androidx.compose.material3.Surface(shape = MaterialTheme.shapes.small, color = k.container, contentColor = k.content) {
                    Text(
                        kind,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Text(s.title, style = MaterialTheme.typography.headlineSmall)
            val time = if (s.allDay) "all day" else "${Fmt.time(s.start)}–${Fmt.time(s.end)}"
            InfoLine(Icons.Rounded.AccessTime, "${Fmt.dayLong(Fmt.local(s.start).date)} · $time")
            course?.let { c ->
                OutlinedButton(onClick = {
                    onDismiss()
                    nav.open(Navigator.course(c.id))
                }) { Text(c.title, maxLines = 1) }
            }
            val rooms = s.rooms()
            if (rooms.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    rooms.forEachIndexed { i, (name, code) ->
                        SegmentedListItem(
                            onClick = { code?.let { uri.openUri(navigaTumUrl(it)) } },
                            enabled = code != null,
                            shapes = ListItemDefaults.segmentedShapes(i, rooms.size),
                            colors = groupColors(),
                            leadingContent = { Icon(Icons.Rounded.Place, null) },
                            supportingContent = code?.let { { Text(it) } },
                            trailingContent = code?.let { { Icon(Icons.Rounded.Map, "Show $name on the map") } },
                        ) { Text(name) }
                    }
                }
            }
            s.url?.let { url ->
                FilledTonalButton(onClick = { uri.openUri(url) }) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.padding(end = 8.dp))
                    Text("Open in ${s.origin.label}")
                }
            }
            NotesField(model, e.id, Collections.EVENT, e.notes, e.notesStamp, e.noteConflicts)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (e.own) {
                    Action(Icons.Rounded.Edit, "Edit") { editing = true }
                    Action(Icons.Rounded.Delete, "Delete") {
                        model.deleteEvent(e)
                        onDismiss()
                    }
                } else {
                    Action(
                        if (e.hidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        if (e.hidden) "Show this session" else "Hide this session",
                    ) { model.setHidden(e, !e.hidden) }
                    val kind =
                        s.kind.label
                            ?.lowercase()
                            ?.let { "${it}s" } ?: "sessions"
                    Action(
                        if (e.seriesHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        if (e.seriesHidden) "Show all $kind" else "Hide all $kind",
                    ) { model.setSeriesHidden(e.series, !e.seriesHidden) }
                }
                course?.let { c ->
                    Action(
                        if (c.hidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        if (c.hidden) "Show course in calendar" else "Hide course in calendar",
                    ) { model.setCourseHidden(c.id, !c.hidden) }
                }
            }
        }
    }
    if (editing) {
        EventEditorDialog(
            EventDraft(s.title, s.start, s.end, s.allDay, s.location.orEmpty()),
            Fmt.local(s.start).date,
            onSave = {
                model.saveEvent(e.id, it)
                editing = false
            },
            onDismiss = { editing = false },
        )
    }
}

@Composable
private fun Action(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
) = OutlinedButton(onClick = onClick) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.padding(end = 8.dp))
        Text(text)
    }
}
