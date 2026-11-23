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
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
        Source.TUMLIVE ->
            "Log in at https://live.rbg.tum.de in your browser. Open the developer tools (F12), then Application (Chrome) " +
                "or Storage (Firefox), then Cookies, then live.rbg.tum.de, and copy the value of \"jwt\". " +
                "It lasts 7 days; after that you paste a new one."
        Source.ARTEMIS ->
            "Log in at https://artemis.tum.de in your browser, with \"Remember me\" or a passkey for a longer session. " +
                "Open the developer tools (F12), then Application (Chrome) or Storage (Firefox), then Cookies, " +
                "then artemis.tum.de, and copy the value of \"jwt\". Artemis renews it while UniPlaner uses it."
        else -> ""
    }

/** Sources whose secret is a pasted browser session cookie. */
private val Source.usesCookie get() = this == Source.TUMLIVE || this == Source.ARTEMIS

@Composable
fun ConnectorsScreen(
    model: AppModel,
    modifier: Modifier = Modifier,
) {
    val connectors by model.connectors.collectAsState()
    val session by model.session.collectAsState()
    val sync by model.sync.collectAsState()
    var login by remember { mutableStateOf<List<LoginSite>?>(null) }
    login?.let { sites ->
        SessionLoginFlow(model, sites, onClose = { login = null })
        return
    }
    // Sites whose session is missing or dead: one login run connects them all.
    val needLogin =
        LoginSite.entries.filter { site ->
            connectors.firstOrNull { it.source == site.source }?.state.let {
                it == null || it == ConnectorState.NOT_CONNECTED || it == ConnectorState.NEEDS_REAUTH
            }
        }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        if (embeddedLoginSupported && needLogin.isNotEmpty()) {
            item { TumLoginCard(needLogin) { login = needLogin } }
        }
        item { Section("Sources") }
        items(connectors, key = { it.source.name }) { c -> ConnectorCard(model, c) { site -> login = listOf(site) } }
        item { Section("Notifications") }
        item { NotificationSettings(model) }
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

/** One login window for every TUM-login site that needs it. */
@Composable
private fun TumLoginCard(
    sites: List<LoginSite>,
    onStart: () -> Unit,
) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val names = sites.joinToString(" and ") { it.source.label }
            Text("Connect $names", style = MaterialTheme.typography.titleMedium)
            Text(
                "Log in with TUM login in a window here. You type your password on TUM's own page; " +
                    "UniPlaner only keeps the session it gets afterwards.",
                style = MaterialTheme.typography.bodySmall,
            )
            Button(onClick = onStart) { Text("Log in with TUM") }
        }
    }
}

@Composable
private fun ConnectorCard(
    model: AppModel,
    c: ConnectorStatus,
    onLogin: (LoginSite) -> Unit,
) {
    val site = LoginSite.entries.firstOrNull { it.source == c.source }?.takeIf { embeddedLoginSupported }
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
            } else if (site != null && !editing && (!connected || c.state == ConnectorState.NEEDS_REAUTH)) {
                Button(onClick = { onLogin(site) }) { Text("Log in with TUM") }
                TextButton(onClick = { editing = true }) { Text("Paste a cookie instead") }
            } else if (!connected || editing || c.state == ConnectorState.NEEDS_REAUTH) {
                Text(c.source.howTo(), style = MaterialTheme.typography.bodySmall)
                if (c.source.usesCookie && !embeddedLoginSupported) {
                    Text(
                        "Easier: use \"Log in with TUM\" in the UniPlaner desktop or Android app. The web app then uses that connection too.",
                        style = MaterialTheme.typography.bodySmall,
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
                    TextButton(onClick = { editing = !editing }) {
                        Text(
                            if (editing) {
                                "Cancel"
                            } else if (c.source.usesCookie) {
                                "New cookie"
                            } else {
                                "Change URL"
                            },
                        )
                    }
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

/** Per device: deadline reminders (24 h and 2 h before) and news (recordings, exercises, logins to renew). */
@Composable
private fun NotificationSettings(model: AppModel) {
    val settings by model.notify.collectAsState()
    var asked by remember { mutableStateOf(false) }
    Column {
        if (!model.notifier.available) {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (asked) {
                        "If you allowed notifications, they work from now on."
                    } else {
                        "Notifications are not allowed on this device yet."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                if (!asked) {
                    Button(onClick = {
                        asked = true
                        model.notifier.requestPermission()
                    }) { Text("Allow notifications") }
                }
            }
        }
        ListItem(
            supportingContent = { Text("24 h and 2 h before open deadlines") },
            trailingContent = {
                Switch(
                    checked = settings.deadlines,
                    onCheckedChange = { model.setNotify(settings.copy(deadlines = it)) },
                )
            },
        ) { Text("Deadline reminders") }
        ListItem(
            supportingContent = { Text("New recordings and Artemis exercises; sources that need a new login") },
            trailingContent = { Switch(checked = settings.news, onCheckedChange = { model.setNotify(settings.copy(news = it)) }) },
        ) { Text("News") }
        Text(
            notifyHint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}
