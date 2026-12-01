@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.today

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import app.tumplanner.shared.model.CourseView
import app.tumplanner.shared.model.EventKind
import app.tumplanner.shared.model.EventView
import app.tumplanner.shared.model.rooms
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.CourseMark
import app.tumplanner.ui.components.LocalWindowClass
import app.tumplanner.ui.components.ShapeIcon
import app.tumplanner.ui.components.groupColors
import app.tumplanner.ui.shell.Detail
import app.tumplanner.ui.shell.LocalDetails

/** Exams that have not ended yet and start within [withinDays] days, soonest first. Hidden ones stay hidden. */
fun List<EventView>.upcomingExams(
    now: Long,
    withinDays: Int = EXAM_HORIZON_DAYS,
): List<EventView> =
    filter { it.visible && it.source.kind == EventKind.EXAM && it.source.end > now && daysUntil(now, it.source.start) <= withinDays }
        .sortedBy { it.source.start }

/** Calendar days from [now] to [at]: 0 today, 1 tomorrow; negative once the day has passed. */
fun daysUntil(
    now: Long,
    at: Long,
): Int = (Fmt.local(at).date.toEpochDays() - Fmt.local(now).date.toEpochDays()).toInt()

/** "Today", "Tomorrow", "In 12 days". */
fun countdown(days: Int): String =
    when {
        days <= 0 -> "Today"
        days == 1 -> "Tomorrow"
        else -> "In $days days"
    }

/** One exam: the course's badge, the title, day, time and room, and how many days are left at the end. */
@Composable
fun ExamRow(
    e: EventView,
    now: Long,
    courses: List<CourseView>,
    shapes: ListItemShapes,
) {
    val details = LocalDetails.current
    val detail = Detail.Event(e.id)
    val s = e.source
    val course = courses.firstOrNull { it.id == e.courseId }
    val days = daysUntil(now, s.start)
    val c = MaterialTheme.colorScheme
    SegmentedListItem(
        selected = details.isOpen(detail) && LocalWindowClass.current.twoPane,
        onClick = { details.toggle(detail) },
        shapes = shapes,
        colors = groupColors(),
        leadingContent = {
            if (course != null) {
                CourseMark(course.id, course.short)
            } else {
                ShapeIcon(Icons.Rounded.Quiz, MaterialShapes.Cookie9Sided, c.errorContainer, c.onErrorContainer)
            }
        },
        supportingContent = {
            val room = s.rooms().firstOrNull()?.first
            Text(
                listOfNotNull(Fmt.day(Fmt.local(s.start).date), Fmt.time(s.start), room).joinToString(" · "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                if (days > 1) {
                    Text(
                        "$days",
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        color =
                            if (days <=
                                SOON_DAYS
                            ) {
                                c.error
                            } else {
                                c.primary
                            },
                    )
                    Text("days", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                } else {
                    Text(countdown(days), style = MaterialTheme.typography.titleSmallEmphasized, color = c.error)
                }
            }
        },
    ) { Text(course?.title ?: s.title, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

/** How far ahead Today and the course page look for exams. */
const val EXAM_HORIZON_DAYS = 60

/** Countdowns this close turn red. */
private const val SOON_DAYS = 7
