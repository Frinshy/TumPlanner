@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import app.tumplanner.ui.theme.CourseHues
import app.tumplanner.ui.theme.courseColors
import app.tumplanner.ui.theme.stableHash

/** A small label on a tonal container: a session's kind, where a task comes from. */
@Composable
fun Tag(
    text: String,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Surface(shape = CircleShape, color = container, contentColor = content) {
        Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
    }
}

/** An icon on one of the expressive shapes (cookie, clover, burst). */
@Composable
fun ShapeIcon(
    icon: ImageVector,
    shape: RoundedPolygon,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    rotation: Float = 0f,
) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer { rotationZ = rotation }
                .clip(shape.toShape())
                .background(container),
        )
        Icon(icon, null, tint = content, modifier = Modifier.size(size * ICON_SHARE))
    }
}

/** Short text (a course abbreviation, a lecture number) on an expressive shape. */
@Composable
fun ShapeLabel(
    text: String,
    shape: RoundedPolygon,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
) {
    Box(modifier.size(size).clip(shape.toShape()).background(container), contentAlignment = Alignment.Center) {
        Text(
            text.take(MAX_LABEL),
            style = if (text.length <= 3) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = content,
            maxLines = 1,
        )
    }
}

/** The badge shapes courses cycle through, so neighbouring courses are easy to tell apart. */
private val CourseShapes: List<RoundedPolygon>
    get() =
        listOf(
            MaterialShapes.Cookie9Sided,
            MaterialShapes.Clover4Leaf,
            MaterialShapes.Sunny,
            MaterialShapes.Cookie6Sided,
            MaterialShapes.SoftBurst,
            MaterialShapes.Pentagon,
            MaterialShapes.Gem,
            MaterialShapes.Flower,
        )

/** Stable shape and colours per course. */
class CourseBadge(
    val shape: RoundedPolygon,
    val container: Color,
    val content: Color,
)

@Composable
fun courseBadge(id: String): CourseBadge {
    val colors = courseColors(id)
    val h = stableHash(id)
    return CourseBadge(CourseShapes[h / CourseHues.size % CourseShapes.size], colors.container, colors.content)
}

/** A course's badge with [text] on it. */
@Composable
fun CourseMark(
    courseId: String,
    text: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
) {
    val b = courseBadge(courseId)
    ShapeLabel(text, b.shape, b.container, b.content, modifier, size)
}

/** First letter of the account on a cookie shape. */
@Composable
fun Avatar(
    email: String?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .clip(MaterialShapes.Cookie9Sided.toShape())
            .background(MaterialTheme.colorScheme.primary)
            .semantics { contentDescription = "Settings and connections" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            email?.firstOrNull()?.uppercase() ?: "?",
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

private const val ICON_SHARE = 0.5f

private const val MAX_LABEL = 5
