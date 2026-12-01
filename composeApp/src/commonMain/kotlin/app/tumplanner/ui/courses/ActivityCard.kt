package app.tumplanner.ui.courses

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.tumplanner.shared.model.Activity
import app.tumplanner.shared.model.DayActivity
import app.tumplanner.shared.model.StudyView
import app.tumplanner.shared.model.TaskView
import app.tumplanner.ui.Fmt
import kotlinx.datetime.LocalDate

/** Activity by epoch day from tasks ticked off, recordings finished ([watchedDays]) and study sessions. */
fun activityByDay(
    tasks: List<TaskView>,
    watchedDays: Map<Long, Int>,
    studies: List<StudyView>,
): Map<Long, DayActivity> =
    Activity.byDay(
        tasks.mapNotNull { it.doneAt }.map { Fmt.local(it).date.toEpochDays() },
        watchedDays,
        studies.groupBy { Fmt.local(it.start).date.toEpochDays() }.mapValues { (_, s) -> s.sumOf { it.minutes } },
    )

/**
 * The last [WEEKS] weeks as a heatmap, one column per week from Monday to Sunday, with the streak of active days
 * above it. A day counts when a task was ticked off, a recording finished or time was studied.
 */
@Composable
fun ActivityCard(days: Map<Long, DayActivity>) {
    val today = Fmt.today().toEpochDays()
    // Columns are weeks from the day the user's weeks start on.
    val thisWeek = Fmt.weekStartOf(Fmt.today()).toEpochDays()
    val first = thisWeek - (WEEKS - 1) * DAYS_A_WEEK
    val streak = Activity.streak(days, today)
    val recent = (first..today).mapNotNull { days[it] }
    val c = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            listOf(
                if (streak == 1) "1 day in a row" else "$streak days in a row",
                "${recent.sumOf { it.done }} tasks done",
                "${recent.sumOf { it.watched }} recordings watched",
                "${Fmt.duration(recent.sumOf { it.studyMin })} studied",
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = 4.dp),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GAP)) {
            for (w in 0 until WEEKS) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(GAP)) {
                    for (d in 0 until DAYS_A_WEEK) {
                        val day = first + w * DAYS_A_WEEK + d
                        val a = days[day]
                        val level = level(a?.score ?: 0)
                        val color =
                            when {
                                day > today -> c.surface
                                level == 0 -> c.surfaceContainerHighest
                                else -> c.primary.copy(alpha = LEVEL_ALPHA[level - 1])
                            }
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(CELL)
                                .background(color, RoundedCornerShape(3.dp))
                                .semantics {
                                    contentDescription =
                                        Fmt.day(LocalDate.fromEpochDays(day)) + ": " +
                                        (a?.let { "${it.done} done, ${it.watched} watched, ${it.studyMin} min studied" } ?: "nothing")
                                },
                        )
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Less", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
            Box(Modifier.size(LEGEND).background(c.surfaceContainerHighest, RoundedCornerShape(3.dp)))
            LEVEL_ALPHA.forEach { Box(Modifier.size(LEGEND).background(c.primary.copy(alpha = it), RoundedCornerShape(3.dp))) }
            Text("More", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
        }
    }
}

/** 0 for nothing, then 1 to 4. */
private fun level(score: Int): Int =
    when {
        score <= 0 -> 0
        score == 1 -> 1
        score <= 3 -> 2
        score <= 5 -> 3
        else -> 4
    }

private const val WEEKS = 18
private const val DAYS_A_WEEK = 7
private val LEVEL_ALPHA = listOf(0.3f, 0.5f, 0.75f, 1f)
private val GAP = 3.dp
private val CELL = 14.dp
private val LEGEND = 12.dp
