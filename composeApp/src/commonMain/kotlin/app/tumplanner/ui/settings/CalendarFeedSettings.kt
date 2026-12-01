@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.ui.components.groupColors
import kotlinx.coroutines.launch

/**
 * A private link to subscribe to in Google, Apple or Outlook calendar: sessions, exams and own events, without
 * what is hidden here. The link is the secret; a new one replaces it.
 */
@Composable
fun CalendarFeedSettings(model: AppModel) {
    var url by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(Unit) {
        url = model.calendarFeed()
        loaded = true
    }

    fun run(block: suspend () -> Unit) {
        busy = true
        scope.launch {
            try {
                block()
            } finally {
                busy = false
            }
        }
    }
    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(0, 1),
        colors = groupColors(),
        supportingContent = {
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Subscribe to your sessions, exams and own events in Google, Apple or Outlook calendar. " +
                        "Updates about every hour. Anyone with the link can read your calendar.",
                )
                val link = url
                if (link != null) {
                    SelectionContainer { Text(link, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        !loaded -> {}
                        link == null ->
                            Button(
                                onClick = { run { url = model.calendarFeed(renew = true) } },
                                enabled = !busy,
                            ) { Text("Create link") }
                        else -> {
                            Button(onClick = { clipboard.setText(AnnotatedString(link)) }) {
                                Icon(Icons.Rounded.ContentCopy, null, Modifier.padding(end = 8.dp))
                                Text("Copy link")
                            }
                            OutlinedButton(onClick = { run { model.calendarFeed(renew = true)?.let { url = it } } }, enabled = !busy) {
                                Text("New link")
                            }
                            TextButton(
                                onClick = { run { if (model.deleteCalendarFeed()) url = null } },
                                enabled = !busy,
                            ) { Text("Turn off") }
                        }
                    }
                }
            }
        },
    ) { Text("Calendar subscription") }
}
