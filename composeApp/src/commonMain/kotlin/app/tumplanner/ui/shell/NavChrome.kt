@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoundEffect
import androidx.compose.ui.platform.SoundEffect
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.shared.model.OVERDUE_WINDOW_MS
import app.tumplanner.shared.model.recentlyOverdue
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.Tip

internal class FabSpec(
    val label: String,
    val onClick: () -> Unit,
)

/** Counts shown on the navigation: tasks overdue (recently, see [OVERDUE_WINDOW_MS]). */
@Composable
internal fun navBadges(model: AppModel): Map<Dest, Int> {
    val tasks by model.tasks.collectAsState()
    val now = Fmt.now()
    val overdue = tasks.count { it.recentlyOverdue(now) }
    return if (overdue > 0) mapOf(Dest.TASKS to overdue) else emptyMap()
}

@Composable
private fun NavIcon(
    d: Dest,
    selected: Boolean,
    badge: Int?,
) {
    BadgedBox(badge = { badge?.let { Badge { Text(if (it > MAX_BADGE) "$MAX_BADGE+" else "$it") } } }) {
        Icon(if (selected) d.selectedIcon else d.icon, if (badge != null) "$badge overdue" else null)
    }
}

/**
 * Phones: the Material 3 Expressive (flexible) navigation bar, docked at the bottom, one labelled item per tab.
 * Tab switches are silent; Compose's clickable would otherwise play the system click sound.
 */
@Composable
internal fun AppNavBar(
    dest: Dest,
    badges: Map<Dest, Int>,
    onSelect: (Dest) -> Unit,
) {
    CompositionLocalProvider(LocalSoundEffect provides Silent) {
        ShortNavigationBar {
            Dest.entries.forEach { d ->
                ShortNavigationBarItem(
                    selected = d == dest,
                    onClick = { onSelect(d) },
                    icon = { NavIcon(d, d == dest, badges[d]) },
                    label = { Text(d.label) },
                )
            }
        }
    }
}

private object Silent : SoundEffect {
    override fun playClickSound() = Unit
}

/** Phones: the tab's create button above the navigation bar. It scales in and out; the bar never moves. */
@Composable
internal fun ShellFab(fab: FabSpec?) {
    // Kept after the tab loses its button, so the exit animation still has a label to show.
    var last by remember { mutableStateOf(fab) }
    if (fab != null) last = fab
    AnimatedVisibility(visible = fab != null, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
        last?.let { f ->
            Tip("${f.label} (${Shortcuts.label("N")})") {
                ExtendedFloatingActionButton(
                    text = { Text(f.label) },
                    icon = { Icon(Icons.Rounded.Add, null) },
                    onClick = f.onClick,
                )
            }
        }
    }
}

/**
 * Tablets and desktop: the navigation rail on the window background, always collapsed (labels under the icons),
 * with the create button on top.
 */
@Composable
internal fun AppRail(
    dest: Dest?,
    badges: Map<Dest, Int>,
    onSelect: (Dest) -> Unit,
    fab: FabSpec?,
    progressOpen: Boolean,
    onProgress: () -> Unit,
) {
    WideNavigationRail(
        colors = WideNavigationRailDefaults.colors(containerColor = Color.Transparent),
        header = {
            // Fixed height, so the items do not jump between tabs with and without a create button.
            Box(Modifier.padding(start = 20.dp).height(56.dp)) {
                fab?.let {
                    Tip("${it.label} (${Shortcuts.label("N")})") {
                        FloatingActionButton(
                            onClick = it.onClick,
                            // Inside the rail the FAB rests flat.
                            elevation = FloatingActionButtonDefaults.bottomAppBarFabElevation(),
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                        ) { Icon(Icons.Rounded.Add, it.label) }
                    }
                }
            }
        },
    ) {
        Dest.entries.forEach { d ->
            WideNavigationRailItem(
                selected = d == dest,
                onClick = { onSelect(d) },
                icon = { NavIcon(d, d == dest, badges[d]) },
                label = { Text(d.label) },
                railExpanded = false,
            )
        }
        // Progress is a page, not a tab, but on wide windows it earns a place: ECTS and grades are worth a glance.
        HorizontalDivider(Modifier.padding(horizontal = 28.dp, vertical = 8.dp).width(40.dp))
        WideNavigationRailItem(
            selected = progressOpen,
            onClick = onProgress,
            icon = { Icon(if (progressOpen) Icons.Rounded.Insights else Icons.Outlined.Insights, null) },
            label = { Text("Progress") },
            railExpanded = false,
        )
    }
}

private const val MAX_BADGE = 99
