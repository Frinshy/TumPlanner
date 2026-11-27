@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.data.ConnectorStatus
import app.uniplaner.data.NotifyAccess
import app.uniplaner.data.NotifySettings
import app.uniplaner.data.Semester
import app.uniplaner.data.SyncStatus
import app.uniplaner.data.ThemeMode
import app.uniplaner.data.label
import app.uniplaner.shared.BuildInfo
import app.uniplaner.shared.model.ConnectorState
import app.uniplaner.shared.model.Reminders
import app.uniplaner.shared.model.Source
import app.uniplaner.ui.theme.Dimens
import app.uniplaner.ui.theme.platformColorScheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Account, connections and notifications: everything set up once, reached from the avatar on every tab. */
@Composable
fun SettingsScreen(
    model: AppModel,
    onBack: () -> Unit,
) {
    val connectors by model.connectors.collectAsState()
    val session by model.session.collectAsState()
    val sync by model.sync.collectAsState()
    val nav = LocalNavigator.current
    val details = LocalDetails.current
    // Sites whose session is missing or dead: one login run connects them all.
    val needLogin =
        LoginSite.entries.filter { site ->
            connectors.firstOrNull { it.source == site.source }?.state.let {
                it == null || it == ConnectorState.NOT_CONNECTED || it == ConnectorState.NEEDS_REAUTH
            }
        }
    val wide = LocalWindowClass.current.twoPane
    AppPage("Settings", onBack = onBack, maxWidth = if (wide) null else Dimens.readable) { padding ->
        val main: LazyListScope.() -> Unit = {
            item(key = "account") { AccountCard(model, session?.email, sync) }
            if (embeddedLoginSupported && needLogin.isNotEmpty()) {
                item(key = "tum") {
                    Banner(
                        "Connect ${needLogin.joinToString(" and ") { it.source.label }}",
                        "Log in with TUM login in a window here. You type your password on TUM's own page; " +
                            "UniPlaner only keeps the session it gets afterwards.",
                        Icons.Rounded.Key,
                        "Log in with TUM",
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.onPrimaryContainer,
                        Modifier.padding(top = 12.dp),
                    ) { nav.open(Navigator.login(needLogin)) }
                }
            }
            item(key = "sourcesH") { Section("Connections") }
            group(connectors, { it.source.name }) { c, shapes ->
                val detail = Detail.Connector(c.source)
                SegmentedListItem(
                    selected = details.isOpen(detail) && LocalWindowClass.current.twoPane,
                    onClick = { details.toggle(detail) },
                    shapes = shapes,
                    colors = groupColors(),
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = { SourceMark(c) },
                    supportingContent = {
                        val cs = MaterialTheme.colorScheme
                        Text(
                            stateText(c),
                            color = if (c.state.needsAttention()) cs.error else cs.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    trailingContent = {
                        when {
                            c.state.needsAttention() ->
                                Icon(
                                    Icons.Rounded.ErrorOutline,
                                    "Needs attention",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            c.state == ConnectorState.OK ->
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    "Connected",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            else -> Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
                        }
                    },
                ) { Text(c.source.label) }
            }
        }
        val notifications: LazyListScope.() -> Unit = {
            item(key = "lookH") { Section("Appearance") }
            item(key = "look") { AppearanceSettings(model) }
            item(key = "notifyH") { Section("Notifications") }
            item(key = "notify") { NotificationSettings(model) }
            item(key = "semesterH") { Section("Semester") }
            item(key = "semester") { SemesterSetting(model) }
            item(key = "dataH") { Section("Your data") }
            item(key = "data") { BackupSettings(model) }
            item(key = "feedH") { Section("Calendar apps") }
            item(key = "feed") { CalendarFeedSettings(model) }
            if (model.offline.supported) {
                item(key = "downloadsH") { Section("Downloads") }
                item(key = "downloads") { DownloadSettings(model) }
            }
            item(key = "aboutH") { Section("About") }
            item(key = "about") { AboutSettings(model) }
        }
        // Wide: account and connections beside the notifications, filling the pane.
        ListColumns(
            padding,
            if (wide) {
                listOf(main, notifications)
            } else {
                listOf({
                    main()
                    notifications()
                })
            },
        )
    }
}

/** The source's icon on a cookie, tinted by its state. */
@Composable
private fun SourceMark(c: ConnectorStatus) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) =
        when {
            c.state.needsAttention() -> cs.errorContainer to cs.onErrorContainer
            c.state == ConnectorState.OK -> cs.primaryContainer to cs.onPrimaryContainer
            else -> cs.surfaceContainerHighest to cs.onSurfaceVariant
        }
    ShapeIcon(c.source.icon, MaterialShapes.Cookie9Sided, bg, fg)
}

private val Source.icon: ImageVector
    get() =
        when (this) {
            Source.TUMONLINE -> Icons.Rounded.CalendarMonth
            Source.MOODLE -> Icons.AutoMirrored.Rounded.Assignment
            Source.ARTEMIS -> Icons.Rounded.Code
            Source.TUMLIVE -> Icons.Rounded.OndemandVideo
            else -> Icons.Rounded.Link
        }

@Composable
private fun AccountCard(
    model: AppModel,
    email: String?,
    sync: SyncStatus,
) {
    val c = MaterialTheme.colorScheme
    var confirmSignOut by remember { mutableStateOf(false) }
    HeroCard(c.surfaceContainerHigh, c.onSurface, Modifier.padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Avatar(email, Modifier.size(64.dp))
            Column(Modifier.weight(1f)) {
                Text(email.orEmpty(), style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    sync.lastSuccess?.let { "Last sync ${Fmt.dueText(it)}" } ?: "Not synced yet",
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.onSurfaceVariant,
                )
            }
        }
        sync.error?.let { Text(it, color = c.error, style = MaterialTheme.typography.bodySmall) }
        if (sync.pending > 0) {
            Text(
                "${changes(sync.pending)} not synced yet. Signing out now discards them.",
                color = c.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = model::syncNow, enabled = !sync.manual) {
                Icon(Icons.Rounded.Sync, null, Modifier.padding(end = 8.dp))
                Text(if (sync.manual) "Syncing…" else "Sync now")
            }
            OutlinedButton(onClick = { confirmSignOut = true }) {
                Icon(Icons.AutoMirrored.Rounded.Logout, null, Modifier.padding(end = 8.dp))
                Text("Sign out")
            }
        }
    }
    if (confirmSignOut) {
        ConfirmDialog(
            title = "Sign out?",
            text =
                if (sync.pending > 0) {
                    "${changes(sync.pending)} on this device have not reached the server yet and will be lost. " +
                        "Sync first to keep them."
                } else {
                    "This device forgets your data until you sign in again. Everything synced stays on the server."
                },
            confirm = if (sync.pending > 0) "Sign out anyway" else "Sign out",
            onConfirm = model::signOut,
            onDismiss = { confirmSignOut = false },
        )
    }
}

private fun changes(n: Int) = if (n == 1) "1 change" else "$n changes"

/** A yes-or-no question before something that cannot be taken back. */
@Composable
private fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onConfirm()
            }) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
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
                    "Easier: use \"Log in with TUM\" in the UniPlaner desktop or Android app. The web app then uses that connection too.",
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
            text = "UniPlaner stops getting updates from it and the server forgets its login. What was already imported stays.",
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
        "Enter your TUM ID. UniPlaner asks TUMonline for a read-only token, which you then confirm in TUMonline. No password needed.",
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
        "Open TUMonline, then your business card (Visitenkarte), then Token-Verwaltung. Activate the token \"UniPlaner\" " +
            "and allow at least Kalender. UniPlaner checks every 2 minutes, or tap Check now.",
        style = MaterialTheme.typography.bodyMedium,
    )
    Button(onClick = { model.syncConnector(Source.TUMONLINE) }) { Text("Check now") }
}

/** Per device: light, dark or the system's theme; on Android 12+ also the wallpaper's colours. */
@Composable
private fun AppearanceSettings(model: AppModel) {
    val look by model.appearance.collectAsState()
    // Only offered where the platform has wallpaper colours.
    val hasDynamic = platformColorScheme(false) != null
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        SegmentedListItem(
            shapes = ListItemDefaults.segmentedShapes(0, if (hasDynamic) 2 else 1),
            colors = groupColors(),
            supportingContent = {
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    val modes = ThemeMode.entries
                    modes.forEachIndexed { i, mode ->
                        ToggleButton(
                            checked = look.theme == mode,
                            onCheckedChange = { model.setAppearance(look.copy(theme = mode)) },
                            modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                            shapes =
                                when (i) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    modes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                },
                        ) {
                            Text(
                                when (mode) {
                                    ThemeMode.SYSTEM -> "System"
                                    ThemeMode.LIGHT -> "Light"
                                    ThemeMode.DARK -> "Dark"
                                },
                            )
                        }
                    }
                }
            },
        ) { Text("Theme") }
        if (hasDynamic) {
            SwitchRow(
                "Wallpaper colours",
                look.dynamicColor,
                { model.setAppearance(look.copy(dynamicColor = it)) },
                ListItemDefaults.segmentedShapes(1, 2),
                "Off uses UniPlaner's own TUM blue. Course colours stay the same.",
            )
        }
    }
}

/**
 * Per device: deadline reminders at the chosen times before, and news (recordings, exercises, logins to renew).
 * Above them, while notifications cannot reach the user, what to do about it.
 */
@Composable
private fun NotificationSettings(model: AppModel) {
    val settings by model.notify.collectAsState()
    val notifier = model.notifier
    // The system dialog and the system settings change this outside the app; look again while it is not allowed.
    var access by remember { mutableStateOf(notifier.access) }
    LaunchedEffect(access) {
        while (access != NotifyAccess.ALLOWED) {
            delay(ACCESS_POLL_MS)
            access = notifier.access
        }
    }
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        when (access) {
            NotifyAccess.ALLOWED -> Unit
            NotifyAccess.ASK ->
                Banner(
                    "Turn on notifications",
                    "So UniPlaner can remind you of deadlines and tell you about new recordings.",
                    Icons.Rounded.NotificationsActive,
                    "Allow notifications",
                    cs.secondaryContainer,
                    cs.onSecondaryContainer,
                    Modifier.padding(bottom = 12.dp),
                ) { notifier.requestPermission() }
            NotifyAccess.BLOCKED ->
                Banner(
                    "Notifications are blocked",
                    if (notifier.canOpenSettings) {
                        "UniPlaner may not show notifications. Turn them on in the system settings."
                    } else {
                        "This browser blocks UniPlaner's notifications. Allow them in the site settings (the icon left of the address)."
                    },
                    Icons.Rounded.NotificationsOff,
                    if (notifier.canOpenSettings) "Open settings" else "Check again",
                    cs.errorContainer,
                    cs.onErrorContainer,
                    Modifier.padding(bottom = 12.dp),
                ) { if (notifier.canOpenSettings) notifier.openSettings() else access = notifier.access }
            NotifyAccess.UNSUPPORTED ->
                Text(
                    unsupportedHint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
                )
        }
        DeadlineRow(settings) { model.setNotify(it) }
        SwitchRow(
            "New recordings",
            settings.recordings,
            { model.setNotify(settings.copy(recordings = it)) },
            ListItemDefaults.segmentedShapes(1, NOTIFY_ROWS),
            "When TUM Live has a new lecture recording",
        )
        SwitchRow(
            "New Artemis exercises",
            settings.exercises,
            { model.setNotify(settings.copy(exercises = it)) },
            ListItemDefaults.segmentedShapes(2, NOTIFY_ROWS),
            "Open exercises that just appeared",
        )
        SwitchRow(
            "Connection problems",
            settings.connections,
            { model.setNotify(settings.copy(connections = it)) },
            ListItemDefaults.segmentedShapes(3, NOTIFY_ROWS),
            "When a source needs a new login",
        )
        SegmentedListItem(
            onClick = { model.setNotify(settings.copy(digest = !settings.digest)) },
            shapes = ListItemDefaults.segmentedShapes(4, NOTIFY_ROWS),
            colors = groupColors(),
            verticalAlignment = Alignment.CenterVertically,
            supportingContent = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Today's sessions, what is due and what is left to watch, in one notification")
                    if (settings.digest) {
                        TimeButton("At", settings.digestMin, { model.setNotify(settings.copy(digestMin = it)) }, Modifier.fillMaxWidth())
                    }
                }
            },
            trailingContent = { Switch(checked = settings.digest, onCheckedChange = null) },
        ) { Text("Morning summary") }
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                notifyHint,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (access == NotifyAccess.ALLOWED) TextButton(onClick = model::testNotification) { Text("Send a test") }
        }
    }
}

/** The deadline switch, and when it is on, how long before a deadline to remind (one or more). */
@Composable
private fun DeadlineRow(
    settings: NotifySettings,
    onChange: (NotifySettings) -> Unit,
) {
    val haptics = rememberHaptics()
    val chosen = settings.offsets.sortedDescending()
    SegmentedListItem(
        onClick = {
            haptics.toggle(!settings.deadlines)
            onChange(settings.copy(deadlines = !settings.deadlines))
        },
        shapes = ListItemDefaults.segmentedShapes(0, NOTIFY_ROWS),
        colors = groupColors(),
        supportingContent = {
            Column {
                Text(if (settings.deadlines) chosen.joinToString(", ") { Reminders.span(it) } + " before" else "Off")
                AnimatedVisibility(settings.deadlines) {
                    FlowRow(
                        Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Reminders.OPTIONS_MIN.forEach { off ->
                            val on = off in chosen
                            FilterChip(
                                selected = on,
                                // The last one stays: no reminder times means the switch is off.
                                enabled = !on || chosen.size > 1,
                                onClick = { onChange(settings.copy(offsets = if (on) chosen - off else chosen + off)) },
                                label = { Text(Reminders.span(off)) },
                            )
                        }
                    }
                }
            }
        },
        trailingContent = { Switch(checked = settings.deadlines, onCheckedChange = null) },
        modifier = Modifier.semantics { stateDescription = if (settings.deadlines) "On" else "Off" },
    ) { Text("Deadline reminders") }
}

private const val NOTIFY_ROWS = 5
private const val ACCESS_POLL_MS = 1_000L

/** This app's build and the server's, so a bug report can say which ones were running; plus who made it and where. */
@Composable
private fun AboutSettings(model: AppModel) {
    val server by model.server.collectAsState()
    // Null while asking; Unknown when the server did not answer or predates /version.
    val serverVersion by produceState<String?>(null, server) {
        value = model.serverVersion()?.let { versionText(it.version, it.commit) } ?: "Unknown"
    }
    val uri = LocalUriHandler.current
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        SegmentedListItem(
            shapes = ListItemDefaults.segmentedShapes(0, ABOUT_ROWS),
            colors = groupColors(),
            leadingContent = { Icon(Icons.Rounded.Info, null) },
            supportingContent = { Text(versionText(BuildInfo.VERSION, BuildInfo.COMMIT)) },
        ) { Text("App version") }
        SegmentedListItem(
            shapes = ListItemDefaults.segmentedShapes(1, ABOUT_ROWS),
            colors = groupColors(),
            leadingContent = { Icon(Icons.Rounded.Dns, null) },
            supportingContent = {
                Text("${serverVersion ?: "Checking…"} · $server", maxLines = 2, overflow = TextOverflow.Ellipsis)
            },
        ) { Text("Server version") }
        SegmentedListItem(
            shapes = ListItemDefaults.segmentedShapes(2, ABOUT_ROWS),
            colors = groupColors(),
            leadingContent = { Icon(Icons.Rounded.Person, null) },
            supportingContent = { Text(AUTHOR) },
        ) { Text("Author") }
        SegmentedListItem(
            selected = false,
            onClick = { uri.openUri(REPO_URL) },
            shapes = ListItemDefaults.segmentedShapes(3, ABOUT_ROWS),
            colors = groupColors(),
            leadingContent = { Icon(Icons.Rounded.Code, null) },
            trailingContent = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Open on GitHub") },
            supportingContent = { Text(REPO_URL.removePrefix("https://"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        ) { Text("Source code") }
    }
}

private const val ABOUT_ROWS = 4
private const val AUTHOR = "Frinshy"
private const val REPO_URL = "https://github.com/Frinshy/UniPlanner"

private fun versionText(
    version: String,
    commit: String,
) = if (commit.isEmpty()) version else "$version ($commit)"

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

/** Only this semester in the lists; synced. Moves on by itself when the next semester starts. */
@Composable
private fun SemesterSetting(model: AppModel) {
    val on by model.semesterOnly.collectAsState()
    val semester = Semester.current(Fmt.now())
    SwitchRow(
        "Only ${semester.name}",
        on,
        model::setSemesterOnly,
        ListItemDefaults.segmentedShapes(0, 1),
        "Courses, tasks and recordings of earlier semesters leave the lists; nothing is deleted and the calendar " +
            "keeps its history. Moves on to the next semester by itself.",
    )
}

/** One JSON file with everything the user owns, and merging one back in. */
@Composable
private fun BackupSettings(model: AppModel) {
    val files = rememberFilePorter()
    val scope = rememberCoroutineScope()
    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(0, 1),
        colors = groupColors(),
        supportingContent = {
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Your own tasks and events, marks, notes, grades, study time and settings as one file. What " +
                        "TUMonline, Moodle, Artemis and TUM Live bring comes back by itself. Importing adds to what is " +
                        "here and never deletes.",
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        scope.launch { files.save("uniplaner-backup-${Fmt.today()}.json", model.exportBackup()) }
                    }) { Text("Export") }
                    OutlinedButton(onClick = { files.open(model::importBackup) }) { Text("Import") }
                }
            }
        },
    ) { Text("Backup") }
}
