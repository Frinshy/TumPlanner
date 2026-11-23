package app.uniplaner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.data.EventDraft
import app.uniplaner.data.label
import app.uniplaner.shared.model.Collections
import app.uniplaner.shared.model.navigaTumUrl
import app.uniplaner.shared.model.rooms

/**
 * Details of one session: rooms with NavigaTUM links, links out, notes, and hiding (this one, the series, the course).
 * Own events get edit and delete instead of hiding.
 */
@OptIn(ExperimentalMaterial3Api::class)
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
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(listOfNotNull(s.kind.label, course?.title).joinToString(" · "), style = MaterialTheme.typography.labelLarge)
                Text(s.title, style = MaterialTheme.typography.headlineSmall)
                val time = if (s.allDay) "all day" else "${Fmt.time(s.start)}–${Fmt.time(s.end)}"
                Text("${Fmt.day(Fmt.local(s.start).date)} · $time", style = MaterialTheme.typography.bodyLarge)
            }
            e.source.rooms().forEach { (name, code) ->
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    leadingContent = { Icon(Icons.Filled.Place, null) },
                    supportingContent = code?.let { { Text(it) } },
                    trailingContent = code?.let { c -> { TextButton(onClick = { uri.openUri(navigaTumUrl(c)) }) { Text("Map") } } },
                ) { Text(name) }
            }
            s.url?.let { url ->
                TextButton(onClick = { uri.openUri(url) }, Modifier.padding(horizontal = 12.dp)) { Text("Open in ${s.origin.label}") }
            }
            NotesField(
                model,
                e.id,
                Collections.EVENT,
                e.notes,
                e.notesStamp,
                e.noteConflicts,
                Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            if (e.own) {
                HideButton("Edit") { editing = true }
                HideButton("Delete") {
                    model.deleteEvent(e)
                    onDismiss()
                }
            } else {
                HideButton(if (e.hidden) "Show this session" else "Hide this session") { model.setHidden(e, !e.hidden) }
                val kind =
                    s.kind.label
                        ?.lowercase()
                        ?.let { "${it}s" } ?: "sessions"
                HideButton(if (e.seriesHidden) "Show all $kind of ${s.title}" else "Hide all $kind of ${s.title}") {
                    model.setSeriesHidden(e.series, !e.seriesHidden)
                }
            }
            course?.let { c ->
                HideButton(if (c.hidden) "Show ${c.title} in the calendar" else "Hide ${c.title} in the calendar") {
                    model.setCourseHidden(c.id, !c.hidden)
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
private fun HideButton(
    text: String,
    onClick: () -> Unit,
) = TextButton(onClick = onClick, modifier = Modifier.padding(horizontal = 12.dp)) { Text(text) }
