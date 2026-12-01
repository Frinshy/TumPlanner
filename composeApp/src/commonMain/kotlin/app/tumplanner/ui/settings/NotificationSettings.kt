@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.data.DigestPart
import app.tumplanner.data.NotifyAccess
import app.tumplanner.data.NotifySettings
import app.tumplanner.shared.model.Reminders
import app.tumplanner.ui.components.Banner
import app.tumplanner.ui.components.ReminderChips
import app.tumplanner.ui.components.SwitchRow
import app.tumplanner.ui.components.TimeButton
import app.tumplanner.ui.components.groupColors
import app.tumplanner.ui.components.rememberHaptics
import kotlinx.coroutines.delay

/**
 * Per device: deadline reminders at the chosen times before, and news (recordings, exercises, logins to renew).
 * Above them, while notifications cannot reach the user, what to do about it.
 */
@Composable
internal fun NotificationSettings(model: AppModel) {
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
                    "So TumPlanner can remind you of deadlines and tell you about new recordings.",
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
                        "TumPlanner may not show notifications. Turn them on in the system settings."
                    } else {
                        "This browser blocks TumPlanner's notifications. Allow them in the site settings (the icon left of the address)."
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
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            DigestPart.entries.forEach { part ->
                                val on = part in settings.digestParts
                                FilterChip(
                                    selected = on,
                                    // One part at least: an empty summary would never come.
                                    enabled = !on || settings.digestParts.size > 1,
                                    onClick = {
                                        model.setNotify(
                                            settings.copy(
                                                digestParts =
                                                    if (on) {
                                                        settings.digestParts - part
                                                    } else {
                                                        settings.digestParts +
                                                            part
                                                    },
                                            ),
                                        )
                                    },
                                    label = { Text(part.label) },
                                )
                            }
                        }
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
                    // The last one stays: no reminder times means the switch is off.
                    ReminderChips(chosen, { onChange(settings.copy(offsets = it)) }, keepOne = true, Modifier.padding(top = 8.dp))
                }
            }
        },
        trailingContent = { Switch(checked = settings.deadlines, onCheckedChange = null) },
        modifier = Modifier.semantics { stateDescription = if (settings.deadlines) "On" else "Off" },
    ) { Text("Deadline reminders") }
}

private const val NOTIFY_ROWS = 5

private const val ACCESS_POLL_MS = 1_000L
