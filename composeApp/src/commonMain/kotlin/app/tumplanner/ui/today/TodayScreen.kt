@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.data.ConnectorStatus
import app.tumplanner.data.label
import app.tumplanner.shared.model.ConnectorState
import app.tumplanner.shared.model.CourseView
import app.tumplanner.shared.model.EventView
import app.tumplanner.shared.model.LectureView
import app.tumplanner.shared.model.TodayPrefs
import app.tumplanner.shared.model.dueWithin
import app.tumplanner.shared.model.navigaTumUrl
import app.tumplanner.shared.model.rooms
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.backlog
import app.tumplanner.ui.backlogText
import app.tumplanner.ui.catchUpPace
import app.tumplanner.ui.components.AppList
import app.tumplanner.ui.components.AppPage
import app.tumplanner.ui.components.Banner
import app.tumplanner.ui.components.ColumnScrollbar
import app.tumplanner.ui.components.Empty
import app.tumplanner.ui.components.EventRow
import app.tumplanner.ui.components.Group
import app.tumplanner.ui.components.HeroCard
import app.tumplanner.ui.components.InfoLine
import app.tumplanner.ui.components.LocalWindowClass
import app.tumplanner.ui.components.Section
import app.tumplanner.ui.components.SeeAll
import app.tumplanner.ui.components.StatTile
import app.tumplanner.ui.components.TaskRow
import app.tumplanner.ui.components.Tip
import app.tumplanner.ui.components.group
import app.tumplanner.ui.continueWatching
import app.tumplanner.ui.isMandatory
import app.tumplanner.ui.label
import app.tumplanner.ui.lectures.LectureCard
import app.tumplanner.ui.lectures.LectureCarousel
import app.tumplanner.ui.needsAttention
import app.tumplanner.ui.numbers
import app.tumplanner.ui.recordingsFor
import app.tumplanner.ui.shell.CommonActions
import app.tumplanner.ui.shell.Dest
import app.tumplanner.ui.shell.Detail
import app.tumplanner.ui.shell.LocalDetails
import app.tumplanner.ui.shell.LocalNavigator
import app.tumplanner.ui.shell.Navigator
import app.tumplanner.ui.shell.TaskTab
import app.tumplanner.ui.sortedForWork
import app.tumplanner.ui.syncLine
import app.tumplanner.ui.theme.Dimens
import kotlinx.coroutines.delay
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus

/**
 * The day at a glance: what is on now or next as the hero, three numbers that lead to the other tabs, the rest of
 * the day, deadlines close by, and recordings to pick up again. One column on phones, two on wide panes.
 */
@Composable
fun TodayScreen(model: AppModel) {
    val events by model.events.collectAsState()
    val tasks by model.tasks.collectAsState()
    val connectors by model.connectors.collectAsState()
    val lectures by model.lectures.collectAsState()
    val courses by model.courses.collectAsState()
    val sync by model.sync.collectAsState()
    val rate by model.rate.collectAsState()
    val prefs by model.prefs.collectAsState()
    val tp = prefs.today
    val nav = LocalNavigator.current
    val details = LocalDetails.current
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
    val visible = events.filter { it.visible }.sortedBy { it.source.start }
    val todays = visible.filter { it.source.start < dayEnd && it.source.end > dayStart }
    val current = visible.firstOrNull { !it.source.allDay && now in it.source.start until it.source.end }
    val next = visible.firstOrNull { !it.source.allDay && it.source.start > now }
    val week = tasks.filter { it.dueWithin(now, tp.deadlineDays * DAY) }.sortedForWork()
    // The "Due soon" list can be narrowed to mandatory tasks only.
    var mandatoryOnly by rememberSaveable { mutableStateOf(false) }
    val dueShown = if (mandatoryOnly) week.filter { it.isMandatory(courses) } else week
    val deadlines = dueShown.take(tp.maxDeadlines)
    val noDue =
        if (mandatoryOnly) {
            if (tp.deadlineDays == 1) "No mandatory deadlines in the next day." else "No mandatory deadlines in the next ${tp.deadlineDays} days."
        } else if (tp.deadlineDays == 1) {
            "No deadlines in the next day."
        } else {
            "No deadlines in the next ${tp.deadlineDays} days."
        }
    val problems = connectors.filter { it.state.needsAttention() }
    val nothingConnected = connectors.isNotEmpty() && connectors.all { it.state == ConnectorState.NOT_CONNECTED }
    val backlog = lectures.backlog()
    val resume = lectures.continueWatching()

    val hero = (current ?: next).takeIf { tp.shows(TodayPrefs.NOW) }
    val numbers = remember(lectures) { lectures.numbers() }
    val recordings = remember(lectures, todays) { lectures.recordingsFor(todays) }
    // Started ones first, then the oldest not watched: the next few to catch up on.
    val catchUp = (resume + backlog).distinct().takeIf { tp.shows(TodayPrefs.CATCH_UP) }.orEmpty()
    val exams =
        events
            .upcomingExams(now, tp.examDays)
            .take(tp.maxExams)
            .takeIf { tp.shows(TodayPrefs.EXAMS) }
            .orEmpty()
    val showSchedule = tp.shows(TodayPrefs.SCHEDULE)
    val showDue = tp.shows(TodayPrefs.DEADLINES)
    val showCatchUp = tp.shows(TodayPrefs.CATCH_UP)
    val wide = LocalWindowClass.current.twoPane

    val banner: @Composable () -> Unit = {
        if (nothingConnected) {
            Banner(
                "Connect your TUM accounts",
                "Timetable, Moodle deadlines, Artemis exercises and TUM Live recordings, all in one place.",
                Icons.Rounded.Link,
                "Connect",
                MaterialTheme.colorScheme.primaryContainer,
                MaterialTheme.colorScheme.onPrimaryContainer,
                Modifier.padding(bottom = 12.dp),
            ) { nav.open(Navigator.SETTINGS) }
        } else if (problems.isNotEmpty()) {
            ProblemBanner(problems) { nav.open(Navigator.SETTINGS) }
        }
    }
    val stats: @Composable (Modifier, Boolean) -> Unit = { m, horizontal ->
        val overdue = week.any { (it.due ?: Long.MAX_VALUE) < now }
        val c = MaterialTheme.colorScheme
        StatTile("${todays.size}", "today", m, Icons.Rounded.Event, horizontal = horizontal) { nav.select(Dest.CALENDAR) }
        StatTile(
            "${week.size}",
            "due soon",
            m,
            Icons.AutoMirrored.Rounded.Assignment,
            if (overdue) c.error else c.primary,
            horizontal,
        ) { nav.select(Dest.TASKS, TaskTab.TODO) }
        StatTile("${backlog.size}", "to watch", m, Icons.Rounded.OndemandVideo, horizontal = horizontal) { nav.lectures(null) }
    }
    val scheduleHeader: @Composable () -> Unit = {
        Section("Schedule", count = todays.size.takeIf { it > 0 }, action = { SeeAll("Calendar") { nav.select(Dest.CALENDAR) } })
    }
    val dueHeader: @Composable () -> Unit = {
        Section(
            "Due soon",
            count = dueShown.size.takeIf { it > 0 },
            action = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tip(if (mandatoryOnly) "Show all deadlines" else "Mandatory only") {
                        IconToggleButton(checked = mandatoryOnly, onCheckedChange = { mandatoryOnly = it }) {
                            Icon(Icons.Rounded.PriorityHigh, "Mandatory only")
                        }
                    }
                    SeeAll("All tasks") { nav.select(Dest.TASKS, TaskTab.TODO) }
                }
            },
        )
    }
    val catchUpHeader: @Composable () -> Unit = {
        Column {
            Section("Catch up", count = backlog.size, action = { SeeAll("All lectures") { nav.lectures(null) } })
            if (backlog.isNotEmpty()) {
                Text(
                    listOfNotNull(backlog.backlogText(rate), backlog.catchUpPace(today)).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
                )
            }
        }
    }
    val examsHeader: @Composable () -> Unit = {
        Section("Exams", count = exams.size, action = { SeeAll("Calendar") { nav.select(Dest.CALENDAR) } })
    }

    AppPage(
        title = greeting(now),
        subtitle = listOfNotNull(Fmt.dayLong(today), syncLine(sync)).joinToString(" · "),
        maxWidth = if (wide) null else Dimens.readable,
        actions = { CommonActions(model) },
    ) { padding ->
        if (wide) {
            // A dashboard across the whole pane: the hero beside the numbers, then the day, the work and the
            // recordings as columns.
            val scroll = rememberScrollState()
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(padding)) {
                    banner()
                    if (tp.shows(TodayPrefs.NOW) || tp.shows(TodayPrefs.STATS)) {
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Dimens.gap)) {
                            if (hero != null) {
                                NowCard(hero, live = hero == current, now, Modifier.weight(HERO_WEIGHT).fillMaxHeight()) {
                                    details.open(Detail.Event(hero.id))
                                }
                            } else if (tp.shows(TodayPrefs.NOW)) {
                                FreeCard(Modifier.weight(HERO_WEIGHT).fillMaxHeight())
                            }
                            if (tp.shows(TodayPrefs.STATS)) {
                                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(Dimens.gap)) {
                                    stats(Modifier.fillMaxWidth().weight(1f), true)
                                }
                            }
                        }
                    }
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val three = maxWidth >= THREE_COLUMNS
                        // The sections in the user's order, filled into the columns left to right.
                        val sections =
                            tp.order.filter {
                                when (it) {
                                    TodayPrefs.EXAMS -> exams.isNotEmpty()
                                    TodayPrefs.SCHEDULE -> showSchedule
                                    TodayPrefs.DEADLINES -> showDue
                                    TodayPrefs.CATCH_UP -> showCatchUp && (three || catchUp.isNotEmpty())
                                    else -> false
                                }
                            }
                        val columns = if (three) 3 else 2
                        Row(horizontalArrangement = Arrangement.spacedBy(COLUMN_GAP)) {
                            for (col in 0 until columns) {
                                Column(Modifier.weight(1f)) {
                                    sections.filterIndexed { i, _ -> i * columns / sections.size.coerceAtLeast(1) == col }.forEach { key ->
                                        when (key) {
                                            TodayPrefs.EXAMS -> {
                                                examsHeader()
                                                Group(exams) { e, shapes -> ExamRow(e, now, courses, shapes) }
                                            }
                                            TodayPrefs.SCHEDULE -> {
                                                scheduleHeader()
                                                if (todays.isEmpty()) Empty("Nothing scheduled today.", Icons.Rounded.WbSunny)
                                                Group(todays) { e, shapes ->
                                                    EventRow(e, now, shapes, recording = recordings[e.id], onWatch = model::openPlayer)
                                                }
                                            }
                                            TodayPrefs.DEADLINES -> {
                                                dueHeader()
                                                if (deadlines.isEmpty()) Empty(noDue, Icons.Rounded.DoneAll)
                                                Group(deadlines) { t, shapes -> TaskRow(model, t, shapes, now) }
                                            }
                                            TodayPrefs.CATCH_UP -> {
                                                catchUpHeader()
                                                if (catchUp.isEmpty()) Empty("All recordings watched.", Icons.Rounded.OndemandVideo)
                                                CardColumns(
                                                    model,
                                                    catchUp.take(if (three) MAX_CARDS_THREE else MAX_CARDS_TWO),
                                                    courses,
                                                    numbers,
                                                    2,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                ColumnScrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(4.dp))
            }
        } else {
            AppList(padding) {
                item(key = "banner") { banner() }
                // The sections in the user's order.
                for (key in tp.order) {
                    when (key) {
                        TodayPrefs.NOW ->
                            hero?.let { e ->
                                item(key = "hero") {
                                    NowCard(e, live = e == current, now, Modifier.padding(top = 8.dp)) { details.open(Detail.Event(e.id)) }
                                }
                            }
                        TodayPrefs.STATS ->
                            if (tp.shows(TodayPrefs.STATS)) {
                                item(key = "stats") {
                                    Row(
                                        Modifier.fillMaxWidth().padding(top = Dimens.gap),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        stats(Modifier.weight(1f), false)
                                    }
                                }
                            }
                        TodayPrefs.EXAMS ->
                            if (exams.isNotEmpty()) {
                                item(key = "exams") { examsHeader() }
                                group(exams, { "x" + it.id }) { e, shapes -> ExamRow(e, now, courses, shapes) }
                            }
                        TodayPrefs.SCHEDULE ->
                            if (showSchedule) {
                                item(key = "schedule") { scheduleHeader() }
                                if (todays.isEmpty()) item(key = "free") { Empty("Nothing scheduled today.", Icons.Rounded.WbSunny) }
                                group(todays, { "t" + it.id }) { e, shapes ->
                                    EventRow(e, now, shapes, recording = recordings[e.id], onWatch = model::openPlayer)
                                }
                            }
                        TodayPrefs.DEADLINES ->
                            if (showDue) {
                                item(key = "due") { dueHeader() }
                                if (deadlines.isEmpty()) item(key = "nodue") { Empty(noDue, Icons.Rounded.DoneAll) }
                                group(deadlines, { "d" + it.id }) { t, shapes -> TaskRow(model, t, shapes, now) }
                            }
                        TodayPrefs.CATCH_UP ->
                            if (catchUp.isNotEmpty()) {
                                item(key = "catchup") { catchUpHeader() }
                                item(key = "carousel") { LectureCarousel(model, catchUp.take(MAX_CAROUSEL), courses, numbers) }
                            }
                    }
                }
            }
        }
    }
}

/** [lectures] as cards, [perRow] side by side. */
@Composable
private fun CardColumns(
    model: AppModel,
    lectures: List<LectureView>,
    courses: List<CourseView>,
    numbers: Map<String, Int>,
    perRow: Int,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Dimens.gap)) {
        lectures.chunked(perRow).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.gap)) {
                row.forEach { l -> LectureCard(model, l, courses.firstOrNull { it.id == l.courseId }, numbers[l.id], Modifier.weight(1f)) }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Nothing coming up: the hero spot stays, calm. */
@Composable
private fun FreeCard(modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    HeroCard(c.secondaryContainer, c.onSecondaryContainer, modifier, decoration = Icons.Rounded.WbSunny, shape = MaterialShapes.Sunny) {
        Text("Free", style = MaterialTheme.typography.labelLargeEmphasized)
        Text("Nothing else scheduled", style = MaterialTheme.typography.headlineMediumEmphasized)
    }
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
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val s = e.source
    val c = MaterialTheme.colorScheme
    val container = if (live) c.primary else c.primaryContainer
    val content = if (live) c.onPrimary else c.onPrimaryContainer
    val uri = LocalUriHandler.current
    HeroCard(
        container,
        content,
        modifier,
        decoration = if (live) Icons.Rounded.Schedule else Icons.Rounded.AccessTime,
        shape = if (live) MaterialShapes.SoftBurst else MaterialShapes.Cookie12Sided,
        onClick = onClick,
    ) {
        val label =
            when {
                live -> "Now · ends ${Fmt.relative(s.end)}"
                s.start - now < SOON -> "Next · ${Fmt.relative(s.start)}"
                // Not today: the day leads, so "Next" never reads as "later today".
                daysUntil(now, s.start) > 0 -> Fmt.dueText(s.start).replaceFirstChar { it.uppercase() }
                else -> "Next · ${Fmt.dueText(s.start)}"
            }
        Text(listOfNotNull(label, s.kind.label).joinToString(" · "), style = MaterialTheme.typography.labelLargeEmphasized)
        Text(
            s.title,
            style = MaterialTheme.typography.headlineMediumEmphasized,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (live && s.end > s.start) {
            // How far through the session we are; the wave keeps moving while it runs.
            LinearWavyProgressIndicator(
                progress = { ((now - s.start).toFloat() / (s.end - s.start)).coerceIn(0f, 1f) },
                color = content,
                trackColor = content.copy(alpha = TRACK_ALPHA),
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            )
        } else {
            Spacer(Modifier.height(4.dp))
        }
        InfoLine(Icons.Rounded.AccessTime, "${Fmt.time(s.start)}–${Fmt.time(s.end)}")
        val room = s.rooms().firstOrNull()
        room?.let { (name, _) -> InfoLine(Icons.Rounded.LocationOn, name) }
        room?.second?.let { code ->
            FlowRow(Modifier.padding(top = 8.dp)) {
                Button(
                    onClick = { uri.openUri(navigaTumUrl(code)) },
                    colors = ButtonDefaults.buttonColors(containerColor = content, contentColor = container),
                ) {
                    Icon(Icons.Rounded.Map, null, Modifier.padding(end = 8.dp))
                    Text("Show on map")
                }
            }
        }
    }
}

/** Sources that stopped working, in one place, with the way to fix them. */
@Composable
private fun ProblemBanner(
    problems: List<ConnectorStatus>,
    onFix: () -> Unit,
) {
    // One sentence per kind of problem, so each source is described by what is actually wrong with it.
    fun names(state: ConnectorState) = problems.filter { it.state == state }.map { it.source.label }
    val reauth = names(ConnectorState.NEEDS_REAUTH)
    val pending = names(ConnectorState.PENDING)
    val degraded = names(ConnectorState.DEGRADED)
    val text =
        listOfNotNull(
            reauth.takeIf { it.isNotEmpty() }?.let {
                val one = it.size == 1
                "${it.joinToString(
                    ", ",
                )} need${if (one) "s" else ""} a new login; until then ${if (one) "its" else "their"} data does not update."
            },
            pending.takeIf { it.isNotEmpty() }?.let { "${it.joinToString(", ")}: confirm the token to finish connecting." },
            degraded.takeIf { it.isNotEmpty() }?.let {
                "${it.joinToString(", ")} ${if (it.size == 1) "is" else "are"} having trouble; TumPlanner keeps retrying."
            },
        ).joinToString(" ")
    Banner(
        "Check your connections",
        text,
        Icons.Rounded.CloudOff,
        "Fix",
        MaterialTheme.colorScheme.errorContainer,
        MaterialTheme.colorScheme.onErrorContainer,
        Modifier.padding(bottom = 12.dp),
        onFix,
    )
}

private const val MINUTE = 60_000L
private const val SOON = 3 * 60 * MINUTE
private const val DAY = 24 * 60 * MINUTE
private const val TRACK_ALPHA = 0.3f
private const val MAX_CAROUSEL = 8
private const val MAX_CARDS_TWO = 4
private const val MAX_CARDS_THREE = 6
private const val HERO_WEIGHT = 2f
private const val MORNING = 5
private const val NOON = 12
private const val EVENING = 18
private val THREE_COLUMNS = 1100.dp
private val COLUMN_GAP = 24.dp
