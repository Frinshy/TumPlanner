package app.tumplanner.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import app.tumplanner.shared.model.EventKind

/**
 * The course palette: ten hues far enough apart to tell courses apart at a glance, even with a wallpaper-based
 * theme. Each is a Material tonal triple (container tone 90 / 30, content 10 / 90, accent 40 / 80) and is pulled a
 * little towards the theme's own colours, so they sit together with the rest of the app. Red is left out: it means
 * "error" and "exam".
 */
class CourseHue internal constructor(
    val name: String,
    private val light: Triple<Long, Long, Long>,
    private val dark: Triple<Long, Long, Long>,
) {
    internal fun tones(dark: Boolean) = if (dark) this.dark else light
}

val CourseHues =
    listOf(
        CourseHue("Blue", Triple(0xFFDCE1FF, 0xFF00174B, 0xFF3D5BA9), Triple(0xFF24428F, 0xFFDCE1FF, 0xFFB5C4FF)),
        CourseHue("Teal", Triple(0xFF9EF2E4, 0xFF00201C, 0xFF006A60), Triple(0xFF005048, 0xFF9EF2E4, 0xFF82D5C8)),
        CourseHue("Green", Triple(0xFFC4EFA9, 0xFF0E2000, 0xFF3E6A25), Triple(0xFF26510F, 0xFFC4EFA9, 0xFFA8D38F)),
        CourseHue("Yellow", Triple(0xFFFFDF9E, 0xFF261A00, 0xFF7A5900), Triple(0xFF5C4300, 0xFFFFDF9E, 0xFFF3BF48)),
        CourseHue("Orange", Triple(0xFFFFDBC8, 0xFF321200, 0xFF9A4600), Triple(0xFF763400, 0xFFFFDBC8, 0xFFFFB68A)),
        CourseHue("Pink", Triple(0xFFFFD8E8, 0xFF3B0726, 0xFF9C3D74), Triple(0xFF7E255B, 0xFFFFD8E8, 0xFFFFAFD6)),
        CourseHue("Purple", Triple(0xFFF0DBFF, 0xFF2C0051, 0xFF7E42B8), Triple(0xFF64289E, 0xFFF0DBFF, 0xFFDDB8FF)),
        CourseHue("Cyan", Triple(0xFFC3E8FF, 0xFF001E2D, 0xFF00658E), Triple(0xFF004C6C, 0xFFC3E8FF, 0xFF7DD0FF)),
        CourseHue("Olive", Triple(0xFFE2E5A0, 0xFF1B1D00, 0xFF5E6300), Triple(0xFF464A00, 0xFFE2E5A0, 0xFFC6C987)),
        CourseHue("Slate", Triple(0xFFD6E3F7, 0xFF0F1D2A, 0xFF4F5F72), Triple(0xFF374759, 0xFFD6E3F7, 0xFFB7C7DB)),
    )

/**
 * [this] with the primary and secondary roles from palette entry [index]: the user's accent colour instead of TUM
 * blue. Surfaces, errors and the tertiary colour stay, so the rest of the app looks the same.
 */
internal fun ColorScheme.withAccent(
    index: Int,
    dark: Boolean,
): ColorScheme {
    val hue = CourseHues[index.mod(CourseHues.size)]
    val (container, onContainer, accent) = hue.tones(dark).let { (a, b, c) -> Triple(Color(a), Color(b), Color(c)) }
    val (lightContainer, lightOn, lightAccent) = hue.tones(false).let { (a, b, c) -> Triple(Color(a), Color(b), Color(c)) }
    val (darkContainer, _, darkAccent) = hue.tones(true).let { (a, b, c) -> Triple(Color(a), Color(b), Color(c)) }
    val onAccent = if (dark) darkContainer else Color(WHITE)
    return copy(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = container,
        onPrimaryContainer = onContainer,
        inversePrimary = if (dark) lightAccent else darkAccent,
        surfaceTint = accent,
        // Secondary: the same hue, quieter, as Material derives it from one seed.
        secondary = lerp(accent, onSurfaceVariant, QUIET),
        onSecondary = onAccent,
        secondaryContainer = lerp(container, surfaceContainerHigh, QUIET),
        onSecondaryContainer = onContainer,
        // Fixed roles keep their light tones in both themes.
        primaryFixed = lightContainer,
        primaryFixedDim = lerp(lightContainer, lightAccent, DIM),
        onPrimaryFixed = lightOn,
        onPrimaryFixedVariant = lightAccent,
        secondaryFixed = lerp(lightContainer, Color(WHITE), QUIET),
        secondaryFixedDim = lerp(lightContainer, lightAccent, DIM / 2),
        onSecondaryFixed = lightOn,
        onSecondaryFixedVariant = lightAccent,
    )
}

private const val WHITE = 0xFFFFFFFF
private const val QUIET = 0.4f
private const val DIM = 0.3f

/** Course id to the palette index the user picked. Provided by the app shell from the synced courses. */
val LocalCourseColors = compositionLocalOf<Map<String, Int>> { emptyMap() }

/** The palette index of a course: the user's pick, else a stable one from its id. */
@Composable
@ReadOnlyComposable
fun courseHueIndex(id: String): Int =
    LocalCourseColors.current[id]?.takeIf { it in CourseHues.indices } ?: (stableHash(id) % CourseHues.size)

internal fun stableHash(id: String): Int = id.hashCode().let { if (it == Int.MIN_VALUE) 0 else kotlin.math.abs(it) }

/** Container, content and accent of palette entry [index], harmonised with the current theme. */
@Composable
@ReadOnlyComposable
fun courseColors(index: Int): KindColors {
    val c = MaterialTheme.colorScheme
    val dark = c.surface.luminance() < DARK_SURFACE
    val (bg, fg, accent) = CourseHues[index.mod(CourseHues.size)].tones(dark)
    return KindColors(
        lerp(Color(bg), c.primaryContainer, HARMONIZE),
        Color(fg),
        lerp(Color(accent), c.primary, HARMONIZE),
    )
}

/** Colours of a course by its id. */
@Composable
@ReadOnlyComposable
fun courseColors(id: String): KindColors = courseColors(courseHueIndex(id))

/** How far each course colour leans towards the theme; enough to belong, not enough to look alike. */
private const val HARMONIZE = 0.12f
private const val DARK_SURFACE = 0.5f

/**
 * A session's colours: its course's colour for lectures and tutorials (so the week reads by course), the error
 * colours for exams (rare, and they must stand out), and the kind's colours for the rest or without a course.
 */
@Composable
@ReadOnlyComposable
fun eventColors(
    kind: EventKind,
    courseId: String?,
): KindColors =
    when {
        courseId != null && (kind == EventKind.LECTURE || kind == EventKind.TUTORIAL) -> courseColors(courseId)
        else -> kind.colors()
    }
