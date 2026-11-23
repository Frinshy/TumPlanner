@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuOpen
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.FloatingToolbarExitDirection
import androidx.compose.material3.FloatingToolbarScrollBehavior
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import kotlinx.coroutines.launch

/**
 * The four places of the app. Settings, connections and account sit behind the avatar on every tab;
 * progress and course pages open from Courses.
 */
internal enum class Dest(
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
    /** What the floating action button creates on this tab; null for none. */
    val create: String? = null,
) {
    TODAY("Today", Icons.Outlined.Today, Icons.Filled.Today),
    CALENDAR("Calendar", Icons.Outlined.CalendarMonth, Icons.Filled.CalendarMonth, "New event"),
    TASKS("Tasks", Icons.Outlined.TaskAlt, Icons.Filled.TaskAlt, "New task"),
    COURSES("Courses", Icons.Outlined.School, Icons.Filled.School),
}

@Composable
fun MainScreen(model: AppModel) {
    var dest by rememberSaveable { mutableStateOf(Dest.TODAY) }
    val pages =
        rememberSaveable(saver = listSaver(save = { it.toList() }, restore = { it.toMutableStateList() })) {
            mutableStateListOf<String>()
        }
    val navigator = remember(pages) { Navigator(pages) }
    // The tab whose "create" the FAB asked for; the tab opens its editor and clears it.
    var creating by remember { mutableStateOf<Dest?>(null) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(model) { model.messages.collect { snackbar.showSnackbar(it) } }
    val tabs = rememberSaveableStateHolder()
    if (pages.isEmpty() && dest != Dest.TODAY) SystemBack { dest = Dest.TODAY }

    CompositionLocalProvider(LocalNavigator provides navigator) {
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            val wide = maxWidth >= WIDE
            val expandedRail = maxWidth >= EXPANDED
            val fab = dest.create?.let { label -> FabSpec(label) { creating = dest } }
            val toolbarScroll = FloatingToolbarDefaults.exitAlwaysScrollBehavior(FloatingToolbarExitDirection.Bottom)
            Row(Modifier.fillMaxSize()) {
                if (wide) AppRail(dest, { dest = it }, fab, expandedAtStart = expandedRail)
                Box(Modifier.weight(1f).fillMaxHeight().let { if (wide) it else it.nestedScroll(toolbarScroll) }) {
                    CompositionLocalProvider(LocalNavBarPadding provides if (wide) 0.dp else NAV_SPACE) {
                        AnimatedContent(
                            dest,
                            transitionSpec = {
                                (fadeIn(tween(FADE_MS, delayMillis = FADE_MS / 2)) + scaleIn(initialScale = TAB_SCALE))
                                    .togetherWith(fadeOut(tween(FADE_MS / 2)))
                            },
                            label = "tab",
                        ) { d ->
                            tabs.SaveableStateProvider(d.name) {
                                val create = creating == d
                                val done = { creating = null }
                                when (d) {
                                    Dest.TODAY -> TodayScreen(model)
                                    Dest.CALENDAR -> CalendarScreen(model, create, done)
                                    Dest.TASKS -> TasksScreen(model, create, done)
                                    Dest.COURSES -> CoursesScreen(model)
                                }
                            }
                        }
                    }
                    if (!wide) {
                        FloatingNavBar(
                            dest,
                            { dest = it },
                            fab,
                            toolbarScroll,
                            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
                        )
                    }
                    SnackbarHost(
                        snackbar,
                        Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (wide) 16.dp else NAV_SPACE),
                    )
                }
            }
            // Registered after the tab one, so it wins while a page is open.
            if (pages.isNotEmpty()) SystemBack(navigator::back)
            // Pages cover the tabs, the navigation included, and slide in from the side.
            AnimatedContent(
                pages.lastOrNull(),
                transitionSpec = {
                    // A push keeps the old page in the stack; a pop removed it.
                    val forward = initialState == null || initialState in pages
                    if (forward) {
                        (slideInHorizontally { it / 3 } + fadeIn()).togetherWith(fadeOut(tween(FADE_MS)))
                    } else {
                        fadeIn(tween(FADE_MS)).togetherWith(slideOutHorizontally { it / 3 } + fadeOut())
                    }
                },
                label = "page",
            ) { route ->
                if (route == null) return@AnimatedContent
                Surface(Modifier.fillMaxSize()) {
                    when {
                        route == Navigator.SETTINGS -> SettingsScreen(model, navigator::back)
                        route == Navigator.PROGRESS -> ProgressScreen(model, navigator::back)
                        route.startsWith(Navigator.COURSE) ->
                            CourseScreen(model, route.removePrefix(Navigator.COURSE), navigator::back)
                    }
                }
            }
        }
    }
}

private class FabSpec(
    val label: String,
    val onClick: () -> Unit,
)

/**
 * Phones: a floating pill with the four tabs, the selected one showing its label, and the tab's create
 * button next to it. Scrolling down tucks it away, scrolling up brings it back.
 */
@Composable
private fun FloatingNavBar(
    dest: Dest,
    onSelect: (Dest) -> Unit,
    fab: FabSpec?,
    scroll: FloatingToolbarScrollBehavior,
    modifier: Modifier,
) {
    val items: @Composable RowScope.() -> Unit = {
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Dest.entries.forEach { d -> NavPill(d, d == dest) { onSelect(d) } }
        }
    }
    val colors =
        FloatingToolbarDefaults.standardFloatingToolbarColors(
            toolbarContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
    if (fab != null) {
        HorizontalFloatingToolbar(
            expanded = true,
            floatingActionButton = {
                FloatingToolbarDefaults.VibrantFloatingActionButton(onClick = fab.onClick) { Icon(Icons.Rounded.Add, fab.label) }
            },
            modifier = modifier,
            colors = colors,
            scrollBehavior = scroll,
            content = items,
        )
    } else {
        HorizontalFloatingToolbar(expanded = true, modifier = modifier, colors = colors, scrollBehavior = scroll, content = items)
    }
}

/** One tab in the floating bar: an icon, growing into icon and label when selected. */
@Composable
private fun NavPill(
    d: Dest,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val container by animateColorAsState(if (selected) c.primary else Color.Transparent, label = "pill")
    val content by animateColorAsState(if (selected) c.onPrimary else c.onSurfaceVariant, label = "pillContent")
    Row(
        Modifier
            .height(PILL)
            .clip(CircleShape)
            .background(container)
            .selectable(selected = selected, onClick = onClick, role = Role.Tab)
            .semantics { contentDescription = d.label }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (selected) d.selectedIcon else d.icon, null, tint = content, modifier = Modifier.size(24.dp))
        AnimatedVisibility(
            selected,
            enter = expandHorizontally(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeIn(),
            exit = shrinkHorizontally(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeOut(),
        ) {
            Row {
                Spacer(Modifier.width(8.dp))
                Text(d.label, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1)
            }
        }
    }
}

/** Tablets and desktop: the expressive wide rail, collapsible, with the create button on top. */
@Composable
private fun AppRail(
    dest: Dest,
    onSelect: (Dest) -> Unit,
    fab: FabSpec?,
    expandedAtStart: Boolean,
) {
    val state =
        rememberWideNavigationRailState(if (expandedAtStart) WideNavigationRailValue.Expanded else WideNavigationRailValue.Collapsed)
    val scope = rememberCoroutineScope()
    val expanded = state.targetValue == WideNavigationRailValue.Expanded
    WideNavigationRail(
        state = state,
        header = {
            Column(Modifier.padding(start = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                IconButton(onClick = { scope.launch { state.toggle() } }) {
                    Icon(
                        if (expanded) Icons.AutoMirrored.Rounded.MenuOpen else Icons.Rounded.Menu,
                        if (expanded) "Collapse navigation" else "Expand navigation",
                    )
                }
                // Keep the header height fixed so the items do not jump between tabs with and without a create button.
                Box(Modifier.height(56.dp)) {
                    fab?.let {
                        ExtendedFloatingActionButton(
                            text = { Text(it.label) },
                            icon = { Icon(Icons.Rounded.Add, null) },
                            onClick = it.onClick,
                            expanded = expanded,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                        )
                    }
                }
            }
        },
    ) {
        Dest.entries.forEach { d ->
            WideNavigationRailItem(
                selected = d == dest,
                onClick = { onSelect(d) },
                icon = { Icon(if (d == dest) d.selectedIcon else d.icon, null) },
                label = { Text(d.label) },
                railExpanded = expanded,
            )
        }
    }
}

private val WIDE = 600.dp
private val EXPANDED = 1200.dp
private val PILL = 48.dp

/** Floating bar (64) plus its 16 dp margin plus some air. */
private val NAV_SPACE = 96.dp
private const val FADE_MS = 220
private const val TAB_SCALE = 0.96f
