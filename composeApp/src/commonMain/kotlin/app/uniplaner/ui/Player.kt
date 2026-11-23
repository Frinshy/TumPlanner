@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import app.uniplaner.data.AppModel
import app.uniplaner.shared.api.Watch
import app.uniplaner.shared.api.WatchView
import app.uniplaner.shared.model.BookmarkView
import app.uniplaner.shared.model.LectureView
import app.uniplaner.shared.model.slidesFor
import kotlinx.coroutines.delay
import kotlin.math.abs

/** Commands for the platform video. Safe to call from the UI thread. */
interface VideoPlayer {
    fun play()

    fun pause()

    fun seek(sec: Double)
}

/** What the platform video reports, a few times a second. */
data class Playback(
    val positionSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val playing: Boolean = false,
    val buffering: Boolean = true,
    val error: String? = null,
)

/**
 * Plays the HLS playlist at [url] from [startSec] at [rate], filling [modifier]. Hands its controls to [onPlayer]
 * once and reports through [onState]. Callers key it by [url]: another view means a new player.
 */
@Composable
expect fun VideoSurface(
    url: String,
    startSec: Double,
    rate: Float,
    modifier: Modifier,
    onPlayer: (VideoPlayer) -> Unit,
    onState: (Playback) -> Unit,
)

/** The system back gesture or button (Android) runs [onBack]; elsewhere nothing. */
@Composable
expect fun SystemBack(onBack: () -> Unit)

/** Full-screen player for the recording [lectureId]; position and watched mark go back to TUM Live. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlayerScreen(
    model: AppModel,
    lectureId: String,
) {
    val lectures by model.lectures.collectAsState()
    val courses by model.courses.collectAsState()
    val lecture = lectures.firstOrNull { it.id == lectureId }
    if (lecture == null) {
        LaunchedEffect(Unit) { model.closePlayer() }
        return
    }
    val uri = LocalUriHandler.current
    SystemBack(onBack = model::closePlayer)
    var watch by remember(lectureId) { mutableStateOf<Watch?>(null) }
    var error by remember(lectureId) { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(lectureId, attempt) {
        error = null
        try {
            watch = model.watch(lecture)
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            error = e.message ?: "Could not load the recording"
        }
    }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = model::closePlayer) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Close") }
            Column(Modifier.weight(1f)) {
                Text(lecture.source.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val course = courses.firstOrNull { it.id == lecture.courseId }?.title ?: lecture.source.courseName
                val date = lecture.source.start?.let { Fmt.day(Fmt.local(it).date) }
                Text(
                    listOfNotNull(course, date).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val w = watch
        when {
            error != null ->
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { attempt++ }) { Text("Try again") }
                        lecture.source.url?.let { TextButton(onClick = { uri.openUri(it) }) { Text("Open in TUM Live") } }
                    }
                }
            w == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            w.views.isEmpty() -> Text("TUM Live has nothing to play for this lecture.", Modifier.padding(24.dp))
            else -> PlayerBody(model, lecture, w)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
private fun PlayerBody(
    model: AppModel,
    lecture: LectureView,
    w: Watch,
) {
    val uri = LocalUriHandler.current
    var view by remember { mutableStateOf(w.views.first()) }
    var player by remember { mutableStateOf<VideoPlayer?>(null) }
    var state by remember { mutableStateOf(Playback()) }
    var rate by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(Unit) { rate = model.playerRate() }
    val duration = w.durationSec?.toDouble()?.takeIf { it > 0 } ?: state.durationSec
    val end = w.endSec?.toDouble() ?: duration
    // Resume where the user stopped, unless that was (nearly) the end; else from the lecturer's cut.
    var startAt by remember {
        val known = w.durationSec?.toDouble() ?: 0.0
        val p = lecture.progress
        mutableDoubleStateOf(if (known > 0 && p in RESUME_FROM..RESUME_UNTIL) p * known else (w.startSec ?: 0).toDouble())
    }

    // Save the position while playing, on pause and on close. Small moves are not worth a sync.
    val latest = rememberUpdatedState(state)
    val latestLecture = rememberUpdatedState(lecture)
    val latestDuration = rememberUpdatedState(duration)
    var saved by remember { mutableDoubleStateOf(startAt) }

    fun save() {
        val d = latestDuration.value
        val pos = latest.value.positionSec
        if (d > 0 && pos > 0 && abs(pos - saved) >= MIN_SAVE_MOVE_SEC) {
            saved = pos
            model.savePosition(latestLecture.value, pos / d)
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(SAVE_EVERY_MS)
            if (latest.value.playing) save()
        }
    }
    LaunchedEffect(state.playing) { if (!state.playing) save() }
    DisposableEffect(Unit) { onDispose { save() } }
    // The lecturer's cut ends the recording early.
    val pastEnd = end > 0 && state.positionSec >= end
    LaunchedEffect(pastEnd) { if (pastEnd) player?.pause() }

    fun seekBy(delta: Double) = player?.seek((state.positionSec + delta).coerceIn(0.0, end.takeIf { it > 0 } ?: Double.MAX_VALUE))

    fun toggle() = player?.let { if (state.playing) it.pause() else it.play() }

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(
        Modifier
            .fillMaxSize()
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.Spacebar, Key.K -> toggle()
                    Key.DirectionLeft, Key.J -> seekBy(-SKIP_SEC)
                    Key.DirectionRight, Key.L -> seekBy(SKIP_SEC)
                    Key.Escape -> model.closePlayer()
                    else -> return@onPreviewKeyEvent false
                }
                true
            },
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().background(Color.Black), contentAlignment = Alignment.Center) {
            val height = min(maxWidth * VIDEO_H / VIDEO_W, maxHeight * MAX_VIDEO_SHARE)
            Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
                key(view.url) {
                    VideoSurface(
                        url = view.url,
                        startSec = startAt,
                        rate = rate,
                        modifier = Modifier.fillMaxSize(),
                        onPlayer = { player = it },
                        onState = { state = it },
                    )
                }
                if (state.buffering && state.error == null) LoadingIndicator()
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.error?.let { Text("Playback failed: $it", color = MaterialTheme.colorScheme.error) }
            var dragging by remember { mutableStateOf<Float?>(null) }
            val slider = remember(duration) { SliderState(trackRange = 0f..duration.toFloat().coerceAtLeast(1f)) }
            if (dragging == null) slider.value = state.positionSec.toFloat()
            Slider(
                state = slider,
                onValueChange = {
                    dragging = it
                    slider.value = it
                },
                onValueChangeFinished = {
                    dragging?.let { player?.seek(it.toDouble()) }
                    dragging = null
                },
            )
            Text(
                "${clock(dragging?.toDouble() ?: state.positionSec)} / ${clock(duration)}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
            ) {
                FilledTonalIconButton(onClick = { seekBy(-SKIP_SEC) }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Rounded.Replay10, "Back 10 seconds")
                }
                FilledIconButton(
                    onClick = { toggle() },
                    modifier = Modifier.size(width = 96.dp, height = 72.dp),
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        if (state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        if (state.playing) "Pause" else "Play",
                        Modifier.size(36.dp),
                    )
                }
                FilledTonalIconButton(onClick = { seekBy(SKIP_SEC) }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Rounded.Forward10, "Forward 10 seconds")
                }
            }
            // Offer to skip a long stretch without speech, like the empty start before the lecture begins.
            w.silences
                .firstOrNull { s ->
                    s.endSec - s.startSec >= MIN_SILENCE_SEC &&
                        state.positionSec >= s.startSec &&
                        state.positionSec < s.endSec - 2
                }?.let { s ->
                    Button(
                        onClick = { player?.seek(s.endSec.toDouble()) },
                    ) { Text("Skip silence (${clock((s.endSec - s.startSec).toDouble())})") }
                }
            Text("Speed", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                RATES.forEachIndexed { i, r ->
                    ToggleButton(
                        checked = rate == r,
                        onCheckedChange = {
                            rate = r
                            model.setPlayerRate(r)
                        },
                        shapes = connectedShapes(i, RATES.size),
                        contentPadding = PaddingValues(horizontal = 4.dp),
                        modifier = Modifier.weight(1f),
                    ) { Text("$r×".replace(".0×", "×"), maxLines = 1) }
                }
            }
            if (w.views.size > 1) {
                Text("View", style = MaterialTheme.typography.titleSmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                    w.views.forEachIndexed { i, v ->
                        ToggleButton(
                            checked = v == view,
                            onCheckedChange = {
                                if (v != view) {
                                    startAt = state.positionSec
                                    view = v
                                }
                            },
                            shapes = connectedShapes(i, w.views.size),
                            modifier = Modifier.weight(1f),
                        ) { Text(v.kind.label, maxLines = 1) }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = lecture.watched, onCheckedChange = { model.setWatched(lecture, it) })
                Text("Watched", Modifier.weight(1f))
                lecture.source.url?.let { TextButton(onClick = { uri.openUri(it) }) { Text("Open in TUM Live") } }
            }
            val units by model.units.collectAsState()
            val slides = units.slidesFor(lecture.courseId, lecture.source.start)
            if (slides.isNotEmpty()) {
                Text("Slides for this lecture", style = MaterialTheme.typography.titleSmall)
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    slides.forEachIndexed { i, u -> UnitRow(model, u, ListItemDefaults.segmentedShapes(i, slides.size)) }
                }
            }
            if (w.chapters.isNotEmpty()) {
                Text("Chapters", style = MaterialTheme.typography.titleSmall)
                val current = w.chapters.lastOrNull { it.startSec <= state.positionSec }
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    w.chapters.forEachIndexed { i, c ->
                        SegmentedListItem(
                            selected = c == current,
                            onClick = { player?.seek(c.startSec.toDouble()) },
                            shapes = ListItemDefaults.segmentedShapes(i, w.chapters.size),
                            colors = groupColors(),
                            leadingContent = { Text(clock(c.startSec.toDouble()), style = MaterialTheme.typography.labelLarge) },
                        ) { Text(c.title) }
                    }
                }
            }
            Bookmarks(model, lecture.id, state.positionSec) { player?.seek(it) }
            Text(
                "Keys: Space or K play/pause, ← → or J L skip 10 s, Esc closes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Bookmarks of this recording: add one at [positionSec], tap to jump there, edit or delete its note. */
@Composable
private fun Bookmarks(
    model: AppModel,
    lectureId: String,
    positionSec: Double,
    seek: (Double) -> Unit,
) {
    val all by model.bookmarks.collectAsState()
    val mine = all.filter { it.lectureId == lectureId }
    var editing by remember { mutableStateOf<BookmarkView?>(null) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Bookmarks", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        FilledTonalButton(onClick = { editing = BookmarkView("", lectureId, positionSec.toInt(), "") }) {
            Icon(Icons.Rounded.BookmarkAdd, null, Modifier.padding(end = 8.dp))
            Text("Bookmark ${clock(positionSec)}")
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        mine.forEachIndexed { i, b ->
            SegmentedListItem(
                onClick = { seek(b.atSec.toDouble()) },
                shapes = ListItemDefaults.segmentedShapes(i, mine.size),
                colors = groupColors(),
                leadingContent = { Text(clock(b.atSec.toDouble()), style = MaterialTheme.typography.labelLarge) },
                trailingContent = { IconButton(onClick = { editing = b }) { Icon(Icons.Rounded.Edit, "Edit bookmark") } },
            ) { Text(b.note.ifBlank { "No note" }) }
        }
    }
    editing?.let { b ->
        var note by remember(b) { mutableStateOf(b.note) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Bookmark at ${clock(b.atSec.toDouble())}") },
            text = { OutlinedTextField(note, { note = it }, label = { Text("Note") }, minLines = 2) },
            confirmButton = {
                TextButton(onClick = {
                    model.saveBookmark(b.id.ifEmpty { null }, lectureId, b.atSec, note)
                    editing = null
                }) { Text("Save") }
            },
            dismissButton = {
                if (b.id.isNotEmpty()) {
                    TextButton(onClick = {
                        model.deleteBookmark(b.id)
                        editing = null
                    }) { Text("Delete") }
                }
                TextButton(onClick = { editing = null }) { Text("Cancel") }
            },
        )
    }
}

private val WatchView.Kind.label: String
    get() =
        when (this) {
            WatchView.Kind.COMBINED -> "Combined"
            WatchView.Kind.PRESENTATION -> "Slides"
            WatchView.Kind.CAMERA -> "Camera"
        }

/** `1:02:03` or `2:03`. */
internal fun clock(sec: Double): String {
    val s = sec.toLong().coerceAtLeast(0)
    val h = s / SEC_PER_H
    val m = s % SEC_PER_H / SEC_PER_M
    val r = s % SEC_PER_M

    fun two(v: Long) = v.toString().padStart(2, '0')
    return if (h > 0) "$h:${two(m)}:${two(r)}" else "$m:${two(r)}"
}

private val RATES = listOf(1f, 1.25f, 1.5f, 1.75f, 2f)
private const val SKIP_SEC = 10.0
private const val SAVE_EVERY_MS = 15_000L
private const val MIN_SAVE_MOVE_SEC = 5.0
private const val MIN_SILENCE_SEC = 20
private const val RESUME_FROM = 0.005
private const val RESUME_UNTIL = 0.97
private const val VIDEO_W = 16
private const val VIDEO_H = 9
private const val MAX_VIDEO_SHARE = 0.7f
private const val SEC_PER_H = 3600
private const val SEC_PER_M = 60
