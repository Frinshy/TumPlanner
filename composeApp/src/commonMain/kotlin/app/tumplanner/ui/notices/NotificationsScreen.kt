@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.notices

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.data.Links
import app.tumplanner.data.NoticeKind
import app.tumplanner.data.deviceName
import app.tumplanner.shared.model.NoticeView
import app.tumplanner.shared.model.Notices
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.AppList
import app.tumplanner.ui.components.AppPage
import app.tumplanner.ui.components.Empty
import app.tumplanner.ui.components.Section
import app.tumplanner.ui.components.Tip
import app.tumplanner.ui.components.group
import app.tumplanner.ui.components.groupColors
import app.tumplanner.ui.theme.Dimens

/**
 * Every notification TumPlanner sent in the last [Notices.KEEP_DAYS] days, on all devices, newest first. Opening it
 * marks them read (the bell's count goes away); the ones new since the last look stay marked until the page closes.
 * A tap goes where the notification led.
 */
@Composable
fun NotificationsScreen(
    model: AppModel,
    onBack: () -> Unit,
) {
    val notices by model.notices.collectAsState()
    // New since the last look: marked while the page is open, though they count as read from now on.
    val fresh = remember { notices.filter { !it.read }.map { it.id }.toSet() }
    val unread = notices.count { !it.read }
    LaunchedEffect(unread) { model.markNoticesRead() }
    AppPage(
        "Notifications",
        onBack = onBack,
        subtitle = "The last ${Notices.KEEP_DAYS} days, on all your devices",
        maxWidth = Dimens.readable,
        actions = {
            if (notices.isNotEmpty()) {
                Tip("Clear all") { IconButton(onClick = model::clearNotices) { Icon(Icons.Rounded.ClearAll, "Clear all") } }
            }
        },
    ) { padding ->
        AppList(padding) {
            if (notices.isEmpty()) {
                item(key = "empty") {
                    Empty(
                        "No notifications yet. Deadline reminders, the morning summary and news about recordings, " +
                            "exercises and logins land here, also when this device could not show them.",
                        Icons.Rounded.NotificationsNone,
                        Modifier.padding(top = 48.dp),
                    )
                }
            }
            notices.groupBy { Fmt.local(it.at).date }.forEach { (day, items) ->
                item(key = "h$day") { Section(dayTitle(day)) }
                group(items, { it.id }) { n, shapes ->
                    val c = MaterialTheme.colorScheme
                    SegmentedListItem(
                        // Without a link, a tap only does nothing: the entry is no less there.
                        onClick = { n.link?.let(model::openLink) },
                        shapes = shapes,
                        colors = groupColors(),
                        verticalAlignment = Alignment.CenterVertically,
                        leadingContent = { Icon(icon(n), null, tint = if (n.id in fresh) c.primary else c.onSurfaceVariant) },
                        overlineContent = { Text(listOfNotNull(Fmt.time(n.at), origin(n)).joinToString(" · "), maxLines = 1) },
                        supportingContent =
                            n.text.takeIf { it.isNotEmpty() }?.let { { Text(it, maxLines = 3, overflow = TextOverflow.Ellipsis) } },
                        trailingContent = {
                            if (n.id in fresh) {
                                Box(Modifier.size(10.dp).background(c.primary, CircleShape).semantics { contentDescription = "New" })
                            }
                        },
                    ) { Text(n.title, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
    }
}

/** "Today", "Yesterday", else the date. */
private fun dayTitle(day: kotlinx.datetime.LocalDate): String =
    when (Fmt.today().toEpochDays() - day.toEpochDays()) {
        0L -> "Today"
        1L -> "Yesterday"
        else -> Fmt.dayLong(day)
    }

/** Where it came from, when that is not just this device showing it: "on Pixel 8", "not shown". */
private fun origin(n: NoticeView): String? {
    val others = n.sentOn - deviceName
    return when {
        n.shownOn.isEmpty() -> "not shown" + (others.takeIf { it.isNotEmpty() }?.let { " · from ${it.sorted().joinToString(", ")}" } ?: "")
        n.shownOn == setOf(deviceName) -> null
        else -> "on ${n.shownOn.sorted().joinToString(", ")}"
    }
}

/** What it is about, from where it leads: a task, recordings, a login, the timer, the day. */
private fun icon(n: NoticeView) =
    when {
        n.kind == NoticeKind.DEADLINE.name || n.link?.startsWith(Links.TASK) == true || n.link == Links.TASKS ->
            Icons.AutoMirrored.Rounded.Assignment
        n.kind == NoticeKind.ACCOUNT.name -> Icons.Rounded.Key
        n.link == Links.LECTURES -> Icons.Rounded.OndemandVideo
        n.link == Links.TIMER -> Icons.Rounded.Timer
        n.link == Links.CALENDAR -> Icons.Rounded.Today
        else -> Icons.Rounded.Notifications
    }
