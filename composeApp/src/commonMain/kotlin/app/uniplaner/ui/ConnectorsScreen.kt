package app.uniplaner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.data.ConnectorStatus
import app.uniplaner.data.label
import app.uniplaner.shared.model.ConnectorState
import app.uniplaner.shared.model.Source

/** Where to find each export URL. The server only accepts URLs on these hosts. */
private fun Source.howTo(): String =
    when (this) {
        Source.MOODLE ->
            "Moodle: Calendar, then Export calendar. Choose \"All events\" and a time range, then copy the calendar URL " +
                "(https://www.moodle.tum.de/calendar/export_execute.php?...)."
        Source.TUMONLINE ->
            "Paste a TUMonline token, or the iCal link from My calendar, then Publish (Veröffentlichen) " +
                "(https://campus.tum.de/tumonline/...)."
        else -> ""
    }

@Composable
fun ConnectorsScreen(
    model: AppModel,
    modifier: Modifier = Modifier,
) {
    val connectors by model.connectors.collectAsState()
    val session by model.session.collectAsState()
    val sync by model.sync.collectAsState()
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Section("Sources") }
        items(connectors, key = { it.source.name }) { ConnectorCard(model, it) }
        item { Section("Account") }
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Signed in as ${session?.email.orEmpty()}")
                sync.lastSuccess?.let { Text("Last sync ${Fmt.dueText(it)}", style = MaterialTheme.typography.bodySmall) }
                if (sync.pending > 0) {
                    Text(
                        "${sync.pending} change(s) not synced yet. Signing out now discards them.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                OutlinedButton(onClick = model::signOut) { Text("Sign out") }
            }
        }
    }
}

@Composable
private fun ConnectorCard(
    model: AppModel,
    c: ConnectorStatus,
) {
    var url by rememberSaveable(c.source) { mutableStateOf("") }
    var editing by rememberSaveable(c.source) { mutableStateOf(false) }
    val connected = c.state != ConnectorState.NOT_CONNECTED
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(c.source.label, style = MaterialTheme.typography.titleMedium)
            Text(
                stateText(c),
                color = if (c.state.isProblem()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            c.lastError?.takeIf { c.state.isProblem() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            if (c.state == ConnectorState.PENDING) PendingToken(model)
            val tumOnlineToken = c.source == Source.TUMONLINE && !editing
            if (tumOnlineToken && (!connected || c.state == ConnectorState.NEEDS_REAUTH)) {
                TokenRequest(model)
                TextButton(onClick = { editing = true }) { Text("Use a token or iCal link instead") }
            } else if (!connected || editing || c.state == ConnectorState.NEEDS_REAUTH) {
                Text(c.source.howTo(), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(if (c.source == Source.TUMONLINE) "Token or calendar URL" else "Calendar URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "This works like a password for your data. It is stored encrypted on your server.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Button(
                    onClick = {
                        model.connect(c.source, url)
                        url = ""
                        editing = false
                    },
                    enabled = url.isNotBlank(),
                ) { Text(if (connected) "Save" else "Connect") }
            }
            if (connected) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { model.syncConnector(c.source) }) { Text("Sync now") }
                    TextButton(onClick = { editing = !editing }) { Text(if (editing) "Cancel" else "Change URL") }
                    TextButton(onClick = { model.disconnect(c.source) }) { Text("Disconnect") }
                }
            }
        }
    }
}

/** TUMonline: the server requests a token for the TUM ID; nothing secret is typed in here. */
@Composable
private fun TokenRequest(model: AppModel) {
    var tumId by rememberSaveable { mutableStateOf("") }
    Text(
        "Enter your TUM ID. UniPlaner asks TUMonline for a read-only token, which you then confirm in TUMonline. " +
            "No password needed.",
        style = MaterialTheme.typography.bodySmall,
    )
    OutlinedTextField(
        value = tumId,
        onValueChange = { tumId = it.trim().lowercase() },
        label = { Text("TUM ID (e.g. ab12cde)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Button(onClick = { model.requestTumOnlineToken(tumId) }, enabled = TUM_ID.matches(tumId)) { Text("Request token") }
}

@Composable
private fun PendingToken(model: AppModel) {
    Text(
        "Open TUMonline, then your business card (Visitenkarte), then Token-Verwaltung. Activate the token \"UniPlaner\" " +
            "and allow at least Kalender. UniPlaner checks every 2 minutes, or tap Check now.",
        style = MaterialTheme.typography.bodySmall,
    )
    Button(onClick = { model.syncConnector(Source.TUMONLINE) }) { Text("Check now") }
}

private val TUM_ID = Regex("[a-z]{2}[0-9]{2}[a-z]{3}")

private fun ConnectorState.isProblem() = this == ConnectorState.DEGRADED || this == ConnectorState.NEEDS_REAUTH

private fun stateText(c: ConnectorStatus): String {
    val last = c.lastSuccess?.let { " · last update ${Fmt.dueText(it)}" }.orEmpty()
    return when (c.state) {
        ConnectorState.OK -> "Connected$last"
        ConnectorState.DEGRADED -> "Having trouble, retrying$last"
        ConnectorState.NEEDS_REAUTH -> "Access stopped working. Connect again."
        ConnectorState.NOT_CONNECTED -> "Not connected"
        ConnectorState.PENDING -> "Waiting for you to confirm the token in TUMonline"
    }
}
