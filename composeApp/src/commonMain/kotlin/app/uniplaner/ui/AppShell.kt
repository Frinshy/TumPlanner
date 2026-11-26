@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuOpen
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalSoundEffect
import androidx.compose.ui.platform.SoundEffect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.ui.theme.LocalCourseColors
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * The app frame. Navigation is always visible; pages (settings, a course, progress, a login) stack on top of the
 * tab inside the content area.
 * - Phones: the navigation bar docked at the bottom, the tab's create button floating above it at the end,
 *   full-bleed pages that end above the bar.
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
    LaunchedEffect(model) {
        // The newest message replaces the one showing, so ticking off five tasks leaves one "Undo" (for the last).
        model.messages.collectLatest { m ->
            val result =
                snackbar.showSnackbar(
                    m.text,
                    actionLabel = m.action,
                    withDismissAction = m.action != null,
                    duration = SnackbarDuration.Short,
                )
            if (result == SnackbarResult.ActionPerformed) m.onAction?.invoke()
        }
    }
    val tabs = rememberSaveableStateHolder()
    if (page != null) {
        SystemBack(nav::back)
    } else if (dest != Dest.TODAY) {
        TabBack { nav.select(Dest.TODAY) }
    }
    val fab = dest.create?.takeIf { page == null }?.let { label -> FabSpec(label) { creating = dest } }
    val badges = navBadges(model)
    val courses by model.courses.collectAsState()
    val courseColors = remember(courses) { courses.mapNotNull { c -> c.color?.let { c.id to it } }.toMap() }
    Shortcuts.Register { e ->
        val d = Dest.entries.firstOrNull { it.key == e.key }
        when {
            d != null -> nav.select(d)
            e.key == Key.N && fab != null -> fab.onClick()
            e.key == Key.R -> model.syncNow()
            e.key == Key.K && model.playing.value == null -> nav.searching = true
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

    // Phones: room the tab's create button covers above the navigation bar, so the last item can scroll clear of it.
    val fabSpace = if (window.compact && fab != null) SHELL_FAB_SPACE else 0.dp
    CompositionLocalProvider(
        LocalNavigator provides nav,
        LocalDetailRenderer provides renderDetail,
        LocalCourseColors provides courseColors,
    ) {
        // Wide windows: rail and panes sit on a tinted window background.
        val background = if (window.compact) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainer
        Row(Modifier.fillMaxSize().background(background)) {
            if (!window.compact) {
                AppRail(
                    // While Progress is open its rail item is the selected one, not the tab beneath.
                    dest.takeIf { page != Navigator.PROGRESS },
                    badges,
                    { nav.select(it) },
                    fab,
                    expandByDefault = window == WindowClass.LARGE,
                    progressOpen = page == Navigator.PROGRESS,
                ) { nav.select(nav.tab).also { nav.open(Navigator.PROGRESS) } }
            }
            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = Color.Transparent,
                bottomBar = { if (window.compact) AppNavBar(dest, badges) { nav.select(it) } },
                floatingActionButton = { if (window.compact) ShellFab(fab) },
                floatingActionButtonPosition = FabPosition.End,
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
                        CompositionLocalProvider(LocalFabSpace provides fabSpace) {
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
                    if (nav.searching) SearchPalette(model) { nav.searching = false }
                    // Pages cover the tab; the navigation stays, so every tab is one tap away. Picking one closes
                    // the pages.
                    if (page != null) {
                        val route = page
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
    val nav = LocalNavigator.current
    LaunchedEffect(active, nav.pendingDetail) {
        val pending = nav.pendingDetail
        if (active && pending != null) {
            details.open(pending)
            nav.pendingDetail = null
        }
    }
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
    Tip("Search (${Shortcuts.label("K")})") {
        IconButton(onClick = { nav.searching = true }) { Icon(Icons.Rounded.Search, "Search") }
    }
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
 * Phones: the Material 3 Expressive (flexible) navigation bar, docked at the bottom, one labelled item per tab.
 * Tab switches are silent; Compose's clickable would otherwise play the system click sound.
 */
@Composable
private fun AppNavBar(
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
private fun ShellFab(fab: FabSpec?) {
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
 * Tablets and desktop: the wide rail on the window background, with the menu button and the create button on
 * top. It follows the window (expanded on large windows, collapsed below) and the menu button switches it by hand.
 */
@Composable
@Suppress("LongParameterList")
private fun AppRail(
    dest: Dest?,
    badges: Map<Dest, Int>,
    onSelect: (Dest) -> Unit,
    fab: FabSpec?,
    expandByDefault: Boolean,
    progressOpen: Boolean,
    onProgress: () -> Unit,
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
        // Progress is a page, not a tab, but on wide windows it earns a place: ECTS and grades are worth a glance.
        HorizontalDivider(Modifier.padding(horizontal = 28.dp, vertical = 8.dp).width(if (expanded) 160.dp else 40.dp))
        WideNavigationRailItem(
            selected = progressOpen,
            onClick = onProgress,
            icon = { Icon(if (progressOpen) Icons.Rounded.Insights else Icons.Outlined.Insights, null) },
            label = { Text("Progress") },
            railExpanded = expanded,
        )
    }
}

/** Room the phone's create button (56) plus its 16 dp margin takes above the navigation bar. */
private val SHELL_FAB_SPACE = 72.dp
private const val MAX_BADGE = 99
