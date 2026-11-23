package app.uniplaner.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.data.ConnectorStatus
import app.uniplaner.data.label
import app.uniplaner.shared.model.ConnectorState
import app.uniplaner.shared.model.EventKind
import app.uniplaner.shared.model.EventView
import kotlinx.coroutines.delay
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus

@Composable
fun TodayScreen(
    model: AppModel,
    modifier: Modifier = Modifier,
) {
    val events by model.events.collectAsState()
    val tasks by model.tasks.collectAsState()
    val connectors by model.connectors.collectAsState()
    val lectures by model.lectures.collectAsState()
    val courses by model.courses.collectAsState()
    // Re-render every minute so "starts in 12 min" stays true.
    var now by remember { mutableLongStateOf(Fmt.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(MINUTE)
            now = Fmt.now()
        }
    }
    val today = Fmt.local(now).date
    val dayStart = Fmt.startOf(today)
    val dayEnd = Fmt.startOf(today.plus(1, DateTimeUnit.DAY))
    var open by remember { mutableStateOf<String?>(null) }
    val todays = events.filter { it.visible && it.source.start < dayEnd && it.source.end > dayStart }.sortedBy { it.source.start }
    val deadlines =
        tasks
            .filter { !it.done && it.due != null && it.due!! < now + DEADLINE_WINDOW }
            .sortedForWork()
            .take(MAX_DEADLINES)

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Text(Fmt.day(today), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(16.dp))
        }
        item { ConnectorChips(connectors) }
        item { Section("Today") }
        if (todays.isEmpty()) item { Empty("No lectures or tutorials today.") }
        items(todays, key = { it.id }) { EventCard(it, now) { open = it.id } }
        item { Section("Next deadlines") }
        if (deadlines.isEmpty()) item { Empty("No deadlines in the next 7 days.") }
        items(deadlines, key = { it.id }) { TaskRow(model, it) }
        val backlog = lectures.backlog()
        if (backlog.isNotEmpty()) {
            // Started ones first, most recent first: those are the ones to pick up again.
            val started = backlog.filter { it.source.progress > 0 }.sortedByDescending { it.source.start ?: 0 }
            item { Section("Catch up") }
            item { Empty("Not watched yet: ${backlog.backlogText()}") }
            items((started + backlog.reversed()).distinct().take(MAX_LECTURES), key = { it.id }) { LectureRow(model, it, courses) }
        }
    }
    open?.let { id -> EventDetailsSheet(model, id) { open = null } }
}

@Composable
private fun ConnectorChips(connectors: List<ConnectorStatus>) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        connectors.forEach { c ->
            val (text, bad) =
                when (c.state) {
                    ConnectorState.OK -> "ok" to false
                    ConnectorState.DEGRADED -> "retrying" to true
                    ConnectorState.NEEDS_REAUTH -> "reconnect" to true
                    ConnectorState.NOT_CONNECTED -> "not connected" to false
                    ConnectorState.PENDING -> "confirm token" to true
                }
            AssistChip(
                onClick = {},
                label = { Text("${c.source.label}: $text") },
                colors =
                    if (bad) {
                        AssistChipDefaults.assistChipColors(labelColor = MaterialTheme.colorScheme.error)
                    } else {
                        AssistChipDefaults.assistChipColors()
                    },
            )
        }
    }
}

@Composable
fun Section(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
fun EventCard(
    e: EventView,
    now: Long,
    onClick: (() -> Unit)? = null,
) {
    val s = e.source
    val live = now in s.start until s.end
    Card(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .alpha(if (e.visible) 1f else HIDDEN_ALPHA)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it },
        colors =
            if (live) {
                CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            } else {
                CardDefaults.cardColors()
            },
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val time = if (s.allDay) "All day" else "${Fmt.time(s.start)}–${Fmt.time(s.end)}"
            val status =
                when {
                    live -> "now"
                    s.start > now && s.start - now < SOON -> Fmt.relative(s.start)
                    else -> null
                }
            Text(listOfNotNull(time, s.kind.label, status).joinToString(" · "), style = MaterialTheme.typography.labelLarge)
            Text(s.title, style = MaterialTheme.typography.titleMedium)
            s.location?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

val EventKind.label: String?
    get() =
        when (this) {
            EventKind.LECTURE -> "Lecture"
            EventKind.TUTORIAL -> "Tutorial"
            EventKind.EXAM -> "Exam"
            EventKind.DEADLINE -> "Deadline"
            EventKind.OTHER -> null
        }

private const val MINUTE = 60_000L
private const val SOON = 3 * 60 * MINUTE
private const val DEADLINE_WINDOW = 7 * 24 * 60 * MINUTE
private const val MAX_DEADLINES = 8
private const val MAX_LECTURES = 3
private const val HIDDEN_ALPHA = 0.45f
