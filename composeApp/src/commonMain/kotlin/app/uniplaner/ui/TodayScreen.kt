@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.data.ConnectorStatus
import app.uniplaner.data.label
import app.uniplaner.shared.model.ConnectorState
import app.uniplaner.shared.model.EventKind
import app.uniplaner.shared.model.EventView
import app.uniplaner.shared.model.navigaTumUrl
import app.uniplaner.shared.model.rooms
import app.uniplaner.ui.theme.colors
import kotlinx.coroutines.delay
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus

/** The day at a glance: what is on now or next, the rest of the day, deadlines close by, recordings to catch up on. */
@Composable
fun TodayScreen(model: AppModel) {
    val events by model.events.collectAsState()
    val tasks by model.tasks.collectAsState()
    val connectors by model.connectors.collectAsState()
    val lectures by model.lectures.collectAsState()
    val courses by model.courses.collectAsState()
    val sync by model.sync.collectAsState()
    val nav = LocalNavigator.current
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
    val visible = events.filter { it.visible }.sortedBy { it.source.start }
    val todays = visible.filter { it.source.start < dayEnd && it.source.end > dayStart }
    val current = visible.firstOrNull { !it.source.allDay && now in it.source.start until it.source.end }
    val next = visible.firstOrNull { !it.source.allDay && it.source.start > now && it.source.start - now < NEXT_WINDOW }
    val deadlines =
        tasks
            .filter { !it.done && it.due != null && it.due!! < now + DEADLINE_WINDOW }
            .sortedForWork()
            .take(MAX_DEADLINES)
    val problems = connectors.filter { it.state.needsAttention() }
    val nothingConnected = connectors.isNotEmpty() && connectors.all { it.state == ConnectorState.NOT_CONNECTED }

    AppPage(
        title = greeting(now),
        subtitle = listOfNotNull(Fmt.dayLong(today), syncLine(sync)).joinToString(" · "),
        actions = { CommonActions(model) },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = sync.running,
            onRefresh = model::requestSync,
            modifier = Modifier.padding(top = padding.calculateTopPadding()),
        ) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = padding.calculateBottomPadding()),
            ) {
                if (nothingConnected) {
                    item(key = "setup") {
                        Banner(
                            "Connect your TUM accounts",
                            "Timetable, Moodle deadlines, Artemis exercises and TUM Live recordings, all in one place.",
                            Icons.Rounded.Link,
                            "Connect",
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.onPrimaryContainer,
                        ) { nav.open(Navigator.SETTINGS) }
                    }
                } else if (problems.isNotEmpty()) {
                    item(key = "problems") { ProblemBanner(problems) { nav.open(Navigator.SETTINGS) } }
                }
                (current ?: next)?.let { e ->
                    item(key = "hero") { NowCard(e, live = e == current, now) { open = e.id } }
                }
                item(key = "schedule") { Section("Schedule") }
                if (todays.isEmpty()) {
                    item(key = "free") { Empty("Nothing scheduled today.", Icons.Rounded.WbSunny) }
                }
                items(todays, key = { "t" + it.id }) { e ->
                    EventCard(e, now, Modifier.animateItem()) { open = e.id }
                }
                item(key = "due") { Section("Due soon") }
                if (deadlines.isEmpty()) item(key = "nodue") { Empty("No deadlines in the next 7 days.") }
                group(deadlines, { "d" + it.id }) { t, shapes -> TaskRow(model, t, shapes) }
                val backlog = lectures.backlog()
                if (backlog.isNotEmpty()) {
                    // Started ones first, most recent first: those are the ones to pick up again.
                    val started = backlog.filter { it.progress > 0 }.sortedByDescending { it.source.start ?: 0 }
                    val pick = (started + backlog.reversed()).distinct().take(MAX_LECTURES)
                    item(key = "catchup") { Section("Catch up · ${backlog.backlogText()}") }
                    group(pick, { "l" + it.id }) { l, shapes -> LectureRow(model, l, courses, shapes) }
                }
            }
        }
    }
    open?.let { id -> EventDetailsSheet(model, id) { open = null } }
}

private fun greeting(now: Long): String =
    when (Fmt.local(now).hour) {
        in 0 until MORNING -> "Good night"
        in MORNING until NOON -> "Good morning"
        in NOON until EVENING -> "Good afternoon"
        else -> "Good evening"
    }

/** The session running now (filled, strong) or the next one (tonal), with its room and a map link. */
@Composable
private fun NowCard(
    e: EventView,
    live: Boolean,
    now: Long,
    onClick: () -> Unit,
) {
    val s = e.source
    val c = MaterialTheme.colorScheme
    val container = if (live) c.primary else c.primaryContainer
    val content = if (live) c.onPrimary else c.onPrimaryContainer
    val uri = LocalUriHandler.current
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        color = container,
        contentColor = content,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Box {
            ShapeIcon(
                Icons.Rounded.AccessTime,
                MaterialShapes.Cookie12Sided,
                content.copy(alpha = DECOR_ALPHA),
                Color.Transparent,
                Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 12.dp),
                size = 96.dp,
                rotation = DECOR_ROTATION,
            )
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val label =
                    if (live) {
                        "Now · ends ${Fmt.relative(s.end)}"
                    } else {
                        "Next · ${if (s.start - now < SOON) Fmt.relative(s.start) else Fmt.dueText(s.start)}"
                    }
                Text(listOfNotNull(label, s.kind.label).joinToString(" · "), style = MaterialTheme.typography.labelLarge)
                Text(s.title, style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                InfoLine(Icons.Rounded.AccessTime, "${Fmt.time(s.start)}–${Fmt.time(s.end)}")
                val room = s.rooms().firstOrNull()
                room?.let { (name, _) -> InfoLine(Icons.Rounded.LocationOn, name) }
                room?.second?.let { code ->
                    if (live) {
                        FilledTonalButton(onClick = { uri.openUri(navigaTumUrl(code)) }) { Text("Show on map") }
                    } else {
                        Button(
                            onClick = { uri.openUri(navigaTumUrl(code)) },
                            colors = ButtonDefaults.buttonColors(containerColor = content, contentColor = container),
                        ) { Text("Show on map") }
                    }
                }
            }
        }
    }
}

@Composable
internal fun InfoLine(
    icon: ImageVector,
    text: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(18.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Sources that stopped working, in one place, with the way to fix them. */
@Composable
private fun ProblemBanner(
    problems: List<ConnectorStatus>,
    onFix: () -> Unit,
) {
    val names = problems.joinToString(", ") { it.source.label }
    val text =
        if (problems.any { it.state == ConnectorState.NEEDS_REAUTH }) {
            "$names need${if (problems.size == 1) "s" else ""} a new login. Until then their data does not update."
        } else {
            "$names ${if (problems.size == 1) "is" else "are"} having trouble. UniPlaner keeps retrying."
        }
    Banner(
        "Check your connections",
        text,
        Icons.Rounded.CloudOff,
        "Fix",
        MaterialTheme.colorScheme.errorContainer,
        MaterialTheme.colorScheme.onErrorContainer,
        onFix,
    )
}

@Composable
private fun Banner(
    title: String,
    text: String,
    icon: ImageVector,
    action: String,
    container: Color,
    content: Color,
    onAction: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = container,
        contentColor = content,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ShapeIcon(icon, MaterialShapes.Cookie9Sided, content, container)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(text, style = MaterialTheme.typography.bodyMedium)
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(containerColor = content, contentColor = container),
                    modifier = Modifier.padding(top = 4.dp),
                ) { Text(action) }
            }
        }
    }
}

/**
 * One session as a timeline row: times on the left, a bar in the colour of its kind, then title and room.
 * Past sessions fade, the running one is highlighted.
 */
@Composable
fun EventCard(
    e: EventView,
    now: Long,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val s = e.source
    val live = now in s.start until s.end
    val past = s.end <= now
    val kind = s.kind.colors()
    val c = MaterialTheme.colorScheme
    val body: @Composable () -> Unit = {
        Row(Modifier.height(IntrinsicSize.Min).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.width(TIME_COLUMN), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (s.allDay) {
                    Text("All day", style = MaterialTheme.typography.labelLarge)
                } else {
                    Text(Fmt.time(s.start), style = MaterialTheme.typography.titleSmall)
                    Text(Fmt.time(s.end), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                }
            }
            Box(
                Modifier
                    .width(BAR)
                    .fillMaxHeight()
                    .padding(vertical = 2.dp)
                    .background(
                        if (live) {
                            c.primary
                        } else if (s.kind == EventKind.OTHER) {
                            c.outline
                        } else {
                            kind.container
                        },
                        RoundedCornerShape(BAR),
                    ),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val status =
                    if (live) {
                        "now"
                    } else if (s.start > now && s.start - now < SOON) {
                        Fmt.relative(s.start)
                    } else {
                        null
                    }
                listOfNotNull(s.kind.label, status).takeIf { it.isNotEmpty() }?.let {
                    Text(
                        it.joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (live) c.primary else c.onSurfaceVariant,
                    )
                }
                Text(s.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                s.location?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    val m =
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .alpha(
                if (!e.visible) {
                    HIDDEN_ALPHA
                } else if (past) {
                    PAST_ALPHA
                } else {
                    1f
                },
            )
    val color = if (live) c.primaryContainer.copy(alpha = LIVE_TINT) else c.surfaceContainerLow
    if (onClick != null) {
        Surface(onClick = onClick, shape = MaterialTheme.shapes.large, color = color, modifier = m) { body() }
    } else {
        Surface(shape = MaterialTheme.shapes.large, color = color, modifier = m) { body() }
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
private const val NEXT_WINDOW = 18 * 60 * MINUTE
private const val DEADLINE_WINDOW = 7 * 24 * 60 * MINUTE
private const val MAX_DEADLINES = 8
private const val MAX_LECTURES = 3
private const val HIDDEN_ALPHA = 0.45f
private const val PAST_ALPHA = 0.55f
private const val LIVE_TINT = 0.6f
private const val DECOR_ALPHA = 0.12f
private const val DECOR_ROTATION = 12f
private const val MORNING = 5
private const val NOON = 12
private const val EVENING = 18
private val TIME_COLUMN = 44.dp
private val BAR = 4.dp
