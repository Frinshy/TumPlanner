package app.uniplaner.ui

import androidx.compose.foundation.clickable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import app.uniplaner.data.AppModel
import app.uniplaner.shared.model.UnitSource
import app.uniplaner.shared.model.UnitView

/** One Artemis lecture unit: completed mark (sent back to Artemis); tap opens the slides, link or Artemis page. */
@Composable
fun UnitRow(
    model: AppModel,
    u: UnitView,
) {
    val uri = LocalUriHandler.current
    val details =
        listOfNotNull(
            u.source.kind.label,
            u.source.pages?.let { "$it pages" },
        ).joinToString(" · ")
    ListItem(
        modifier = Modifier.clickable { model.openUnit(u) { uri.openUri(it) } },
        leadingContent = { Checkbox(checked = u.completed, onCheckedChange = { model.setCompleted(u, it) }) },
        supportingContent = { Text(details, color = MaterialTheme.colorScheme.onSurfaceVariant) },
    ) { Text(u.source.title) }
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

/** Lectures with their units, newest first. */
fun List<UnitView>.byLecture(): List<Pair<String, List<UnitView>>> =
    groupBy { it.source.lectureId }
        .values
        .sortedByDescending { it.first().source.lectureStart ?: 0 }
        .map { it.first().source.lectureTitle to it }
