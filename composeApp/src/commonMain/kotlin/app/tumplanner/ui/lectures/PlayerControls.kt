@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.lectures

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material.icons.rounded.SwitchVideo
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.tumplanner.shared.api.WatchView
import app.tumplanner.ui.components.Tip
import kotlinx.coroutines.delay

/** What the controls show and what they can do; rebuilt on every composition of the player. */
internal class PlayerCtl(
    val playing: Boolean,
    val buffering: Boolean,
    val position: Double,
    val duration: Double,
    val rate: Float,
    /** Seconds a skip jumps ([app.tumplanner.shared.model.PlayerPrefs.skipSec]). */
    val skip: Double,
    val views: List<WatchView>,
    val view: WatchView,
    val fullscreen: Boolean,
    /** Where the silence the playhead is in ends, with its length; null outside a long silence. */
    val silence: Pair<Double, Double>?,
    val toggle: () -> Unit,
    val seekTo: (Double) -> Unit,
    val seekBy: (Double) -> Unit,
    val setRate: (Float) -> Unit,
    val setView: (WatchView) -> Unit,
    val toggleFullscreen: () -> Unit,
)

/** Whether the controls over the video show. Any interaction shows them; they fade out while the video plays. */
@Stable
internal class Chrome {
    var visible by mutableStateOf(true)
    var touches by mutableIntStateOf(0)
        private set

    fun poke() {
        visible = true
        touches++
    }
}

/** Hides [chrome] a few seconds after the last interaction while the video plays. */
@Composable
internal fun AutoHide(
    chrome: Chrome,
    playing: Boolean,
) {
    LaunchedEffect(chrome.touches, playing) {
        if (playing) {
            delay(HIDE_AFTER_MS)
            chrome.visible = false
        }
    }
}

/**
 * Controls drawn over the video, like a streaming app: a play button in the middle with skips beside it, the seek bar
 * and settings at the bottom, the title on top in fullscreen. They fade out while playing.
 *
 * Mouse: click plays or pauses, double-click toggles fullscreen, moving shows the controls.
 * Touch: tap shows or hides them, double-tap on the left or right third skips 10 s.
 */
@Composable
internal fun BoxScope.VideoOverlay(
    c: PlayerCtl,
    chrome: Chrome,
    title: String,
    subtitle: String,
    compact: Boolean,
) {
    val ctl by rememberUpdatedState(c)
    var mouse by remember { mutableStateOf(false) }
    // Which side a double-tap skipped to (-1 back, 1 forward) and a counter to restart the bubble.
    var flash by remember { mutableIntStateOf(0) }
    var flashes by remember { mutableIntStateOf(0) }
    LaunchedEffect(flashes) {
        delay(FLASH_MS)
        flash = 0
    }
    val shown = chrome.visible || !c.playing
    Box(
        Modifier
            .matchParentSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    // Only a real change of position counts as interaction. Desktop delivers Move events even
                    // when the pointer stands still (re-dispatched while the video redraws), and each one would
                    // restart the auto-hide timer, so the controls would never hide.
                    var last: Offset? = null
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        val change = e.changes.firstOrNull() ?: continue
                        mouse = change.type == PointerType.Mouse
                        if (mouse && e.type == PointerEventType.Move && change.position != last) {
                            last = change.position
                            chrome.poke()
                        }
                    }
                }
            }.pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        when {
                            mouse -> {
                                ctl.toggle()
                                chrome.poke()
                            }
                            chrome.visible -> chrome.visible = false
                            else -> chrome.poke()
                        }
                    },
                    onDoubleTap = { at ->
                        if (mouse) {
                            ctl.toggleFullscreen()
                        } else {
                            val third = size.width / 3f
                            when {
                                at.x < third -> {
                                    ctl.seekBy(-ctl.skip)
                                    flash = -1
                                    flashes++
                                }
                                at.x > 2 * third -> {
                                    ctl.seekBy(ctl.skip)
                                    flash = 1
                                    flashes++
                                }
                                else -> ctl.toggle()
                            }
                        }
                    },
                )
            },
    )
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        AnimatedVisibility(shown, Modifier.matchParentSize(), enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(SCRIM_HEIGHT)
                        .align(Alignment.TopCenter)
                        .background(scrim(top = true)),
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(SCRIM_HEIGHT)
                        .align(Alignment.BottomCenter)
                        .background(scrim(top = false)),
                )
                if (c.fullscreen) {
                    Row(
                        Modifier.fillMaxWidth().align(Alignment.TopStart).padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Tip("Exit fullscreen (Esc)") {
                            IconButton(onClick = c.toggleFullscreen) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Exit fullscreen") }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Transport(c, Modifier.align(Alignment.Center), big = !compact || c.fullscreen, onVideo = true)
                Column(Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 4.dp)) {
                    SeekBar(c, chrome::poke, onVideo = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SilenceButton(c)
                        Spacer(Modifier.weight(1f))
                        Settings(c)
                    }
                }
            }
        }
        // The spinner shows even when the controls are hidden; with them shown it takes the play button's place.
        if (c.buffering && !shown) LoadingIndicator(Modifier.align(Alignment.Center))
        AnimatedVisibility(
            flash != 0,
            Modifier.align(if (flash < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 32.dp),
            enter = scaleIn() + fadeIn(),
            exit = fadeOut(),
        ) {
            Surface(shape = CircleShape, color = Color.Black.copy(alpha = FLASH_ALPHA), contentColor = Color.White) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (flash < 0) Icons.Rounded.FastRewind else Icons.Rounded.FastForward, null)
                    Text("${ctl.skip.toInt()} s", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/**
 * The same controls as a bar under the video, for where nothing can be drawn over it (the web, where the browser
 * draws the video above the app).
 */
@Composable
internal fun ControlBar(c: PlayerCtl) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            SeekBar(c, {}, onVideo = false)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Transport(c, Modifier, big = false, onVideo = false)
                Spacer(Modifier.width(8.dp))
                SilenceButton(c)
                Spacer(Modifier.weight(1f))
                Settings(c)
            }
        }
    }
}

/** Back 10 s, play or pause, forward 10 s. The play button is the one strong shape; it morphs when pressed. */
@Composable
private fun Transport(
    c: PlayerCtl,
    modifier: Modifier,
    big: Boolean,
    onVideo: Boolean,
) {
    val side = if (big) SIDE_BIG else SIDE_SMALL
    val main = if (big) MAIN_BIG else MAIN_SMALL
    val sideColors =
        if (onVideo) {
            IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = Color.Black.copy(alpha = SIDE_ALPHA),
                contentColor = Color.White,
            )
        } else {
            IconButtonDefaults.filledTonalIconButtonColors()
        }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (big) 24.dp else 8.dp)) {
        val sec = c.skip.toInt()
        Tip("Back $sec seconds (J)") {
            FilledTonalIconButton(onClick = { c.seekBy(-c.skip) }, modifier = Modifier.size(side), colors = sideColors) {
                Icon(replayIcon(sec), "Back $sec seconds")
            }
        }
        Box(Modifier.size(main), contentAlignment = Alignment.Center) {
            if (c.buffering && onVideo) {
                LoadingIndicator(Modifier.size(main))
            } else {
                val label = if (c.playing) "Pause" else "Play"
                Tip("$label (Space)") {
                    FilledIconButton(onClick = c.toggle, modifier = Modifier.size(main), shapes = IconButtonDefaults.shapes()) {
                        Icon(if (c.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, label, Modifier.size(main * ICON_SHARE))
                    }
                }
            }
        }
        Tip("Forward $sec seconds (L)") {
            FilledTonalIconButton(onClick = { c.seekBy(c.skip) }, modifier = Modifier.size(side), colors = sideColors) {
                Icon(forwardIcon(sec), "Forward $sec seconds")
            }
        }
    }
}

/** Seek bar with the time; dragging previews the time and seeks on release. */
@Composable
private fun SeekBar(
    c: PlayerCtl,
    onInteract: () -> Unit,
    onVideo: Boolean,
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val max = c.duration.toFloat().coerceAtLeast(1f)
    val slider = remember(max) { SliderState(trackRange = 0f..max) }
    // Follow playback after composition; while dragging the thumb stays where the finger is.
    SideEffect { if (drag == null) slider.value = c.position.toFloat().coerceIn(0f, max) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Slider(
            state = slider,
            onValueChange = {
                drag = it
                slider.value = it
                onInteract()
            },
            onValueChangeFinished = {
                drag?.let { c.seekTo(it.toDouble()) }
                drag = null
            },
            colors =
                if (onVideo) {
                    SliderDefaults.colors(inactiveTrackColor = Color.White.copy(alpha = TRACK_ALPHA))
                } else {
                    SliderDefaults.colors()
                },
            modifier = Modifier.weight(1f),
        )
        Text(
            "${clock(drag?.toDouble() ?: c.position)} / ${clock(c.duration)}",
            style = MaterialTheme.typography.labelLarge,
            color = if (onVideo) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** "Skip silence (2:31)" while the playhead is in a long stretch without speech, like the empty start. */
@Composable
private fun SilenceButton(c: PlayerCtl) {
    val (to, length) = c.silence ?: return
    FilledTonalButton(onClick = { c.seekTo(to) }) { Text("Skip silence (${clock(length)})") }
}

/** Speed, camera or slides view, fullscreen. */
@Composable
private fun Settings(c: PlayerCtl) {
    val content = LocalContentColor.current
    var speed by remember { mutableStateOf(false) }
    Box {
        Tip("Playback speed") {
            TextButton(onClick = { speed = true }, colors = ButtonDefaults.textButtonColors(contentColor = content)) {
                Text(rateLabel(c.rate), style = MaterialTheme.typography.labelLarge)
            }
        }
        DropdownMenu(speed, { speed = false }) {
            RATES.forEach { r ->
                DropdownMenuItem(
                    text = { Text(rateLabel(r)) },
                    onClick = {
                        c.setRate(r)
                        speed = false
                    },
                    trailingIcon = { if (r == c.rate) Icon(Icons.Rounded.Check, "Current") },
                )
            }
        }
    }
    if (c.views.size > 1) {
        var views by remember { mutableStateOf(false) }
        Box {
            Tip("View: ${c.view.kind.label}") {
                IconButton(onClick = { views = true }) { Icon(Icons.Rounded.SwitchVideo, "View: ${c.view.kind.label}") }
            }
            DropdownMenu(views, { views = false }) {
                c.views.forEach { v ->
                    DropdownMenuItem(
                        text = { Text(v.kind.label) },
                        onClick = {
                            c.setView(v)
                            views = false
                        },
                        trailingIcon = { if (v == c.view) Icon(Icons.Rounded.Check, "Current") },
                    )
                }
            }
        }
    }
    val label = if (c.fullscreen) "Exit fullscreen" else "Fullscreen"
    Tip("$label (F)") {
        IconButton(onClick = c.toggleFullscreen) {
            Icon(if (c.fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, label)
        }
    }
}

private fun scrim(top: Boolean): Brush {
    val dark = Color.Black.copy(alpha = SCRIM_ALPHA)
    return Brush.verticalGradient(if (top) listOf(dark, Color.Transparent) else listOf(Color.Transparent, dark))
}

internal fun rateLabel(r: Float) = "$r×".replace(".0×", "×")

internal val WatchView.Kind.label: String
    get() =
        when (this) {
            WatchView.Kind.COMBINED -> "Combined"
            WatchView.Kind.PRESENTATION -> "Slides"
            WatchView.Kind.CAMERA -> "Camera"
        }

internal val RATES = listOf(1f, 1.25f, 1.5f, 1.75f, 2f)

/** The skip icons carry their seconds where Material has one for them. */
private fun replayIcon(sec: Int) =
    when (sec) {
        5 -> Icons.Rounded.Replay5
        10 -> Icons.Rounded.Replay10
        30 -> Icons.Rounded.Replay30
        else -> Icons.Rounded.FastRewind
    }

private fun forwardIcon(sec: Int) =
    when (sec) {
        5 -> Icons.Rounded.Forward5
        10 -> Icons.Rounded.Forward10
        30 -> Icons.Rounded.Forward30
        else -> Icons.Rounded.FastForward
    }

private const val HIDE_AFTER_MS = 3_000L
private const val FLASH_MS = 700L
private const val SCRIM_ALPHA = 0.6f
private const val SIDE_ALPHA = 0.6f
private const val FLASH_ALPHA = 0.5f
private const val TRACK_ALPHA = 0.35f
private const val ICON_SHARE = 0.5f
private val SCRIM_HEIGHT = 120.dp
private val SIDE_BIG = 56.dp
private val SIDE_SMALL = 44.dp
private val MAIN_BIG: Dp = 80.dp
private val MAIN_SMALL: Dp = 56.dp
