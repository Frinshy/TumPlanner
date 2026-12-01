@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/*
 * The app's motion vocabulary on top of the expressive motion scheme: surfaces give a little under the finger and
 * spring back, shapes arrive with a turn, choices answer with a tick.
 */

/** Pressed surfaces shrink a little and spring back on release: the expressive "squish". */
@Composable
fun Modifier.squish(
    interaction: InteractionSource,
    pressedScale: Float = SQUISH,
): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) pressedScale else 1f,
        MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "squish",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Grows in from nothing with a quarter turn, once, when first shown: for the shapes of empty states. */
@Composable
fun Modifier.springIn(): Modifier {
    val progress = remember { Animatable(0f) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(Unit) { progress.animateTo(1f, spec) }
    return graphicsLayer {
        val p = progress.value
        scaleX = p
        scaleY = p
        rotationZ = (1f - p) * SPRING_IN_TURN
    }
}

/** Haptic answers to choices; silent where the platform has no haptics (desktop, most browsers). */
class Haptics internal constructor(
    private val perform: (HapticFeedbackType) -> Unit,
) {
    /** One of a few options picked: a view, a filter, a tab. */
    fun tick() = perform(HapticFeedbackType.SegmentTick)

    /** A switch or check turned on or off. */
    fun toggle(on: Boolean) = perform(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)

    /** Something done for good: a task completed, a form saved. */
    fun confirm() = perform(HapticFeedbackType.Confirm)
}

@Composable
fun rememberHaptics(): Haptics {
    val feedback = LocalHapticFeedback.current
    return remember(feedback) { Haptics(feedback::performHapticFeedback) }
}

private const val SQUISH = 0.96f
private const val SPRING_IN_TURN = -60f
