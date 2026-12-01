@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.data.Semester
import app.tumplanner.data.ThemeMode
import app.tumplanner.shared.BuildInfo
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.SwitchRow
import app.tumplanner.ui.components.groupColors
import app.tumplanner.ui.theme.CourseHues
import app.tumplanner.ui.theme.courseColors
import app.tumplanner.ui.theme.platformColorScheme
import kotlinx.coroutines.launch

/** Per device: light, dark or the system's theme; on Android 12+ also the wallpaper's colours. */
@Composable
internal fun AppearanceSettings(model: AppModel) {
    val look by model.appearance.collectAsState()
    // Only offered where the platform has wallpaper colours.
    val hasDynamic = platformColorScheme(false) != null
    // The accent only shows where the wallpaper's colours are not used.
    val accentShown = !hasDynamic || !look.dynamicColor
    val rows = 1 + (if (hasDynamic) 1 else 0) + (if (accentShown) 1 else 0)
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        SegmentedListItem(
            shapes = ListItemDefaults.segmentedShapes(0, rows),
            colors = groupColors(),
            supportingContent = {
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    val modes = ThemeMode.entries
                    modes.forEachIndexed { i, mode ->
                        ToggleButton(
                            checked = look.theme == mode,
                            onCheckedChange = { model.setAppearance(look.copy(theme = mode)) },
                            modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                            shapes =
                                when (i) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    modes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                },
                        ) {
                            Text(
                                when (mode) {
                                    ThemeMode.SYSTEM -> "System"
                                    ThemeMode.LIGHT -> "Light"
                                    ThemeMode.DARK -> "Dark"
                                },
                            )
                        }
                    }
                }
            },
        ) { Text("Theme") }
        if (hasDynamic) {
            SwitchRow(
                "Wallpaper colours",
                look.dynamicColor,
                { model.setAppearance(look.copy(dynamicColor = it)) },
                ListItemDefaults.segmentedShapes(1, rows),
                "Off uses TumPlanner's own colour below. Course colours stay the same.",
            )
        }
        if (accentShown) {
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(rows - 1, rows),
                colors = groupColors(),
                supportingContent = {
                    FlowRow(
                        Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AccentSwatch(null, look.accent == null) { model.setAppearance(look.copy(accent = null)) }
                        CourseHues.indices.forEach { i -> AccentSwatch(i, look.accent == i) { model.setAppearance(look.copy(accent = i)) } }
                    }
                },
            ) { Text("Accent colour") }
        }
    }
}

/** A round swatch of an accent: [index] into the course palette, or null for TUM blue. */
@Composable
private fun AccentSwatch(
    index: Int?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val color = index?.let { courseColors(it).accent } ?: TUM_BLUE
    val name = index?.let { CourseHues[it].name } ?: "TUM blue"
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(color)
            .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
            .selectable(selected, onClick = onClick, role = Role.RadioButton)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.surface)
    }
}

private val TUM_BLUE = Color(0xFF3070B3)

/** This app's build and the server's, so a bug report can say which ones were running; plus who made it and where. */
@Composable
internal fun AboutSettings(model: AppModel) {
    val server by model.server.collectAsState()
    // Null while asking; Unknown when the server did not answer or predates /version.
    val serverVersion by produceState<String?>(null, server) {
        value = model.serverVersion()?.let { versionText(it.version, it.commit) } ?: "Unknown"
    }
    val uri = LocalUriHandler.current
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        SegmentedListItem(
            shapes = ListItemDefaults.segmentedShapes(0, ABOUT_ROWS),
            colors = groupColors(),
            leadingContent = { Icon(Icons.Rounded.Info, null) },
            supportingContent = { Text(versionText(BuildInfo.VERSION, BuildInfo.COMMIT)) },
        ) { Text("App version") }
        SegmentedListItem(
            shapes = ListItemDefaults.segmentedShapes(1, ABOUT_ROWS),
            colors = groupColors(),
            leadingContent = { Icon(Icons.Rounded.Dns, null) },
            supportingContent = {
                Text("${serverVersion ?: "Checking…"} · $server", maxLines = 2, overflow = TextOverflow.Ellipsis)
            },
        ) { Text("Server version") }
        SegmentedListItem(
            shapes = ListItemDefaults.segmentedShapes(2, ABOUT_ROWS),
            colors = groupColors(),
            leadingContent = { Icon(Icons.Rounded.Person, null) },
            supportingContent = { Text(AUTHOR) },
        ) { Text("Author") }
        SegmentedListItem(
            selected = false,
            onClick = { uri.openUri(REPO_URL) },
            shapes = ListItemDefaults.segmentedShapes(3, ABOUT_ROWS),
            colors = groupColors(),
            leadingContent = { Icon(Icons.Rounded.Code, null) },
            trailingContent = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Open on GitHub") },
            supportingContent = { Text(REPO_URL.removePrefix("https://"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        ) { Text("Source code") }
    }
}

private const val ABOUT_ROWS = 4

private const val AUTHOR = "Frinshy"

private const val REPO_URL = "https://github.com/Frinshy/TumPlanner"

private fun versionText(
    version: String,
    commit: String,
) = if (commit.isEmpty()) version else "$version ($commit)"

/** Only this semester in the lists; synced. Moves on by itself when the next semester starts. */
@Composable
internal fun SemesterSetting(model: AppModel) {
    val on by model.semesterOnly.collectAsState()
    val semester = Semester.current(Fmt.now())
    SwitchRow(
        "Only ${semester.name}",
        on,
        model::setSemesterOnly,
        ListItemDefaults.segmentedShapes(0, 1),
        "Courses, tasks and recordings of earlier semesters leave the lists; nothing is deleted and the calendar " +
            "keeps its history. Moves on to the next semester by itself.",
    )
}

/** One JSON file with everything the user owns, and merging one back in. */
@Composable
internal fun BackupSettings(model: AppModel) {
    val files = rememberFilePorter()
    val scope = rememberCoroutineScope()
    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(0, 1),
        colors = groupColors(),
        supportingContent = {
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Your own tasks and events, marks, notes, grades, study time and settings as one file. What " +
                        "TUMonline, Moodle, Artemis and TUM Live bring comes back by itself. Importing adds to what is " +
                        "here and never deletes.",
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        scope.launch { files.save("tumplanner-backup-${Fmt.today()}.json", model.exportBackup()) }
                    }) { Text("Export") }
                    OutlinedButton(onClick = { files.open(model::importBackup) }) { Text("Import") }
                }
            }
        },
    ) { Text("Backup") }
}
