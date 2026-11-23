@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.shared.model.CourseView
import app.uniplaner.shared.model.LectureView

/** Unwatched recordings, oldest first: the catch-up backlog. */
fun List<LectureView>.backlog(): List<LectureView> = filter { !it.watched }

/** "5 recordings, about 6 h 30 min". */
fun List<LectureView>.backlogText(): String {
    val min = sumOf { it.remainingMin }
    return "$size recording(s)" + if (min > 0) ", about ${Fmt.duration(min)}" else ""
}

/** One recording: play button with its progress around it, course and date, watched mark (sent back to TUM Live). */
@Composable
fun LectureRow(
    model: AppModel,
    l: LectureView,
    courses: List<CourseView>,
    shapes: ListItemShapes,
) {
    val course = courses.firstOrNull { it.id == l.courseId }
    val details =
        listOfNotNull(
            course?.short ?: l.source.courseName,
            l.source.start?.let { Fmt.day(Fmt.local(it).date) },
            l.source.durationSec?.let { Fmt.duration(it / SEC_PER_MIN) },
            l.remainingMin.takeIf { !l.watched && l.progress > 0 }?.let { "${Fmt.duration(it)} left" },
        ).joinToString(" · ")
    val playable = l.stream != null
    SegmentedListItem(
        onClick = { if (playable) model.openPlayer(l) },
        enabled = true,
        shapes = shapes,
        colors = groupColors(),
        leadingContent = {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                if (!l.watched && l.progress > 0) {
                    CircularWavyProgressIndicator(progress = { l.progress.toFloat() }, modifier = Modifier.size(48.dp))
                }
                ShapeIcon(
                    Icons.Rounded.PlayArrow,
                    MaterialShapes.Cookie9Sided,
                    if (playable) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                    if (playable) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    size = if (!l.watched && l.progress > 0) 36.dp else 44.dp,
                )
            }
        },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(details, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        trailingContent = {
            IconToggleButton(checked = l.watched, onCheckedChange = { model.setWatched(l, it) }) {
                Icon(
                    if (l.watched) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    if (l.watched) "Mark as not watched" else "Mark as watched",
                    tint = if (l.watched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    ) { Text(l.source.title, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(end = 4.dp)) }
}

private const val SEC_PER_MIN = 60
