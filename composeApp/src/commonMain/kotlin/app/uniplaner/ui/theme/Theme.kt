package app.uniplaner.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.uniplaner.shared.model.EventKind

/** All design tokens (colours, shapes, type, motion) live in this package. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppTheme(
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = platformColorScheme(dark) ?: if (dark) DarkColors else LightColors
    MaterialExpressiveTheme(
        colorScheme = colors,
        motionScheme = MotionScheme.expressive(),
        shapes = AppShapes,
        typography = appTypography(),
        content = content,
    )
}

/** The wallpaper-based scheme where the platform has one (Android 12+); null elsewhere. */
@Composable
expect fun platformColorScheme(dark: Boolean): ColorScheme?

private val AppShapes =
    Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(24.dp),
        extraLarge = RoundedCornerShape(32.dp),
    )

/** Default type scale with heavier titles: headers carry the hierarchy, body text stays light. */
@Composable
private fun appTypography(): Typography {
    val base = Typography()
    return base.copy(
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold),
        displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Bold),
    )
}

/** Container and content colour of a session kind; used for calendar blocks, timeline dots and badges. */
data class KindColors(
    val container: Color,
    val content: Color,
)

@Composable
@ReadOnlyComposable
fun EventKind.colors(): KindColors {
    val c = MaterialTheme.colorScheme
    return when (this) {
        EventKind.LECTURE -> KindColors(c.primaryContainer, c.onPrimaryContainer)
        EventKind.TUTORIAL -> KindColors(c.tertiaryContainer, c.onTertiaryContainer)
        EventKind.EXAM -> KindColors(c.errorContainer, c.onErrorContainer)
        EventKind.DEADLINE -> KindColors(c.secondaryContainer, c.onSecondaryContainer)
        EventKind.OTHER -> KindColors(c.surfaceContainerHighest, c.onSurface)
    }
}
