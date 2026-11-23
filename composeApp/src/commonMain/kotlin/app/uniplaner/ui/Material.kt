@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import app.uniplaner.data.AppModel
import app.uniplaner.shared.model.UnitSource
import app.uniplaner.shared.model.UnitView

/** One Artemis lecture unit: completed mark (sent back to Artemis); tap opens the slides, link or Artemis page. */
@Composable
fun UnitRow(
    model: AppModel,
    u: UnitView,
    shapes: ListItemShapes,
) {
    val uri = LocalUriHandler.current
    val details =
        listOfNotNull(
            u.source.kind.label,
            u.source.pages?.let { "$it pages" },
        ).joinToString(" · ")
    SegmentedListItem(
        onClick = { model.openUnit(u) { uri.openUri(it) } },
        shapes = shapes,
        colors = groupColors(),
        leadingContent = { Checkbox(checked = u.completed, onCheckedChange = { model.setCompleted(u, it) }) },
        supportingContent = { Text(details, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        trailingContent = { Icon(u.source.kind.icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
    ) { Text(u.source.title, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

val UnitSource.Kind.label: String
    get() =
        when (this) {
            UnitSource.Kind.SLIDES -> "Slides (PDF)"
            UnitSource.Kind.TEXT -> "Text"
            UnitSource.Kind.LINK -> "Link"
            UnitSource.Kind.VIDEO -> "Video"
            UnitSource.Kind.OTHER -> "Artemis"
        }

private val UnitSource.Kind.icon: ImageVector
    get() =
        when (this) {
            UnitSource.Kind.SLIDES -> Icons.Rounded.Description
            UnitSource.Kind.TEXT -> Icons.AutoMirrored.Rounded.Article
            UnitSource.Kind.LINK -> Icons.Rounded.Link
            UnitSource.Kind.VIDEO -> Icons.Rounded.PlayCircle
            UnitSource.Kind.OTHER -> Icons.AutoMirrored.Rounded.OpenInNew
        }

/** Lectures with their units, newest first. */
fun List<UnitView>.byLecture(): List<Pair<String, List<UnitView>>> =
    groupBy { it.source.lectureId }
        .values
        .sortedByDescending { it.first().source.lectureStart ?: 0 }
        .map { it.first().source.lectureTitle to it }
