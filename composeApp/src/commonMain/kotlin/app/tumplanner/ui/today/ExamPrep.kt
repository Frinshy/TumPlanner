@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.shared.model.CourseView
import app.tumplanner.shared.model.EventKind
import app.tumplanner.shared.model.EventView
import app.tumplanner.shared.model.LectureView
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.atRate
import app.tumplanner.ui.components.Group
import app.tumplanner.ui.components.HeroCard
import app.tumplanner.ui.components.groupColors
import app.tumplanner.ui.fmt
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/** One lecture week before an exam, for the revision checklist. */
data class RevisionWeek(
    val monday: LocalDate,
    val sessions: Int,
    val toWatch: Int,
    val minutesLeft: Int,
    val revised: Boolean,
)

/**
 * The weeks with lectures of [course] before [examStart] (sessions or recordings), oldest first, with what is still
 * to watch in each and whether the user ticked it off.
 */
fun revisionWeeks(
    course: CourseView,
    examStart: Long,
    events: List<EventView>,
    recordings: List<LectureView>,
): List<RevisionWeek> {
    fun mondayOf(ms: Long): LocalDate = Fmt.local(ms).date.let { it.minus(it.dayOfWeek.ordinal, DateTimeUnit.DAY) }
    val sessions =
        events
            .filter { it.courseId == course.id && it.source.kind == EventKind.LECTURE && it.source.start < examStart }
            .groupBy { mondayOf(it.source.start) }
    val recs =
        recordings
            .filter { it.courseId == course.id && (it.source.start ?: Long.MAX_VALUE) < examStart }
            .groupBy { mondayOf(it.source.start ?: 0) }
    return (sessions.keys + recs.keys).sorted().map { monday ->
        val open = recs[monday].orEmpty().filter { !it.watched }
        RevisionWeek(
            monday,
            sessions[monday]?.size ?: recs[monday].orEmpty().size,
            open.size,
            open.sumOf { it.remainingMin },
            monday.toEpochDays() in course.revised,
        )
    }
}

/**
 * Shown on the course page while [exam] is less than [EXAM_PREP_DAYS] away: the countdown, what is still to watch
 * before it, and the lecture weeks as a checklist to tick off while revising.
 */
@Composable
fun ExamPrepCard(
    model: AppModel,
    course: CourseView,
    exam: EventView,
    weeks: List<RevisionWeek>,
    rate: Float,
    now: Long,
) {
    val c = MaterialTheme.colorScheme
    val days = daysUntil(now, exam.source.start)
    val toWatch = weeks.sumOf { it.toWatch }
    val minutes = weeks.sumOf { it.minutesLeft }
    val revised = weeks.count { it.revised }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HeroCard(
            c.errorContainer,
            c.onErrorContainer,
            Modifier.padding(top = 8.dp),
            decoration = Icons.Rounded.Quiz,
            shape = MaterialShapes.Burst,
        ) {
            Text("Exam prep", style = MaterialTheme.typography.labelLargeEmphasized)
            Text(
                if (days > 1) "$days days to go" else countdown(days),
                style = MaterialTheme.typography.displaySmallEmphasized,
            )
            Text(
                "${Fmt.dayLong(Fmt.local(exam.source.start).date)}, ${Fmt.time(exam.source.start)}",
                style = MaterialTheme.typography.bodyLarge,
            )
            if (weeks.isNotEmpty()) {
                LinearWavyProgressIndicator(
                    progress = { revised.toFloat() / weeks.size },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    color = c.error,
                    trackColor = c.onErrorContainer.copy(alpha = TRACK_ALPHA),
                )
                Text(
                    listOf(
                        "$revised of ${weeks.size} weeks revised",
                        if (toWatch == 0) {
                            "all recordings watched"
                        } else {
                            val at = atRate(minutes, rate)?.let { " (${Fmt.duration(it)} at ${rate.toDouble().fmt()}×)" }.orEmpty()
                            "$toWatch to watch, ${Fmt.duration(minutes)}$at"
                        },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        Group(weeks) { w, shapes ->
            SegmentedListItem(
                onClick = { model.setRevised(course.id, w.monday.toEpochDays(), !w.revised) },
                shapes = shapes,
                colors = groupColors(),
                verticalAlignment = Alignment.CenterVertically,
                supportingContent = {
                    Text(
                        listOfNotNull(
                            if (w.sessions == 1) "1 lecture" else "${w.sessions} lectures",
                            if (w.toWatch > 0) "${w.toWatch} to watch" else null,
                        ).joinToString(" · "),
                    )
                },
                trailingContent = { Checkbox(checked = w.revised, onCheckedChange = null) },
            ) {
                Text(
                    "Week of ${Fmt.day(w.monday)}",
                    color = if (w.revised) c.onSurfaceVariant else c.onSurface,
                )
            }
        }
    }
}

/** Exam prep shows on the course page from this many days before the exam. */
const val EXAM_PREP_DAYS = 21

private const val TRACK_ALPHA = 0.2f
