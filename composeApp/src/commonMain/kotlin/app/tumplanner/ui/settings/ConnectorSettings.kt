@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.data.ConnectorStatus
import app.tumplanner.data.label
import app.tumplanner.shared.model.ConnectorState
import app.tumplanner.shared.model.Source
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.AdaptiveSheet
import app.tumplanner.ui.components.ShapeIcon
import app.tumplanner.ui.courses.ARTEMIS_HOW_TO
import app.tumplanner.ui.needsAttention
import app.tumplanner.ui.shell.LocalNavigator
import app.tumplanner.ui.shell.Navigator
import kotlinx.coroutines.launch

/** The source's icon on a cookie, tinted by its state. */
@Composable
internal fun SourceMark(c: ConnectorStatus) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) =
        when {
            c.state.needsAttention() -> cs.errorContainer to cs.onErrorContainer
            c.state == ConnectorState.OK -> cs.primaryContainer to cs.onPrimaryContainer
            else -> cs.surfaceContainerHighest to cs.onSurfaceVariant
        }
    ShapeIcon(c.source.icon, MaterialShapes.Cookie9Sided, bg, fg)
}

internal val Source.icon: ImageVector
    get() =
        when (this) {
            Source.TUMONLINE -> Icons.Rounded.CalendarMonth
            Source.MOODLE -> Icons.AutoMirrored.Rounded.Assignment
            Source.ARTEMIS -> Icons.Rounded.Code
            Source.TUMLIVE -> Icons.Rounded.OndemandVideo
            else -> Icons.Rounded.Link
        }

/** A source's details: its state, how to connect, and sync / change / disconnect. */
@Composable
fun ConnectorDetailsSheet(
    model: AppModel,
    source: Source,
    onDismiss: () -> Unit,
) {
    val connectors by model.connectors.collectAsState()
    val c = connectors.firstOrNull { it.source == source }
    if (c == null) {
        LaunchedEffect(source) { onDismiss() }
        return
    }
    val nav = LocalNavigator.current
    AdaptiveSheet(
        title = c.source.label,
        onDismiss = onDismiss,
        overline = { Row(verticalAlignment = Alignment.CenterVertically) { SourceMark(c) } },
    ) {
        ConnectorBody(model, c) { site ->
            onDismiss()
            nav.open(Navigator.login(listOf(site)))
        }
    }
}

@Composable
private fun ConnectorBody(
    model: AppModel,
    c: ConnectorStatus,
    onLogin: (LoginSite) -> Unit,
) {
    val site = LoginSite.entries.firstOrNull { it.source == c.source }?.takeIf { embeddedLoginSupported }
    var url by rememberSaveable(c.source) { mutableStateOf("") }
    var editing by rememberSaveable(c.source) { mutableStateOf(false) }
    var busy by remember(c.source) { mutableStateOf(false) }
    var confirmDisconnect by remember(c.source) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val connected = c.state != ConnectorState.NOT_CONNECTED
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            stateText(c),
            style = MaterialTheme.typography.bodyLarge,
            color = if (c.state.isProblem()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        c.lastError?.takeIf { c.state.isProblem() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        if (c.state == ConnectorState.PENDING) PendingToken(model)
        val tumOnlineToken = c.source == Source.TUMONLINE && !editing
        if (c.source == Source.ARTEMIS) {
            // Links are set per course, in each course's settings.
            Text(c.source.howTo(), style = MaterialTheme.typography.bodyMedium)
        } else if (tumOnlineToken && (!connected || c.state == ConnectorState.NEEDS_REAUTH)) {
            TokenRequest(model)
            TextButton(onClick = { editing = true }) { Text("Use a token or iCal link instead") }
        } else if (site != null && !editing && (!connected || c.state == ConnectorState.NEEDS_REAUTH)) {
            Button(onClick = { onLogin(site) }) {
                Icon(Icons.Rounded.Key, null, Modifier.padding(end = 8.dp))
                Text("Log in with TUM")
            }
            TextButton(onClick = { editing = true }) { Text("Paste a cookie instead") }
        } else if (!connected || editing || c.state == ConnectorState.NEEDS_REAUTH) {
            Text(c.source.howTo(), style = MaterialTheme.typography.bodyMedium)
            if (c.source.usesCookie && !embeddedLoginSupported) {
                Text(
                    "Easier: use \"Log in with TUM\" in the TumPlanner desktop or Android app. The web app then uses that connection too.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = {
                    Text(
                        when {
                            c.source == Source.TUMONLINE -> "Token or calendar URL"
                            c.source.usesCookie -> "Session cookie (jwt)"
                            else -> "Calendar URL"
                        },
                    )
                },
                supportingText = { Text("This works like a password for your data. It is stored encrypted on your server.") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    busy = true
                    scope.launch {
                        // Kept when it did not work, so a typo can be fixed instead of pasted again.
                        if (model.connect(c.source, url.trim())) {
                            url = ""
                            editing = false
                        }
                        busy = false
                    }
                },
                enabled = url.isNotBlank() && !busy,
            ) {
                Text(
                    if (busy) {
                        "Checking…"
                    } else if (connected) {
                        "Save"
                    } else {
                        "Connect"
                    },
                )
            }
        }
        if (connected) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { model.syncConnector(c.source) }) {
                    Icon(Icons.Rounded.Sync, null, Modifier.padding(end = 8.dp))
                    Text("Sync now")
                }
                if (c.source != Source.ARTEMIS) {
                    OutlinedButton(onClick = { editing = !editing }) {
                        Text(
                            when {
                                editing -> "Cancel"
                                c.source.usesCookie -> "New cookie"
                                else -> "Change URL"
                            },
                        )
                    }
                }
                TextButton(onClick = { confirmDisconnect = true }) { Text("Disconnect") }
            }
        }
    }
    if (confirmDisconnect) {
        ConfirmDialog(
            title = "Disconnect ${c.source.label}?",
            text = "TumPlanner stops getting updates from it and the server forgets its login. What was already imported stays.",
            confirm = "Disconnect",
            onConfirm = { model.disconnect(c.source) },
            onDismiss = { confirmDisconnect = false },
        )
    }
}

/** TUMonline: the server requests a token for the TUM ID; nothing secret is typed in here. */
@Composable
private fun TokenRequest(model: AppModel) {
    var tumId by rememberSaveable { mutableStateOf("") }
    Text(
        "Enter your TUM ID. TumPlanner asks TUMonline for a read-only token, which you then confirm in TUMonline. No password needed.",
        style = MaterialTheme.typography.bodyMedium,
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
        "Open TUMonline, then your business card (Visitenkarte), then Token-Verwaltung. Activate the token \"TumPlanner\" " +
            "and allow at least Kalender. TumPlanner checks every 2 minutes, or tap Check now.",
        style = MaterialTheme.typography.bodyMedium,
    )
    Button(onClick = { model.syncConnector(Source.TUMONLINE) }) { Text("Check now") }
}

/** Where to find each export URL. The server only accepts URLs on these hosts. */
private fun Source.howTo(): String =
    when (this) {
        Source.MOODLE ->
            "Moodle: Calendar, then Export calendar. Choose \"All events\" and a time range, then copy the calendar URL " +
                "(https://www.moodle.tum.de/calendar/export_execute.php?...)."
        Source.TUMONLINE ->
            "Paste a TUMonline token, or the iCal link from My calendar, then Publish (Veröffentlichen) " +
                "(https://campus.tum.de/tumonline/...)."
        Source.TUMLIVE ->
            "Log in at https://live.rbg.tum.de in your browser. Open the developer tools (F12), then Application (Chrome) " +
                "or Storage (Firefox), then Cookies, then live.rbg.tum.de, and copy the value of \"jwt\". " +
                "It lasts 7 days; after that you paste a new one."
        Source.ARTEMIS ->
            "Artemis is linked per course: open a course in Courses, then \"Artemis calendar\" in its settings. $ARTEMIS_HOW_TO"
        else -> ""
    }

/** Sources whose secret is a pasted browser session cookie. */
private val Source.usesCookie get() = this == Source.TUMLIVE

private val TUM_ID = Regex("[a-z]{2}[0-9]{2}[a-z]{3}")

private fun ConnectorState.isProblem() = this == ConnectorState.DEGRADED || this == ConnectorState.NEEDS_REAUTH

internal fun stateText(c: ConnectorStatus): String {
    val last = c.lastSuccess?.let { " · last update ${Fmt.dueText(it)}" }.orEmpty()
    return when (c.state) {
        ConnectorState.OK -> "Connected$last"
        ConnectorState.DEGRADED -> "Having trouble, retrying$last"
        ConnectorState.NEEDS_REAUTH -> "Access stopped working. Connect again."
        ConnectorState.NOT_CONNECTED -> "Not connected"
        ConnectorState.PENDING -> "Waiting for you to confirm the token in TUMonline"
    }
}
