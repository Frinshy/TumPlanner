@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.shared.model.ArtemisProgress
import app.uniplaner.shared.model.CourseView
import app.uniplaner.shared.model.DegreeProgress
import app.uniplaner.shared.model.EventView
import app.uniplaner.shared.model.LectureView
import app.uniplaner.shared.model.TaskView

/** The course hub: degree progress as the hero, then a card per course with what is next, open and unwatched. */
@Composable
fun CoursesScreen(model: AppModel) {
    val courses by model.courses.collectAsState()
    val events by model.events.collectAsState()
    val tasks by model.tasks.collectAsState()
    val lectures by model.lectures.collectAsState()
    val grades by model.grades.collectAsState()
    val sync by model.sync.collectAsState()
    val nav = LocalNavigator.current
    val now = Fmt.now()
    // Hiding a course only takes it out of the calendar; its own page still lists the sessions.
    val upcoming = events.filter { !it.hidden && !it.seriesHidden && it.source.end > now }.sortedBy { it.source.start }
    val openTasks = tasks.filter { !it.done }
    AppPage(
        "Courses",
        subtitle = syncLine(sync) ?: "${courses.size} this semester",
        maxWidth = null,
        onRefresh = model::requestSync,
        refreshing = sync.running,
        actions = { CommonActions(model) },
    ) { padding ->
        LazyVerticalGrid(
            GridCells.Adaptive(CARD_MIN),
            Modifier.fillMaxSize(),
            contentPadding = padding,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "degree", span = { GridItemSpan(maxLineSpan) }) {
                DegreeHero(DegreeProgress.of(grades), Modifier.padding(top = 8.dp, bottom = 12.dp)) { nav.open(Navigator.PROGRESS) }
            }
            if (courses.isEmpty()) {
                item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                    Empty("No courses yet. Connect TUMonline to get them.", Icons.Rounded.School)
                }
            }
            items(courses, key = { it.id }) { c ->
                CourseCard(
                    c,
                    upcoming.firstOrNull { it.courseId == c.id },
                    openTasks.filter { it.courseId == c.id },
                    lectures.filter { it.courseId == c.id }.backlog(),
                    ArtemisProgress.of(tasks.filter { it.courseId == c.id }, now),
                    Modifier.animateItem(),
                ) { nav.open(Navigator.course(c.id)) }
            }
            val unassigned = openTasks.count { it.courseId == null }
            if (unassigned > 0) {
                item(key = "unassigned", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        "$unassigned open task(s) have no course. Open a task to pick one.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
        }
    }
}

/** ECTS towards the degree on a wavy ring; opens the progress page. */
@Composable
private fun DegreeHero(
    d: DegreeProgress,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val share = (d.passedEcts / d.target).toFloat().coerceIn(0f, 1f)
    val c = MaterialTheme.colorScheme
    HeroCard(c.tertiaryContainer, c.onTertiaryContainer, modifier, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Box(contentAlignment = Alignment.Center) {
                CircularWavyProgressIndicator(
                    progress = { share },
                    modifier = Modifier.size(96.dp),
                    color = c.tertiary,
                    trackColor = c.onTertiaryContainer.copy(alpha = TRACK_ALPHA),
                )
                Text("${(share * PERCENT).toInt()} %", style = MaterialTheme.typography.titleLargeEmphasized)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Degree progress", style = MaterialTheme.typography.labelLargeEmphasized)
                Text("${d.passedEcts.fmt()} of ${d.target.fmt()} ECTS", style = MaterialTheme.typography.headlineMediumEmphasized)
                val parts =
                    listOfNotNull(
                        d.average?.let { "Ø ${it.fmt(2)}" },
                        d.plannedEcts.takeIf { it > 0 }?.let { "${it.fmt()} ECTS running" },
                    )
                Text(parts.joinToString(" · ").ifEmpty { "Add your modules to track grades" }, style = MaterialTheme.typography.bodyLarge)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Open progress")
        }
    }
}

@Composable
private fun CourseCard(
    c: CourseView,
    next: EventView?,
    open: List<TaskView>,
    backlog: List<LectureView>,
    points: ArtemisProgress?,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                CourseMark(c.id, c.short, size = 52.dp)
                Column(Modifier.weight(1f)) {
                    Text(c.title, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val sub = listOfNotNull(c.code, "hidden in calendar".takeIf { c.hidden }).joinToString(" · ")
                    if (sub.isNotEmpty()) {
                        Text(sub, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            next?.let { e ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(
                        listOfNotNull(Fmt.dueText(e.source.start), e.source.kind.label).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            val pills =
                listOfNotNull(
                    open.size.takeIf { it > 0 }?.let { "$it open task${if (it == 1) "" else "s"}" },
                    backlog.size.takeIf { it > 0 }?.let { "$it to watch" },
                )
            if (pills.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    pills.forEach { Tag(it) }
                }
            }
            points?.takeIf { it.reachable > 0 }?.let { p ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Artemis ${p.earned.fmt()} / ${p.reachable.fmt()} points",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LinearWavyProgressIndicator(progress = { p.share }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

private val CARD_MIN = 320.dp
private const val PERCENT = 100
private const val TRACK_ALPHA = 0.2f
