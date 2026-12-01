@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.data.SyncStatus
import app.tumplanner.data.label
import app.tumplanner.shared.model.ConnectorState
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.AppPage
import app.tumplanner.ui.components.Avatar
import app.tumplanner.ui.components.Banner
import app.tumplanner.ui.components.HeroCard
import app.tumplanner.ui.components.ListColumns
import app.tumplanner.ui.components.LocalWindowClass
import app.tumplanner.ui.components.Section
import app.tumplanner.ui.components.UnencryptedNotice
import app.tumplanner.ui.components.group
import app.tumplanner.ui.components.groupColors
import app.tumplanner.ui.lectures.DownloadSettings
import app.tumplanner.ui.needsAttention
import app.tumplanner.ui.shell.Detail
import app.tumplanner.ui.shell.LocalDetails
import app.tumplanner.ui.shell.LocalNavigator
import app.tumplanner.ui.shell.Navigator
import app.tumplanner.ui.theme.Dimens

/** Account, connections and notifications: everything set up once, reached from the avatar on every tab. */
@Composable
fun SettingsScreen(
    model: AppModel,
    onBack: () -> Unit,
) {
    val connectors by model.connectors.collectAsState()
    val session by model.session.collectAsState()
    val sync by model.sync.collectAsState()
    val unencrypted by model.unencrypted.collectAsState()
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
                            "TumPlanner only keeps the session it gets afterwards.",
                        Icons.Rounded.Key,
                        "Log in with TUM",
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.onPrimaryContainer,
                        Modifier.padding(top = 12.dp),
                    ) { nav.open(Navigator.login(needLogin)) }
                }
            }
            item(key = "sourcesH") { Section("Connections") }
            // Connector links and logins act as passwords and go to the server over this connection.
            if (unencrypted) item(key = "unencrypted") { UnencryptedNotice(Modifier.padding(bottom = 8.dp)) }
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
            item(key = "customizeH") { Section("Customize") }
            item(key = "customize") {
                SegmentedListItem(
                    onClick = { nav.open(Navigator.CUSTOMIZE) },
                    shapes = ListItemDefaults.segmentedShapes(0, 1),
                    colors = groupColors(),
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = { Icon(Icons.Rounded.Tune, null) },
                    supportingContent = { Text("Study timer and breaks, planning, targets, calendar, player, Today, tasks and widgets") },
                    trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                ) { Text("Customize TumPlanner") }
            }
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
internal fun ConfirmDialog(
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
