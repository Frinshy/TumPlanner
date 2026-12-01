@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tumplanner.ui.CourseBacklog
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.atRate
import app.tumplanner.ui.components.CourseMark
import app.tumplanner.ui.components.Group
import app.tumplanner.ui.components.groupColors
import app.tumplanner.ui.fmt

/**
 * How far behind each course is, in time: "3 to watch · 2 h 10 min (1 h 30 min at 1.5×)" with a bar for the share
 * of the course already watched. Tapping a course calls [onCourse].
 */
@Composable
fun CatchUpBreakdown(
    backlog: List<CourseBacklog>,
    shorts: Map<String, String>,
    rate: Float,
    onCourse: (String?) -> Unit,
) {
    Group(backlog) { b, shapes ->
        SegmentedListItem(
            onClick = { onCourse(b.courseId) },
            shapes = shapes,
            colors = groupColors(),
            verticalAlignment = Alignment.CenterVertically,
            leadingContent = { CourseMark(b.courseId ?: b.name, b.courseId?.let(shorts::get) ?: b.name.take(3), size = 40.dp) },
            supportingContent = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val time =
                        Fmt.duration(b.minutesLeft) +
                            (atRate(b.minutesLeft, rate)?.let { " (${Fmt.duration(it)} at ${rate.toDouble().fmt()}×)" } ?: "")
                    Text("${b.toWatch} to watch · $time", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    LinearProgressIndicator(
                        progress = { b.watchedShare },
                        modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                        drawStopIndicator = {},
                    )
                }
            },
        ) { Text(b.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}
