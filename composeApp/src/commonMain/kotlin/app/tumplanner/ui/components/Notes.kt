package app.tumplanner.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.shared.sync.Conflicts
import app.tumplanner.shared.sync.Hlc
import app.tumplanner.ui.Fmt
import kotlinx.coroutines.delay

/**
 * Notes of one record, saved a moment after typing stops and when the sheet closes.
 * Each save sends the stamp the user started from, so an edit from another device that arrives meanwhile
 * becomes a conflict copy on the server instead of being overwritten.
 */
@Composable
fun NotesField(
    model: AppModel,
    id: String,
    collection: String,
    notes: String?,
    stamp: Hlc?,
    conflicts: List<Conflicts.Copy>,
    modifier: Modifier = Modifier,
) {
    var text by remember(id) { mutableStateOf(notes.orEmpty()) }
    // What the store holds as far as this field knows, and the stamp of that value.
    var saved by remember(id) { mutableStateOf(notes.orEmpty()) }
    var base by remember(id) { mutableStateOf(stamp) }
    LaunchedEffect(notes, stamp) {
        val stored = notes.orEmpty()
        when {
            // Nothing unsaved: take in the store's text, wherever it came from.
            text == saved || text == stored -> {
                text = stored
                saved = stored
                base = stamp
            }
            // The store caught up with our own last save while the user kept typing: build the next save on that
            // stamp, or the server takes it for an edit from another device and keeps a conflict copy.
            stored == saved -> base = stamp
        }
    }
    val save by rememberUpdatedState {
        if (text != saved) {
            model.setNotes(id, collection, text, base ?: Conflicts.NONE)
            saved = text
        }
    }
    LaunchedEffect(text) {
        delay(SAVE_AFTER_MS)
        save()
    }
    DisposableEffect(id) { onDispose { save() } }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Notes") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )
        conflicts.forEach { c -> ConflictCard(model, id, collection, notes, c) }
    }
}

@Composable
private fun ConflictCard(
    model: AppModel,
    id: String,
    collection: String,
    current: String?,
    copy: Conflicts.Copy,
) {
    Surface(shape = MaterialTheme.shapes.largeIncreased, color = MaterialTheme.colorScheme.tertiaryContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Edited at the same time on another device (${Fmt.dueText(copy.hlc.wall)})", style = MaterialTheme.typography.labelLarge)
            Text(copy.text, style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { model.resolveConflict(id, collection, current, copy, AppModel.Resolve.KEEP_BOTH) }) {
                    Text("Keep both")
                }
                TextButton(onClick = { model.resolveConflict(id, collection, current, copy, AppModel.Resolve.USE_COPY) }) {
                    Text("Use this one")
                }
                TextButton(onClick = { model.resolveConflict(id, collection, current, copy, AppModel.Resolve.DISCARD) }) {
                    Text("Discard")
                }
            }
        }
    }
}

private const val SAVE_AFTER_MS = 1_500L
