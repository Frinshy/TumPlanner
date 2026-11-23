package app.uniplaner.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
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

/** One recording: watched mark (sent back to TUM Live), course, date, progress. Tap opens the player. */
@Composable
fun LectureRow(
    model: AppModel,
    l: LectureView,
    courses: List<CourseView>,
) {
    val course = courses.firstOrNull { it.id == l.courseId }
    val details =
        listOfNotNull(
            course?.short ?: l.source.courseName,
            l.source.start?.let { Fmt.day(Fmt.local(it).date) },
            l.source.durationSec?.let { Fmt.duration(it / SEC_PER_MIN) },
            l.remainingMin.takeIf { !l.watched && l.progress > 0 }?.let { "${Fmt.duration(it)} left" },
        ).joinToString(" · ")
    ListItem(
        modifier = Modifier.let { m -> if (l.stream != null) m.clickable { model.openPlayer(l) } else m },
        leadingContent = { Checkbox(checked = l.watched, onCheckedChange = { model.setWatched(l, it) }) },
        supportingContent = {
            Column {
                Text(details, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!l.watched && l.progress > 0) {
                    LinearProgressIndicator(progress = { l.progress.toFloat() }, modifier = Modifier.fillMaxWidth())
                }
            }
        },
    ) { Text(l.source.title) }
}

private const val SEC_PER_MIN = 60
