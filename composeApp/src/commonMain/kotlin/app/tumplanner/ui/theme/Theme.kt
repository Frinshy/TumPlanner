package app.tumplanner.ui.theme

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
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tumplanner.shared.model.EventKind
import app.tumplanner.ui.resources.Res
import app.tumplanner.ui.resources.roboto_flex
import org.jetbrains.compose.resources.Font

/**
 * Material 3 Expressive: the brand (or wallpaper) colours, the expressive motion scheme, the expressive shape
 * scale (large increased, extra large increased, extra extra large) and a tighter, heavier type scale with its
 * emphasized styles.
 * Every screen takes its tokens from here and from [Dimens]; nothing hard-codes a colour.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppTheme(
    dark: Boolean = isSystemInDarkTheme(),
    /** Use the wallpaper's colours where the platform has them. */
    dynamic: Boolean = true,
    /** Course palette index for the accent instead of TUM blue, when the wallpaper's colours are not used. */
    accent: Int? = null,
    content: @Composable () -> Unit,
) {
    val colors =
        platformColorScheme(dark).takeIf { dynamic }
            ?: (if (dark) DarkColors else LightColors).let { base -> accent?.let { base.withAccent(it, dark) } ?: base }
    SystemBarsAppearance(dark)
    MaterialExpressiveTheme(
        colorScheme = colors,
        motionScheme = MotionScheme.expressive(),
        shapes = Shapes(),
        typography = expressiveType(),
        content = content,
    )
}

/**
 * Roboto Flex, bundled so text looks the same on Android, desktop and web (desktop and web would otherwise use
 * whatever font the system has). One variable file, cut down to its weight axis and Latin, Greek and the symbols
 * the app uses; every weight below is a point on that axis, not a file of its own.
 */
@Composable
private fun robotoFlex(): FontFamily {
    val fonts = FontWeights.map { Font(Res.font.roboto_flex, it) }
    return remember(fonts) { FontFamily(fonts) }
}

private val FontWeights =
    listOf(
        FontWeight.Light,
        FontWeight.Normal,
        FontWeight.Medium,
        FontWeight.SemiBold,
        FontWeight.Bold,
        FontWeight.ExtraBold,
    )

/**
 * The baseline type scale in [robotoFlex] with more character: display and headline styles are heavier and set
 * tighter, so page titles and hero numbers carry the app's voice; the emphasized styles go one weight further
 * still. Body and label styles stay as they are, for reading.
 */
@Composable
private fun expressiveType(): Typography {
    val family = robotoFlex()
    return remember(family) { expressiveType(family) }
}

private fun expressiveType(family: FontFamily): Typography =
    Typography(fontFamily = family).run {
        fun TextStyle.tight(
            weight: FontWeight,
            tracking: Float,
        ) = copy(fontWeight = weight, letterSpacing = tracking.sp)
        copy(
            displayLarge = displayLarge.tight(FontWeight.Medium, -1.2f),
            displayMedium = displayMedium.tight(FontWeight.Medium, -0.8f),
            displaySmall = displaySmall.tight(FontWeight.Medium, -0.5f),
            headlineLarge = headlineLarge.tight(FontWeight.Medium, -0.4f),
            headlineMedium = headlineMedium.tight(FontWeight.Medium, -0.3f),
            headlineSmall = headlineSmall.tight(FontWeight.Medium, -0.2f),
            titleLarge = titleLarge.tight(FontWeight.Medium, -0.1f),
            titleMedium = titleMedium,
            titleSmall = titleSmall,
            bodyLarge = bodyLarge,
            bodyMedium = bodyMedium,
            bodySmall = bodySmall,
            labelLarge = labelLarge,
            labelMedium = labelMedium,
            labelSmall = labelSmall,
            displayLargeEmphasized = displayLargeEmphasized.tight(FontWeight.Bold, -1.4f),
            displayMediumEmphasized = displayMediumEmphasized.tight(FontWeight.Bold, -1.0f),
            displaySmallEmphasized = displaySmallEmphasized.tight(FontWeight.Bold, -0.7f),
            headlineLargeEmphasized = headlineLargeEmphasized.tight(FontWeight.Bold, -0.6f),
            headlineMediumEmphasized = headlineMediumEmphasized.tight(FontWeight.Bold, -0.4f),
            headlineSmallEmphasized = headlineSmallEmphasized.tight(FontWeight.Bold, -0.3f),
            titleLargeEmphasized = titleLargeEmphasized.tight(FontWeight.Bold, -0.2f),
            titleMediumEmphasized = titleMediumEmphasized.tight(FontWeight.SemiBold, 0f),
            titleSmallEmphasized = titleSmallEmphasized,
            bodyLargeEmphasized = bodyLargeEmphasized,
            bodyMediumEmphasized = bodyMediumEmphasized,
            bodySmallEmphasized = bodySmallEmphasized,
            labelLargeEmphasized = labelLargeEmphasized,
            labelMediumEmphasized = labelMediumEmphasized,
            labelSmallEmphasized = labelSmallEmphasized,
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
