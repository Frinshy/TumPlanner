@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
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
import androidx.compose.runtime.MutableState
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import kotlinx.coroutines.launch

/**
 * The app frame. Navigation is always visible; pages (settings, a course, progress, a login) stack on top of the
 * tab inside the content area.
 * - Phones: the short navigation bar, the tab's create button as a FAB above it, full-bleed pages.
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
    // The phone FAB shrinks to its icon while the list scrolls down and grows back on the way up.
    val fabExpanded = remember { mutableStateOf(true) }
    LaunchedEffect(dest) { fabExpanded.value = true }
    val fabScroll = remember { FabScroll(fabExpanded) }
    val renderDetail: @Composable (Detail) -> Unit = { d ->
        val details = LocalDetails.current
        when (d) {
            is Detail.Task -> TaskDetailsSheet(model, d.id, details::close)
            is Detail.Event -> EventDetailsSheet(model, d.id, details::close)
            is Detail.Connector -> ConnectorDetailsSheet(model, d.source, details::close)
        }
    }

    val motion = MaterialTheme.motionScheme
    CompositionLocalProvider(LocalNavigator provides nav, LocalDetailRenderer provides renderDetail) {
        // Wide windows: rail and panes sit on a tinted window background.
        val background = if (window.compact) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainer
        Row(Modifier.fillMaxSize().background(background)) {
            if (!window.compact) AppRail(dest, badges, { nav.select(it) }, fab, expandByDefault = window == WindowClass.LARGE)
            Scaffold(
                modifier = Modifier.weight(1f).nestedScroll(fabScroll),
                containerColor = Color.Transparent,
                bottomBar = { if (window.compact) NavBar(dest, badges) { nav.select(it) } },
                floatingActionButton = {
                    if (window.compact && fab != null) {
                        ExtendedFloatingActionButton(
                            text = { Text(fab.label) },
                            icon = { Icon(Icons.Rounded.Add, null) },
                            onClick = fab.onClick,
                            expanded = fabExpanded.value,
                        )
                    }
                },
                snackbarHost = { SnackbarHost(snackbar) },
                // Pages place themselves under the status bar; only the navigation bar's space is taken here.
                contentWindowInsets = WindowInsets(0),
            ) { inner ->
                Box(Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner)) {
                    // Under a page the tabs stay composed (scroll and state survive) but leave the accessibility tree.
                    Box(Modifier.fillMaxSize().then(if (page != null) Modifier.clearAndSetSemantics {} else Modifier)) {
                        CompositionLocalProvider(LocalFabSpace provides if (fab != null && window.compact) FAB_SPACE else 0.dp) {
                            AnimatedContent(
                                dest,
                                // Fade through: the top-level transition between destinations.
                                transitionSpec = {
                                    (fadeIn(motion.defaultEffectsSpec()) + scaleIn(initialScale = TAB_SCALE))
                                        .togetherWith(fadeOut(motion.fastEffectsSpec()))
                                },
                                label = "tab",
                            ) { d ->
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
                    }
                    // Pages cover the tab and slide in from the side; the navigation stays, so every tab is one
                    // tap away. Picking one closes the pages.
                    AnimatedContent(
                        page,
                        transitionSpec = {
                            val spatial = motion.defaultSpatialSpec<IntOffset>()
                            // A push keeps the old page in the stack; a pop removed it.
                            if (initialState == null || initialState in nav) {
                                (slideInHorizontally(spatial) { it / 4 } + fadeIn()).togetherWith(fadeOut())
                            } else {
                                fadeIn().togetherWith(slideOutHorizontally(spatial) { it / 4 } + fadeOut())
                            }
                        },
                        label = "page",
                    ) { route ->
                        if (route == null) return@AnimatedContent
                        Surface(Modifier.fillMaxSize(), color = background) {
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

/** Collapses the FAB on scroll down, expands it on scroll up. Consumes nothing. */
private class FabScroll(
    private val expanded: MutableState<Boolean>,
) : NestedScrollConnection {
    override fun onPreScroll(
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        if (available.y < -SCROLL_SLOP) {
            expanded.value = false
        } else if (available.y > SCROLL_SLOP) {
            expanded.value = true
        }
        return Offset.Zero
    }
}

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

/** Phones: the short navigation bar, every tab with icon and label. */
@Composable
private fun NavBar(
    dest: Dest,
    badges: Map<Dest, Int>,
    onSelect: (Dest) -> Unit,
) {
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

/** Room the phone FAB (56) plus its 16 dp margin takes above the navigation bar. */
private val FAB_SPACE = 72.dp
private const val TAB_SCALE = 0.96f
private const val SCROLL_SLOP = 4f
private const val MAX_BADGE = 99
