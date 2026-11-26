package app.uniplaner.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.uniplaner.shared.model.EventKind

/**
 * Material 3 Expressive: the brand (or wallpaper) colours, the expressive motion scheme, the expressive shape
 * scale (large increased, extra large increased, extra extra large) and the type scale with its emphasized styles.
 * Every screen takes its tokens from here and from [Dimens]; nothing hard-codes a colour.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppTheme(
    dark: Boolean = isSystemInDarkTheme(),
    /** Use the wallpaper's colours where the platform has them. */
    dynamic: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colors = platformColorScheme(dark).takeIf { dynamic } ?: if (dark) DarkColors else LightColors
    SystemBarsAppearance(dark)
    MaterialExpressiveTheme(
        colorScheme = colors,
        motionScheme = MotionScheme.expressive(),
        shapes = Shapes(),
        typography = Typography(),
        content = content,
    )
}

/** The wallpaper-based scheme where the platform has one (Android 12+); null elsewhere. */
@Composable
expect fun platformColorScheme(dark: Boolean): ColorScheme?

/** Light or dark status and navigation bar icons to match the app, not the system, when they differ. */
@Composable
expect fun SystemBarsAppearance(dark: Boolean)

/** Spacing and sizes shared by every screen. */
object Dimens {
    /** Outer margin of lists and cards on phones. */
    val marginCompact = 16.dp

    /** Outer margin inside the content pane on tablets and desktop. */
    val marginWide = 24.dp

    /** Space between the window edge, the rail and the content pane on wide windows. */
    val paneGap = 8.dp

    /** Gap between cards and sections. */
    val gap = 12.dp

    /** Widest a single column of text and lists grows. */
    val readable = 760.dp

    /** Width of the details pane beside a list. */
    val detailPane = 420.dp

    /** Width of a form dialog on wide windows. */
    val dialog = 560.dp
}

/** Container and content colour of a session kind; used for calendar blocks, timeline marks and tags. */
data class KindColors(
    val container: Color,
    val content: Color,
    /** A strong accent for thin marks (the bar beside a row). */
    val accent: Color,
)

@Composable
@ReadOnlyComposable
fun EventKind.colors(): KindColors {
    val c = MaterialTheme.colorScheme
    return when (this) {
        EventKind.LECTURE -> KindColors(c.primaryContainer, c.onPrimaryContainer, c.primary)
        EventKind.TUTORIAL -> KindColors(c.tertiaryContainer, c.onTertiaryContainer, c.tertiary)
        EventKind.EXAM -> KindColors(c.errorContainer, c.onErrorContainer, c.error)
        EventKind.DEADLINE -> KindColors(c.secondaryContainer, c.onSecondaryContainer, c.secondary)
        EventKind.OTHER -> KindColors(c.surfaceContainerHighest, c.onSurface, c.outline)
    }
}
