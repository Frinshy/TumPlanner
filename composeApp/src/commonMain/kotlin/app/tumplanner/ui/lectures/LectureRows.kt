@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.lectures

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.data.label
import app.tumplanner.shared.model.CourseView
import app.tumplanner.shared.model.LectureView
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.CourseMark
import app.tumplanner.ui.components.PAST_ALPHA
import app.tumplanner.ui.components.ShapeIcon
import app.tumplanner.ui.components.Tip
import app.tumplanner.ui.components.courseBadge
import app.tumplanner.ui.components.groupColors
import app.tumplanner.ui.watchLabel

/** Plays a session's recording straight from a list; a ring shows how far it was watched. */
@Composable
fun WatchButton(
    l: LectureView,
    onClick: () -> Unit,
) {
    val label = watchLabel(l)
    Tip(label) {
        Box(contentAlignment = Alignment.Center) {
            val started = !l.watched && l.progress > 0
            if (started) {
                CircularProgressIndicator(
                    progress = { l.progress.toFloat() },
                    modifier = Modifier.size(WATCH_RING),
                    strokeWidth = 3.dp,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
            }
            FilledTonalIconButton(onClick = onClick, modifier = Modifier.size(WATCH_BUTTON)) {
                Icon(if (l.watched) Icons.Rounded.Replay else Icons.Rounded.PlayArrow, label)
            }
        }
    }
}

/**
 * One recording: the course badge (or its number within the course when the list is one course already), title,
 * date, length, a bar for how far it is watched, and the watched mark (sent back to TUM Live). Tap to play.
 */
@Composable
fun LectureRow(
    model: AppModel,
    l: LectureView,
    courses: List<CourseView>,
    shapes: ListItemShapes,
    number: Int? = null,
    showCourse: Boolean = true,
    selected: Boolean = false,
) {
    val course = courses.firstOrNull { it.id == l.courseId }
    val started = !l.watched && l.progress > 0
    val downloads by model.offline.downloads.collectAsState()
    val details =
        listOfNotNull(
            course?.short?.takeIf { showCourse } ?: l.source.courseName.takeIf { showCourse && course == null },
            l.source.start?.let { "${Fmt.day(Fmt.local(it).date)} ${Fmt.time(it)}" },
            l.source.durationSec?.let { Fmt.duration(it / SEC_PER_MIN) },
            l.remainingMin.takeIf { started }?.let { "${Fmt.duration(it)} left" },
            downloads[l.id]?.label(),
        ).joinToString(" · ")
    val playable = l.stream != null
    SegmentedListItem(
        selected = selected,
        onClick = { if (playable) model.openPlayer(l) },
        shapes = shapes,
        colors = groupColors(),
        leadingContent = {
            val label = if (showCourse) course?.short ?: l.source.courseName?.take(3) ?: "?" else number?.let { "#$it" } ?: "–"
            Box(Modifier.alpha(if (l.watched) PAST_ALPHA else 1f)) {
                CourseMark(course?.id ?: l.source.courseName.orEmpty(), label)
            }
        },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(details, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (started) {
                    LinearProgressIndicator(
                        progress = { l.progress.toFloat() },
                        modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                        drawStopIndicator = {},
                    )
                }
                if (!playable) {
                    Text("Not playable in the app", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        trailingContent = {
            val text = if (l.watched) "Mark as not watched" else "Mark as watched"
            Tip(text) {
                IconToggleButton(checked = l.watched, onCheckedChange = { model.setWatched(l, it) }) {
                    Icon(
                        if (l.watched) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        text,
                        tint = if (l.watched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    ) {
        Text(
            l.source.title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = if (l.watched) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * One recording as a card: the course's colour and shape with a play mark, course and number, the watched mark,
 * a bar for how far it is watched, then title and date. Tap to play. The wide-window form of [LectureRow].
 */
@Composable
fun LectureCard(
    model: AppModel,
    l: LectureView,
    course: CourseView?,
    number: Int?,
    modifier: Modifier = Modifier,
    showCourse: Boolean = true,
) {
    val playable = l.stream != null
    val started = !l.watched && l.progress > 0
    Surface(
        onClick = { if (playable) model.openPlayer(l) },
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier,
    ) {
        Column {
            val b = courseBadge(course?.id ?: l.source.courseName.orEmpty())
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(CARD_ART)
                    .background(b.container)
                    .alpha(if (l.watched) PAST_ALPHA else 1f),
            ) {
                ShapeIcon(Icons.Rounded.PlayArrow, b.shape, b.content, b.container, Modifier.align(Alignment.Center), size = 52.dp)
                Text(
                    listOfNotNull(
                        course?.short?.takeIf { showCourse } ?: l.source.courseName?.takeIf { showCourse },
                        number?.let { "#$it" },
                    ).joinToString(" "),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = b.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.TopStart).padding(14.dp),
                )
                val text = if (l.watched) "Mark as not watched" else "Mark as watched"
                Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                    Tip(text) {
                        IconToggleButton(checked = l.watched, onCheckedChange = { model.setWatched(l, it) }) {
                            Icon(if (l.watched) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, text, tint = b.content)
                        }
                    }
                }
            }
            if (started) {
                LinearProgressIndicator(
                    progress = { l.progress.toFloat() },
                    modifier = Modifier.fillMaxWidth(),
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    l.source.title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = if (l.watched) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    listOfNotNull(
                        l.source.start?.let { "${Fmt.day(Fmt.local(it).date)} ${Fmt.time(it)}" },
                        if (started) {
                            "${Fmt.duration(
                                l.remainingMin,
                            )} left"
                        } else {
                            l.source.durationSec?.let { Fmt.duration(it / SEC_PER_MIN) }
                        },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                if (!playable) {
                    Text("Not playable in the app", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

/**
 * Recordings to pick up again as an expressive multi-browse carousel: the first one large, the next ones peeking
 * in smaller, so the row shows there is more without being a plain endless strip.
 */
@Composable
fun LectureCarousel(
    model: AppModel,
    lectures: List<LectureView>,
    courses: List<CourseView>,
    numbers: Map<String, Int>,
    modifier: Modifier = Modifier,
) {
    val state = rememberCarouselState { lectures.size }
    HorizontalMultiBrowseCarousel(
        state = state,
        preferredItemWidth = CAROUSEL_ITEM,
        itemSpacing = 8.dp,
        modifier = modifier.fillMaxWidth().height(CAROUSEL_HEIGHT),
    ) { i ->
        val l = lectures[i]
        LectureCard(
            model,
            l,
            courses.firstOrNull { it.id == l.courseId },
            numbers[l.id],
            Modifier.fillMaxSize().maskClip(MaterialTheme.shapes.largeIncreased),
        )
    }
}

private const val SEC_PER_MIN = 60

private val CARD_ART = 112.dp

private val CAROUSEL_ITEM = 260.dp

private val CAROUSEL_HEIGHT = 206.dp

private val WATCH_BUTTON = 40.dp

private val WATCH_RING = 46.dp
