@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.lectures

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import app.tumplanner.data.AppModel
import app.tumplanner.shared.api.Watch
import app.tumplanner.shared.model.BookmarkView
import app.tumplanner.shared.model.LectureView
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.ColumnScrollbar
import app.tumplanner.ui.components.FlowBar
import app.tumplanner.ui.components.LocalWindowClass
import app.tumplanner.ui.components.Tip
import app.tumplanner.ui.components.groupColors
import app.tumplanner.ui.numbers
import app.tumplanner.ui.shell.SystemBack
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
 * once and reports through [onState]. Callers key it by [url]: another view means a new player. [title] and
 * [subtitle] name it to the system's media controls where there are any.
 */
@Composable
expect fun VideoSurface(
    url: String,
    title: String,
    subtitle: String,
    startSec: Double,
    rate: Float,
    modifier: Modifier,
    onPlayer: (VideoPlayer) -> Unit,
    onState: (Playback) -> Unit,
)

/**
 * Whether Compose can draw over [VideoSurface]. True on Android and desktop; false on the web, where the browser
 * draws the video element above the app, so the controls go in a bar under it.
 */
expect val videoOverlay: Boolean

/**
 * While composed, the platform's own fullscreen: system bars hidden and landscape on Android, a fullscreen window on
 * desktop, the browser's fullscreen on the web. [onExit] runs when the user leaves it some other way (the browser's
 * Escape).
 */
@Composable
expect fun FullscreenEffect(onExit: () -> Unit)

/**
 * Lets the system float the video in a small window when the user leaves the app while it [playing]
 * (picture-in-picture on Android). Returns whether it floats now, so the screen shows only the video.
 */
@Composable
expect fun pictureInPicture(playing: Boolean): Boolean

/** Player for the recording [lectureId]; position and watched mark go back to TUM Live. */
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
    // The course's recordings in order: previous and next lecture, and the list beside the video.
    val playlist =
        lectures
            .filter { l ->
                if (lecture.courseId != null) l.courseId == lecture.courseId else l.source.courseName == lecture.source.courseName
            }.sortedBy { it.source.start ?: Long.MAX_VALUE }
    val at = playlist.indexOfFirst { it.id == lecture.id }
    val prev = playlist.getOrNull(at - 1)?.takeIf { it.stream != null }
    val next = playlist.getOrNull(at + 1)?.takeIf { it.stream != null }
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
            // Throwable: Ktor's JS/Wasm engine reports network failures as kotlin.Error, not Exception.
            @Suppress("TooGenericExceptionCaught") e: Throwable,
        ) {
            error = e.message ?: "Could not load the recording"
        }
    }
    val title = lecture.source.title
    val course = courses.firstOrNull { it.id == lecture.courseId }?.title ?: lecture.source.courseName
    val subtitle = listOfNotNull(course, lecture.source.start?.let { Fmt.day(Fmt.local(it).date) }).joinToString(" · ")
    val header: @Composable () -> Unit = {
        FlowBar(
            title,
            subtitle,
            navigation = {
                Tip("Back (Esc)") { IconButton(onClick = model::closePlayer) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }
            },
            actions = {
                Tip("Previous lecture") {
                    IconButton(onClick = { prev?.let(model::openPlayer) }, enabled = prev != null) {
                        Icon(Icons.Rounded.SkipPrevious, "Previous lecture")
                    }
                }
                Tip("Next lecture") {
                    IconButton(onClick = { next?.let(model::openPlayer) }, enabled = next != null) {
                        Icon(Icons.Rounded.SkipNext, "Next lecture")
                    }
                }
                DownloadButton(model, lecture)
                lecture.source.url?.let { url ->
                    Tip("Open in TUM Live") {
                        IconButton(onClick = { uri.openUri(url) }) { Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Open in TUM Live") }
                    }
                }
            },
        )
    }
    val w = watch
    if (error == null && w != null && w.views.isNotEmpty()) {
        PlayerBody(model, lecture, w, title, subtitle, header, playlist)
        return
    }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        header()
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
            else -> Text("TUM Live has nothing to play for this lecture.", Modifier.padding(24.dp))
        }
    }
}

@Suppress("LongMethod", "CyclomaticComplexMethod", "LongParameterList")
@Composable
private fun PlayerBody(
    model: AppModel,
    lecture: LectureView,
    w: Watch,
    title: String,
    subtitle: String,
    header: @Composable () -> Unit,
    playlist: List<LectureView>,
) {
    var view by remember { mutableStateOf(w.views.first()) }
    var player by remember { mutableStateOf<VideoPlayer?>(null) }
    var state by remember { mutableStateOf(Playback()) }
    val prefs by model.prefs.collectAsState()
    val pp = prefs.player
    // Per course when the user wants that, else the one speed of this device.
    val courseRate = lecture.courseId?.takeIf { pp.ratePerCourse }?.let(pp.rates::get)
    var rate by remember { mutableFloatStateOf(courseRate ?: 1f) }
    LaunchedEffect(Unit) { if (courseRate == null) rate = model.playerRate() }
    val course = lecture.courseId
    // Only a speed the user picked becomes the course's; opening a course without one changes nothing.
    var picked by remember { mutableStateOf(false) }
    LaunchedEffect(rate) {
        if (!picked || !pp.ratePerCourse || course == null || rate == pp.rates[course]) return@LaunchedEffect
        delay(RATE_SETTLE_MS)
        model.setPrefs { it.copy(player = it.player.copy(rates = it.player.rates - course + (course to rate))) }
    }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    val duration = w.durationSec?.toDouble()?.takeIf { it > 0 } ?: state.durationSec
    val end = w.endSec?.toDouble()?.takeIf { it > 0 } ?: duration
    // Resume where the user stopped, unless that was (nearly) the end; else from the lecturer's cut.
    var startAt by remember {
        val known = w.durationSec?.toDouble() ?: 0.0
        val p = lecture.progress
        mutableDoubleStateOf(if (known > 0 && p in RESUME_FROM..RESUME_UNTIL) p * known else (w.startSec ?: 0).toDouble())
    }

    // Where a seek is headed. The platform reports the new position a moment later; until then the controls show
    // the target, so the seek bar does not jump back and quick repeated skips add up.
    var target by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(target) {
        if (target != null) {
            delay(SEEK_SETTLE_MS)
            target = null
        }
    }
    LaunchedEffect(state.positionSec) {
        target?.let { if (abs(state.positionSec - it) < SEEK_TOLERANCE_SEC) target = null }
    }
    val position = target ?: state.positionSec

    // Save the position while playing, on pause and on close. Small moves are not worth a sync.
    val latest = rememberUpdatedState(state)
    val latestLecture = rememberUpdatedState(lecture)
    val latestDuration = rememberUpdatedState(duration)
    val latestEnd = rememberUpdatedState(end)
    var saved by remember { mutableDoubleStateOf(startAt) }

    fun save() {
        val d = latestDuration.value
        val pos = latest.value.positionSec
        if (d > 0 && pos > 0 && abs(pos - saved) >= MIN_SAVE_MOVE_SEC) {
            saved = pos
            // A lecturer's cut stops playback early; "watched" counts up to there, not to the raw end.
            val cut = latestEnd.value.takeIf { it > 0 }?.let { it / d } ?: 1.0
            model.savePosition(latestLecture.value, pos / d, cut)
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
    // Autoplay: on to the next recording of the course that can play.
    val next = playlist.drop(playlist.indexOfFirst { it.id == lecture.id } + 1).firstOrNull { it.stream != null }
    LaunchedEffect(pastEnd) {
        if (pastEnd) {
            player?.pause()
            if (pp.autoplayNext && next != null) model.openPlayer(next)
        }
    }

    fun seekTo(sec: Double) {
        val to = sec.coerceIn(0.0, end.takeIf { it > 0 } ?: Double.MAX_VALUE)
        target = to
        player?.seek(to)
    }

    fun seekBy(delta: Double) = seekTo(position + delta)

    fun toggle() {
        player?.let { if (state.playing) it.pause() else it.play() }
    }

    val chrome = remember { Chrome() }
    AutoHide(chrome, state.playing)
    val pip = pictureInPicture(state.playing)
    if (fullscreen) {
        // Registered after the screen's own back, so back and Escape leave fullscreen first.
        SystemBack { fullscreen = false }
        FullscreenEffect { fullscreen = false }
    }
    val silence =
        w.silences
            .firstOrNull { s ->
                s.endSec - s.startSec >= pp.silenceSec && position >= s.startSec && position < s.endSec - 2
            }?.let { s -> s.endSec.toDouble() to (s.endSec - s.startSec).toDouble() }
    val ctl =
        PlayerCtl(
            playing = state.playing,
            buffering = state.buffering && state.error == null,
            position = position,
            duration = duration,
            rate = rate,
            skip = pp.skipSec.toDouble(),
            views = w.views,
            view = view,
            fullscreen = fullscreen,
            silence = silence,
            toggle = ::toggle,
            seekTo = ::seekTo,
            seekBy = ::seekBy,
            setRate = { r ->
                rate = r
                picked = true
                // Per course, the speed is saved once the user settled on one (below), not on every step.
                if (!pp.ratePerCourse || lecture.courseId == null) model.setPlayerRate(r)
            },
            setView = { v ->
                if (v != view) {
                    startAt = state.positionSec
                    view = v
                }
            },
            toggleFullscreen = { fullscreen = !fullscreen },
        )
    // The video moves between the normal and the fullscreen layout without restarting.
    val video =
        remember {
            movableContentOf {
                key(view.url) {
                    VideoSurface(
                        url = view.url,
                        title = title,
                        subtitle = subtitle,
                        startSec = startAt,
                        rate = rate,
                        modifier = Modifier.fillMaxSize(),
                        onPlayer = { player = it },
                        onState = { state = it },
                    )
                }
            }
        }
    val compact = LocalWindowClass.current.compact
    val stage: @Composable (Modifier) -> Unit = { m ->
        Box(m.background(Color.Black)) {
            video()
            if (videoOverlay) VideoOverlay(ctl, chrome, title, subtitle, compact)
        }
    }

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || e.isCtrlPressed || e.isMetaPressed || e.isAltPressed) {
                    return@onPreviewKeyEvent false
                }
                when (e.key) {
                    Key.Spacebar, Key.K -> toggle()
                    Key.DirectionLeft, Key.J -> seekBy(-pp.skipSec.toDouble())
                    Key.DirectionRight, Key.L -> seekBy(pp.skipSec.toDouble())
                    Key.F, Key.F11 -> fullscreen = !fullscreen
                    Key.Escape -> if (fullscreen) fullscreen = false else model.closePlayer()
                    else -> return@onPreviewKeyEvent false
                }
                chrome.poke()
                true
            },
    ) {
        when {
            // The floating window has room for the video only; the system draws its own controls.
            pip -> Box(Modifier.fillMaxSize().background(Color.Black)) { video() }
            fullscreen && videoOverlay -> stage(Modifier.fillMaxSize())
            fullscreen ->
                Column(Modifier.fillMaxSize().background(Color.Black)) {
                    stage(Modifier.weight(1f).fillMaxWidth())
                    ControlBar(ctl)
                }
            else -> {
                val info: @Composable ColumnScope.() -> Unit = {
                    state.error?.let { Text("Playback failed: $it", color = MaterialTheme.colorScheme.error) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = lecture.watched, onCheckedChange = { model.setWatched(lecture, it) })
                        Text("Watched", Modifier.weight(1f))
                    }
                }
                val extras: @Composable ColumnScope.() -> Unit = {
                    if (w.chapters.isNotEmpty()) {
                        Text("Chapters", style = MaterialTheme.typography.titleMediumEmphasized, modifier = Modifier.padding(top = 8.dp))
                        val current = w.chapters.lastOrNull { it.startSec <= position }
                        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                            w.chapters.forEachIndexed { i, c ->
                                SegmentedListItem(
                                    selected = c == current,
                                    onClick = { seekTo(c.startSec.toDouble()) },
                                    shapes = ListItemDefaults.segmentedShapes(i, w.chapters.size),
                                    colors = groupColors(),
                                    leadingContent = {
                                        Text(
                                            clock(c.startSec.toDouble()),
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    },
                                ) { Text(c.title) }
                            }
                        }
                    }
                    Bookmarks(model, lecture.id, position) { seekTo(it) }
                    if (playlist.size > 1) {
                        val courses by model.courses.collectAsState()
                        val numbers = remember(playlist) { playlist.numbers() }
                        Text(
                            "All lectures of this course",
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                            playlist.forEachIndexed { i, l ->
                                LectureRow(
                                    model,
                                    l,
                                    courses,
                                    ListItemDefaults.segmentedShapes(i, playlist.size),
                                    number = numbers[l.id],
                                    showCourse = false,
                                    selected = l.id == lecture.id,
                                )
                            }
                        }
                    }
                    if (!compact) {
                        Text(
                            "Keys: Space or K play/pause, ← → or J L skip 10 s, F fullscreen, Esc back.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (LocalWindowClass.current.twoPane) {
                    // Wide windows: on the tinted background, the video and its controls in one rounded pane, what
                    // goes along with it in a second pane beside it.
                    Column(
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .safeDrawingPadding(),
                    ) {
                        header()
                        Row(
                            Modifier.fillMaxSize().padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(Modifier.weight(1f).fillMaxHeight(), shape = MaterialTheme.shapes.extraLarge) {
                                Column {
                                    VideoBox(stage, Modifier.weight(1f, fill = false), MAX_VIDEO_SHARE_WIDE, ctl.takeIf { !videoOverlay })
                                    Column(
                                        Modifier
                                            .weight(
                                                1f,
                                            ).verticalScroll(rememberScrollState())
                                            .padding(horizontal = 24.dp, vertical = 16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                        content = info,
                                    )
                                }
                            }
                            Surface(Modifier.width(SIDE_PANE).fillMaxHeight(), shape = MaterialTheme.shapes.extraLarge) {
                                val scroll = rememberScrollState()
                                Box {
                                    Column(
                                        Modifier.fillMaxSize().verticalScroll(scroll).padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                        content = extras,
                                    )
                                    ColumnScrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(4.dp))
                                }
                            }
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize().systemBarsPadding()) {
                        header()
                        VideoBox(stage, Modifier, MAX_VIDEO_SHARE, ctl.takeIf { !videoOverlay })
                        Column(
                            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            info()
                            extras()
                        }
                    }
                }
            }
        }
    }
}

/** The video at 16:9 across the width, no taller than [share] of the space; the control bar under it on the web. */
@Composable
private fun ColumnScope.VideoBox(
    stage: @Composable (Modifier) -> Unit,
    modifier: Modifier,
    share: Float,
    ctl: PlayerCtl? = null,
) {
    BoxWithConstraints(modifier.fillMaxWidth().background(Color.Black), contentAlignment = Alignment.Center) {
        val height = min(maxWidth * VIDEO_H / VIDEO_W, maxHeight * share)
        stage(Modifier.fillMaxWidth().height(height))
    }
    ctl?.let { ControlBar(it) }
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
        Text("Bookmarks", style = MaterialTheme.typography.titleMediumEmphasized, modifier = Modifier.weight(1f))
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

/** `1:02:03` or `2:03`. */
internal fun clock(sec: Double): String {
    val s = sec.toLong().coerceAtLeast(0)
    val h = s / SEC_PER_H
    val m = s % SEC_PER_H / SEC_PER_M
    val r = s % SEC_PER_M

    fun two(v: Long) = v.toString().padStart(2, '0')
    return if (h > 0) "$h:${two(m)}:${two(r)}" else "$m:${two(r)}"
}

private const val SAVE_EVERY_MS = 15_000L

/** A course's speed is synced once it stayed this long, so stepping through speeds sends one change. */
private const val RATE_SETTLE_MS = 3_000L
private const val MIN_SAVE_MOVE_SEC = 5.0
private const val RESUME_FROM = 0.005
private const val RESUME_UNTIL = 0.97
private const val VIDEO_W = 16
private const val VIDEO_H = 9
private const val MAX_VIDEO_SHARE = 0.7f
private const val MAX_VIDEO_SHARE_WIDE = 1f
private const val SEEK_SETTLE_MS = 2_000L
private const val SEEK_TOLERANCE_SEC = 1.5
private const val SEC_PER_H = 3600
private const val SEC_PER_M = 60
private val SIDE_PANE = 400.dp
