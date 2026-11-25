@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuOpen
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalSoundEffect
import androidx.compose.ui.platform.SoundEffect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import kotlinx.coroutines.launch

/**
 * The app frame. Navigation is always visible; pages (settings, a course, progress, a login) stack on top of the
 * tab inside the content area.
 * - Phones: a floating toolbar of the tabs over the content, the tab's create button docked as its FAB,
 *   full-bleed pages that end above it.
 * - Tablets and desktop: the wide navigation rail on the window background with the create button on top
 *   (collapsed on medium and expanded windows, expanded on large ones); pages are rounded panes beside it.
 */
@Composable
fun MainScreen(model: AppModel) {
    val tab = rememberSaveable { mutableStateOf(Dest.TODAY) }
    val taskTab = rememberSaveable { mutableStateOf(TaskTab.TODO) }
    val lectureCourse = rememberSaveable { mutableStateOf<String?>(null) }
    val pages =
        rememberSaveable(saver = listSaver(save = { it.toList() }, restore = { it.toMutableStateList() })) {
            mutableStateListOf<String>()
        }
    val nav = remember(pages) { Navigator(pages, tab, taskTab, lectureCourse) }
    val dest = nav.tab
    val page = nav.page
    val window = LocalWindowClass.current
    // The tab whose "create" the FAB asked for; the tab opens its form and clears it.
    var creating by remember { mutableStateOf<Dest?>(null) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(model) { model.messages.collect { snackbar.showSnackbar(it) } }
    val tabs = rememberSaveableStateHolder()
    if (page != null) {
        SystemBack(nav::back)
    } else if (dest != Dest.TODAY) {
        TabBack { nav.select(Dest.TODAY) }
    }
    val fab = dest.create?.takeIf { page == null }?.let { label -> FabSpec(label) { creating = dest } }
    val badges = navBadges(model)
    Shortcuts.Register { e ->
        val d = Dest.entries.firstOrNull { it.key == e.key }
        when {
            d != null -> nav.select(d)
            e.key == Key.N && fab != null -> fab.onClick()
            e.key == Key.R -> model.syncNow()
            e.key == Key.Comma -> nav.open(Navigator.SETTINGS)
            else -> return@Register false
        }
        true
    }
    val renderDetail: @Composable (Detail) -> Unit = { d ->
        val details = LocalDetails.current
        when (d) {
            is Detail.Task -> TaskDetailsSheet(model, d.id, details::close)
            is Detail.Event -> EventDetailsSheet(model, d.id, details::close)
            is Detail.Connector -> ConnectorDetailsSheet(model, d.source, details::close)
        }
    }

    // Phones: room the floating toolbar covers at the bottom, so content can end above it.
    val navSpace =
        if (window.compact) NAV_SPACE + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() else 0.dp
    CompositionLocalProvider(LocalNavigator provides nav, LocalDetailRenderer provides renderDetail) {
        // Wide windows: rail and panes sit on a tinted window background.
        val background = if (window.compact) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainer
        Row(Modifier.fillMaxSize().background(background)) {
            if (!window.compact) AppRail(dest, badges, { nav.select(it) }, fab, expandByDefault = window == WindowClass.LARGE)
            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = Color.Transparent,
                // In the FAB slot, so the snackbar rises above it; the content runs on underneath.
                floatingActionButton = { if (window.compact) FloatingNav(dest, badges, { nav.select(it) }, fab) },
                floatingActionButtonPosition = FabPosition.Center,
                snackbarHost = { SnackbarHost(snackbar) },
                // Pages place themselves under the status bar; only the navigation bar's space is taken here.
                contentWindowInsets = WindowInsets(0),
            ) { inner ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(inner)
                        .consumeWindowInsets(inner)
                        .then(if (window.compact) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier),
                ) {
                    // Under a page the tabs stay composed (scroll and state survive) but leave the accessibility tree.
                    Box(Modifier.fillMaxSize().then(if (page != null) Modifier.clearAndSetSemantics {} else Modifier)) {
                        CompositionLocalProvider(LocalFabSpace provides navSpace) {
                            // No transition between destinations, so switching feels like one app.
                            val d = dest
                            tabs.SaveableStateProvider(d.name) {
                                DetailScope(active = page == null) {
                                    val create = creating == d
                                    val done = { creating = null }
                                    when (d) {
                                        Dest.TODAY -> TodayScreen(model)
                                        Dest.CALENDAR -> CalendarScreen(model, create, done)
                                        Dest.TASKS -> TasksScreen(model, create, done)
                                        Dest.LECTURES -> LecturesScreen(model)
                                        Dest.COURSES -> CoursesScreen(model)
                                    }
                                }
                            }
                        }
                    }
                    // Pages cover the tab; the navigation stays, so every tab is one tap away. Picking one closes
                    // the pages.
                    if (page != null) {
                        val route = page
                        Surface(Modifier.fillMaxSize(), color = background) {
                            // Pages end above the floating toolbar, so their own FAB and bottom stay clear of it.
                            val below = PaddingValues(bottom = navSpace)
                            Box(Modifier.padding(below).consumeWindowInsets(below)) {
                                DetailScope(active = true) {
                                    when {
                                        route == Navigator.SETTINGS -> SettingsScreen(model, nav::back)
                                        route == Navigator.PROGRESS -> ProgressScreen(model, nav::back)
                                        route.startsWith(
                                            Navigator.COURSE,
                                        ) -> CourseScreen(model, route.removePrefix(Navigator.COURSE), nav::back)
                                        route.startsWith(Navigator.LOGIN) -> SessionLoginFlow(model, Navigator.loginSites(route), nav::back)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The details of one tab or page. On wide windows its [AppPage] shows them in the pane beside the list; on
 * narrower ones they open here as a sheet, but only while the tab is [active] (no page covers it).
 */
@Composable
private fun DetailScope(
    active: Boolean,
    content: @Composable () -> Unit,
) {
    val details = rememberDetails()
    CompositionLocalProvider(LocalDetails provides details) {
        content()
        if (active && !LocalWindowClass.current.twoPane) details.current?.let { LocalDetailRenderer.current(it) }
    }
}

/** Sync now and the account button, in the header of every tab. A badge on the account marks a source to fix. */
@Composable
fun RowScope.CommonActions(model: AppModel) {
    val sync by model.sync.collectAsState()
    val connectors by model.connectors.collectAsState()
    val session by model.session.collectAsState()
    val nav = LocalNavigator.current
    // Automatic syncs run quietly; the spinner is only for one the user asked for. While the server cannot be
    // reached the button turns into an offline mark (tap retries), so the state is visible on every tab.
    val shortcut = "Sync now (${Shortcuts.label("R")})"
    when {
        sync.manual -> LoadingIndicator(Modifier.size(48.dp).padding(8.dp).semantics { contentDescription = "Syncing" })
        sync.offline ->
            Tip("${sync.error} $shortcut") {
                IconButton(onClick = model::syncNow) {
                    Icon(Icons.Rounded.CloudOff, sync.error ?: "Offline", tint = MaterialTheme.colorScheme.error)
                }
            }
        else ->
            Tip(listOfNotNull(sync.lastSuccess?.let { "Last sync ${Fmt.dueText(it)}" }, shortcut).joinToString(". ")) {
                IconButton(onClick = model::syncNow) { Icon(Icons.Rounded.Sync, "Sync now") }
            }
    }
    val attention = connectors.any { it.state.needsAttention() }
    Tip("Settings and connections (${Shortcuts.label(",")})") {
        IconButton(onClick = { nav.open(Navigator.SETTINGS) }) {
            BadgedBox(badge = { if (attention) Badge() }) { Avatar(session?.email, Modifier.size(34.dp)) }
        }
    }
}

private class FabSpec(
    val label: String,
    val onClick: () -> Unit,
)

/** Counts shown on the navigation: overdue tasks. */
@Composable
private fun navBadges(model: AppModel): Map<Dest, Int> {
    val tasks by model.tasks.collectAsState()
    val now = Fmt.now()
    val overdue = tasks.count { !it.done && (it.due ?: Long.MAX_VALUE) < now }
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
 * Phones: the Material 3 Expressive floating toolbar as navigation, one icon per tab, with the tab's create button
 * docked at the end. It stays put while the content scrolls.
 */
@Composable
private fun FloatingNav(
    dest: Dest,
    badges: Map<Dest, Int>,
    onSelect: (Dest) -> Unit,
    fab: FabSpec?,
) {
    // One toolbar for every tab; the FAB slides in and out beside it, so the width and centering animate instead
    // of jumping between toolbar variants.
    var last by remember { mutableStateOf(fab) }
    if (fab != null) last = fab
    // Tab switches are silent; Compose's clickable would otherwise play the system click sound.
    CompositionLocalProvider(LocalSoundEffect provides Silent) {
        FloatingNavBar(dest, badges, onSelect, fab, last)
    }
}

private object Silent : SoundEffect {
    override fun playClickSound() = Unit
}

@Composable
private fun FloatingNavBar(
    dest: Dest,
    badges: Map<Dest, Int>,
    onSelect: (Dest) -> Unit,
    fab: FabSpec?,
    last: FabSpec?,
) {
    // Nudged down into half of the Scaffold's 16 dp FAB margin, so the bar sits closer to the bottom edge.
    Row(
        Modifier.windowInsetsPadding(WindowInsets.navigationBars).offset(y = NAV_LOWER),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HorizontalFloatingToolbar(
            expanded = true,
            modifier = Modifier.selectableGroup(),
            colors = FloatingToolbarDefaults.standardFloatingToolbarColors(),
            // Tight, so five labelled tabs and the FAB fit a 360 dp phone.
            contentPadding = PaddingValues(horizontal = 6.dp),
        ) {
            Dest.entries.forEach { d -> FloatingNavItem(d, d == dest, badges[d]) { onSelect(d) } }
        }
        AnimatedVisibility(
            visible = fab != null,
            enter = expandHorizontally(expandFrom = Alignment.Start) + fadeIn(),
            exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + fadeOut(),
        ) {
            last?.let { f ->
                Tip("${f.label} (${Shortcuts.label("N")})") {
                    // The FAB fills its constraints (it expects the toolbar's slot), so it needs a fixed size here.
                    FloatingToolbarDefaults.VibrantFloatingActionButton(
                        onClick = f.onClick,
                        modifier = Modifier.padding(start = 8.dp).size(56.dp),
                    ) { Icon(Icons.Rounded.Add, f.label) }
                }
            }
        }
    }
}

/** One tab in the [FloatingNav]: its icon with the tab's name under it, on a tonal pill while selected. */
@Composable
private fun FloatingNavItem(
    d: Dest,
    selected: Boolean,
    badge: Int?,
    onClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val indicator by animateColorAsState(
        if (selected) c.secondaryContainer else Color.Transparent,
        MaterialTheme.motionScheme.fastEffectsSpec(),
    )
    Column(
        Modifier
            .size(width = 56.dp, height = 52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(indicator)
            .selectable(selected, onClick = onClick, role = Role.Tab),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (selected) c.onSecondaryContainer else LocalContentColor.current) {
            NavIcon(d, selected, badge)
            Text(d.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
        }
    }
}

/**
 * Tablets and desktop: the wide rail on the window background, with the menu button and the create button on
 * top. It follows the window (expanded on large windows, collapsed below) and the menu button switches it by hand.
 */
@Composable
private fun AppRail(
    dest: Dest,
    badges: Map<Dest, Int>,
    onSelect: (Dest) -> Unit,
    fab: FabSpec?,
    expandByDefault: Boolean,
) {
    val state =
        rememberWideNavigationRailState(if (expandByDefault) WideNavigationRailValue.Expanded else WideNavigationRailValue.Collapsed)
    LaunchedEffect(expandByDefault) { if (expandByDefault) state.expand() else state.collapse() }
    val scope = rememberCoroutineScope()
    val expanded = state.targetValue == WideNavigationRailValue.Expanded
    WideNavigationRail(
        state = state,
        colors = WideNavigationRailDefaults.colors(containerColor = Color.Transparent),
        header = {
            Column(Modifier.padding(start = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val menu = if (expanded) "Collapse navigation" else "Expand navigation"
                Tip(menu) {
                    IconButton(onClick = { scope.launch { state.toggle() } }) {
                        Icon(if (expanded) Icons.AutoMirrored.Rounded.MenuOpen else Icons.Rounded.Menu, menu)
                    }
                }
                // Fixed height, so the items do not jump between tabs with and without a create button.
                Box(Modifier.height(56.dp)) {
                    fab?.let {
                        Tip("${it.label} (${Shortcuts.label("N")})") {
                            ExtendedFloatingActionButton(
                                text = { Text(it.label) },
                                icon = { Icon(Icons.Rounded.Add, if (expanded) null else it.label) },
                                onClick = it.onClick,
                                expanded = expanded,
                                // Inside the rail the FAB rests flat.
                                elevation = FloatingActionButtonDefaults.bottomAppBarFabElevation(),
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                            )
                        }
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
                railExpanded = expanded,
            )
        }
    }
}

/** How far the phone's floating toolbar sits below the Scaffold's usual FAB spot. */
private val NAV_LOWER = 8.dp

/** Room the phone's floating toolbar (64) plus its margin (16, minus [NAV_LOWER]) takes above the navigation bar. */
private val NAV_SPACE = 80.dp - NAV_LOWER
private const val MAX_BADGE = 99
