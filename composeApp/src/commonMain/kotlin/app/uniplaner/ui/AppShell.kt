@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoundEffect
import androidx.compose.ui.platform.SoundEffect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.data.Links
import app.uniplaner.shared.model.OVERDUE_WINDOW_MS
import app.uniplaner.shared.model.Source
import app.uniplaner.shared.model.recentlyOverdue
import app.uniplaner.ui.theme.LocalCourseColors
import kotlinx.coroutines.flow.collectLatest

/**
 * The app frame. Navigation is always visible; pages (settings, a course, progress, a login) stack on top of the
 * tab inside the content area.
 * - Phones: the navigation bar docked at the bottom, the tab's create button floating above it at the end,
 *   full-bleed pages that end above the bar.
 * - Tablets and desktop: the collapsed navigation rail on the window background with the create button on top;
 *   pages are rounded panes beside it.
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
                    withDismissAction = m.action != null || m.error,
                    // Errors are longer and need reading; "Undo" gets time to reach for it.
                    duration = if (m.error || m.action != null) SnackbarDuration.Long else SnackbarDuration.Short,
                )
            if (result == SnackbarResult.ActionPerformed) m.onAction?.invoke()
        }
    }
    // A tapped notification: go to what it is about.
    val link by model.link.collectAsState()
    LaunchedEffect(link) {
        when (val l = link) {
            null -> Unit
            Links.NEW_TASK -> {
                nav.select(Dest.TASKS, TaskTab.TODO)
                creating = Dest.TASKS
            }
            // The recording started most recently, else the oldest one still to watch.
            Links.RESUME ->
                (
                    model.lectures.value.continueWatching() +
                        model.lectures.value
                            .backlog()
                            .filter { it.stream != null }
                ).firstOrNull()
                    ?.let(model::openPlayer) ?: nav.lectures(null)
            else -> openLink(nav, l)
        }
        model.linkHandled()
    }
    val tabs = rememberSaveableStateHolder()
    // The page a predictive back gesture is pulling away, and how far. Kept after the gesture commits, so the page
    // leaves from where the finger let go; cleared once it has gone.
    var backGesture by remember { mutableStateOf<Pair<String, BackProgress>?>(null) }
    if (page != null) {
        PredictiveBack(
            // Only a page right on top of the tab previews: what the shrinking page reveals is then the tab it
            // goes back to. Deeper pages go back without the preview.
            onProgress = { p -> if (nav.depth == 1) backGesture = page to p },
            onCancel = { backGesture = null },
            onBack = nav::back,
        )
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
                            // Fade through between tabs: the old one fades out quickly, and only then the new one
                            // fades in, so the two never show through each other (and the window behind them). On
                            // phones it also grows the last few percent; on wide windows a scale moves the edges
                            // too far, so it only fades.
                            val enterScale = if (window.compact) TAB_ENTER_SCALE else 1f
                            AnimatedContent(
                                dest,
                                transitionSpec = {
                                    val enterSpec = tween<Float>(TAB_ENTER_MS, TAB_EXIT_MS, LinearOutSlowInEasing)
                                    (fadeIn(enterSpec) + scaleIn(enterSpec, enterScale))
                                        .togetherWith(fadeOut(tween(TAB_EXIT_MS, easing = FastOutLinearInEasing)))
                                        .using(null)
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
                    if (nav.searching) SearchPalette(model) { nav.searching = false }
                    if (nav.timing) StudyTimerSheet(model) { nav.timing = false }
                    // Pages cover the tab; the navigation stays, so every tab is one tap away. Picking one closes
                    // the pages.
                    PageLayer(page, nav, backGesture, onSettled = { backGesture = null }) { route ->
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
 * The pages above the tab, with motion: a page slides in a little from the trailing side as it fades in (shared
 * axis), and leaves the same way back; one page replacing another moves along the same axis. While a predictive
 * back gesture pulls the top page away it shrinks, rounds its corners and shifts with the finger, showing the tab
 * beneath, then leaves from there when the gesture commits.
 */
@Composable
private fun PageLayer(
    page: String?,
    nav: Navigator,
    backGesture: Pair<String, BackProgress>?,
    onSettled: () -> Unit,
    content: @Composable (String) -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    val transition = updateTransition(page, label = "page")
    // Once the page a gesture pulled has finished leaving, forget the gesture.
    val settled = transition.currentState == transition.targetState
    val gestureRoute = backGesture?.first
    LaunchedEffect(settled, page, gestureRoute) {
        if (settled && gestureRoute != null && gestureRoute != page) onSettled()
    }
    transition.AnimatedContent(
        transitionSpec = {
            // Leaving the stack means going back: the motion runs the other way.
            val back = initialState != null && initialState !in nav
            val towards = if (back) -1 else 1
            val enter =
                if (targetState == null) {
                    EnterTransition.None
                } else {
                    slideInHorizontally(motion.defaultSpatialSpec()) { towards * it / PAGE_SHIFT } + fadeIn(motion.defaultEffectsSpec())
                }
            val exit =
                if (initialState == null) {
                    ExitTransition.None
                } else {
                    slideOutHorizontally(motion.fastSpatialSpec()) { -towards * it / PAGE_SHIFT } + fadeOut(motion.fastEffectsSpec())
                }
            // Going back, the page that leaves stays on top while it fades, over what it reveals.
            (enter togetherWith exit).apply { targetContentZIndex = if (back) -1f else 0f }
        },
    ) { route ->
        if (route == null) return@AnimatedContent
        val gesture = backGesture?.takeIf { it.first == route }?.second
        // Follows the finger exactly; a cancelled gesture eases the page back to full size from the same side.
        val fraction by animateFloatAsState(
            gesture?.fraction ?: 0f,
            if (gesture != null) snap() else motion.defaultEffectsSpec(),
            label = "back",
        )
        val edge = remember { BooleanArray(1) { true } }
        gesture?.let { edge[0] = it.fromLeft }
        val corner = with(LocalDensity.current) { PREVIEW_CORNER.toPx() }
        val shift = with(LocalDensity.current) { PREVIEW_SHIFT.toPx() }
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                if (fraction > 0f) {
                    val p = PreviewEasing.transform(fraction.coerceIn(0f, 1f))
                    val scale = 1f - (1f - PREVIEW_SCALE) * p
                    scaleX = scale
                    scaleY = scale
                    translationX = (if (edge[0]) 1f else -1f) * shift * p
                    shape = RoundedCornerShape(corner * p)
                    clip = true
                }
            },
        ) { content(route) }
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

/** Goes where a notification's or widget's [Links] value points. Unknown links (from a newer version) leave the app as it is. */
private fun openLink(
    nav: Navigator,
    link: String,
) {
    when {
        link == Links.TASKS -> nav.select(Dest.TASKS, TaskTab.TODO)
        link == Links.LECTURES -> nav.lectures(null)
        link == Links.SETTINGS -> nav.open(Navigator.SETTINGS)
        link.startsWith(Links.TASK) -> nav.show(Dest.TASKS, Detail.Task(link.removePrefix(Links.TASK)))
        link == Links.CALENDAR -> nav.select(Dest.CALENDAR)
        link == Links.TIMER -> nav.timing = true
        link.startsWith(Links.EVENT) -> nav.show(Dest.CALENDAR, Detail.Event(link.removePrefix(Links.EVENT)))
        link.startsWith(Links.CONNECTOR) -> {
            val source = Source.entries.firstOrNull { it.name == link.removePrefix(Links.CONNECTOR) }
            nav.select(nav.tab)
            nav.open(Navigator.SETTINGS)
            source?.let { nav.pendingDetail = Detail.Connector(it) }
        }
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
    TimerAction(model)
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

/** Counts shown on the navigation: tasks overdue (recently, see [OVERDUE_WINDOW_MS]). */
@Composable
private fun navBadges(model: AppModel): Map<Dest, Int> {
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
 * Tablets and desktop: the navigation rail on the window background, always collapsed (labels under the icons),
 * with the create button on top.
 */
@Composable
private fun AppRail(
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

/** On phones, tabs fade in from this scale. */
private const val TAB_ENTER_SCALE = 0.92f

/** Fade through: the old tab fades out in [TAB_EXIT_MS], then the new one fades in over [TAB_ENTER_MS]. */
private const val TAB_EXIT_MS = 90
private const val TAB_ENTER_MS = 210

/** Pages slide in by a tenth of their width. */
private const val PAGE_SHIFT = 10

/** How far a page shrinks, how round it gets and how far it moves while a back gesture pulls it away. */
private const val PREVIEW_SCALE = 0.9f
private val PREVIEW_CORNER = 32.dp
private val PREVIEW_SHIFT = 24.dp
private val PreviewEasing = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)

/** Room the phone's create button (56) plus its 16 dp margin takes above the navigation bar. */
private val SHELL_FAB_SPACE = 72.dp
private const val MAX_BADGE = 99
