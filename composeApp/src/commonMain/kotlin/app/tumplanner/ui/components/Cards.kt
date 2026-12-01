@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon

/** Nothing to show: a soft shape with an icon, then a short line. */
@Composable
fun Empty(
    text: String,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        icon?.let {
            ShapeIcon(
                it,
                MaterialShapes.Cookie9Sided,
                MaterialTheme.colorScheme.secondaryContainer,
                MaterialTheme.colorScheme.onSecondaryContainer,
                Modifier.springIn(),
                size = 96.dp,
            )
        }
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * The one highlight of a screen (the session now, degree progress, a problem to fix): a large tonal card with an
 * expressive shape in its corner.
 */
@Composable
fun HeroCard(
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    decoration: ImageVector? = null,
    shape: RoundedPolygon = MaterialShapes.Cookie12Sided,
    onClick: (() -> Unit)? = null,
    body: @Composable ColumnScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motion = MaterialTheme.motionScheme
    // Pressed, the corners tighten and the decoration turns: the card answers the finger, not just a ripple.
    val corner by animateDpAsState(if (pressed) HERO_CORNER_PRESSED else HERO_CORNER, motion.fastSpatialSpec(), label = "corner")
    val turn by animateFloatAsState(
        if (pressed) DECOR_ROTATION + DECOR_PRESS_TURN else DECOR_ROTATION,
        motion.defaultSpatialSpec(),
        label = "turn",
    )
    val inner: @Composable () -> Unit = {
        Box {
            decoration?.let {
                ShapeIcon(
                    it,
                    shape,
                    content.copy(alpha = DECOR_ALPHA),
                    content.copy(alpha = DECOR_ICON_ALPHA),
                    // In the corner and partly cut off by the card, so it never sits under the text.
                    Modifier.align(Alignment.BottomEnd).offset(x = 28.dp, y = 28.dp),
                    size = 160.dp,
                    rotation = turn,
                )
            }
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = body)
        }
    }
    val m = modifier.fillMaxWidth()
    val cardShape = RoundedCornerShape(corner)
    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = cardShape,
            color = container,
            contentColor = content,
            interactionSource = interaction,
            modifier = m.squish(interaction, HERO_SQUISH),
        ) {
            inner()
        }
    } else {
        Surface(shape = cardShape, color = container, contentColor = content, modifier = m) { inner() }
    }
}

/** A message with one action: something to set up (primary) or to fix (error). */
@Composable
fun Banner(
    title: String,
    text: String,
    icon: ImageVector,
    action: String,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    onAction: () -> Unit,
) {
    Surface(shape = MaterialTheme.shapes.largeIncreased, color = container, contentColor = content, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ShapeIcon(icon, MaterialShapes.Cookie9Sided, content, container, size = 48.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
                Text(text, style = MaterialTheme.typography.bodyMedium)
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(containerColor = content, contentColor = container),
                    modifier = Modifier.padding(top = 8.dp),
                ) { Text(action) }
            }
        }
    }
}

/** A number with its label; tappable when it leads somewhere. */
@Composable
fun StatTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accent: Color = MaterialTheme.colorScheme.primary,
    /** Icon, number and label in one row: for a column of tiles beside a hero. */
    horizontal: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val labelText: @Composable () -> Unit = {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    val body: @Composable () -> Unit = {
        if (horizontal) {
            Row(
                Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                icon?.let { ShapeIcon(it, MaterialShapes.Cookie9Sided, accent.copy(alpha = TILE_ICON_ALPHA), accent, size = 44.dp) }
                Text(value, style = MaterialTheme.typography.headlineMediumEmphasized, color = accent, maxLines = 1)
                labelText()
            }
        } else {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                icon?.let { Icon(it, null, tint = accent, modifier = Modifier.size(20.dp)) }
                Text(value, style = MaterialTheme.typography.headlineMediumEmphasized, color = accent, maxLines = 1)
                labelText()
            }
        }
    }
    val color = MaterialTheme.colorScheme.surfaceContainer
    if (onClick != null) {
        val interaction = remember { MutableInteractionSource() }
        Surface(
            onClick = onClick,
            shape = MaterialTheme.shapes.largeIncreased,
            color = color,
            interactionSource = interaction,
            modifier = modifier.squish(interaction),
        ) { body() }
    } else {
        Surface(shape = MaterialTheme.shapes.largeIncreased, color = color, modifier = modifier) { body() }
    }
}

private const val TILE_ICON_ALPHA = 0.16f

private const val DECOR_ALPHA = 0.10f

private const val DECOR_ICON_ALPHA = 0.25f

private const val DECOR_ROTATION = 12f

private const val DECOR_PRESS_TURN = 30f

private const val HERO_SQUISH = 0.98f

private val HERO_CORNER = 32.dp

private val HERO_CORNER_PRESSED = 20.dp

/**
 * Warns that the connection to the server is plain http ([app.tumplanner.data.AppModel.unencrypted]). Fine on a home
 * network you trust; on public or shared Wi-Fi others could read the password and data, or swap the sign-in page.
 */
@Composable
fun UnencryptedNotice(modifier: Modifier = Modifier) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.LockOpen, null)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Connection not encrypted", style = MaterialTheme.typography.titleSmall)
                Text(
                    "This server is reached over http://, not https://. Your password and data travel readable by others " +
                        "on the same network. Only use it on a network you trust, such as your home Wi-Fi, or ask the " +
                        "server's admin for an https:// address.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
