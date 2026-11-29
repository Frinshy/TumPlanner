@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import app.tumplanner.ui.theme.Dimens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * The Material window size classes. Compact is a phone held upright; medium a small tablet or a narrow desktop
 * window; expanded and large are tablets in landscape and desktop windows.
 */
enum class WindowClass {
    COMPACT,
    MEDIUM,
    EXPANDED,
    LARGE,
    ;

    /** Navigation bar at the bottom and full-bleed pages; everything else gets the rail and rounded panes. */
    val compact get() = this == COMPACT

    /** Room for the details pane beside a list. */
    val twoPane get() = this >= EXPANDED

    companion object {
        fun of(width: Dp) =
            when {
                width < 600.dp -> COMPACT
                width < 840.dp -> MEDIUM
                width < 1200.dp -> EXPANDED
                else -> LARGE
            }
    }
}

/** Size class of the app window, set once at the root. */
val LocalWindowClass = compositionLocalOf { WindowClass.COMPACT }

/** Space scrolling content leaves at the bottom so the phone's floating action button never covers the last item. */
val LocalFabSpace = compositionLocalOf { 0.dp }

/** Renders a [Detail]; set by the shell, which knows the model. */
internal val LocalDetailRenderer = compositionLocalOf<@Composable (Detail) -> Unit> { {} }

/** A page's main action: a floating button on phones, a filled button in the header on wide windows. */
class PageAction(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

/**
 * The frame of every tab and page, the same everywhere:
 * - Phones: full-bleed, a medium flexible top app bar that collapses while the content scrolls, pull to refresh.
 * - Tablets and desktop: the page is a rounded pane on the window background with a one-row header; the
 *   details of the selected row open in a second pane beside it instead of a sheet.
 *
 * [content] gets the padding to apply to its scrolling container: the bar above, the navigation below, and
 * side margins that centre the content at [maxWidth] (null: fill the pane, e.g. the week grid).
 * [toolbar] sits pinned between the bar and the content (filters, view switches).
 */
@Composable
fun AppPage(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    maxWidth: Dp? = Dimens.readable,
    action: PageAction? = null,
    onRefresh: (() -> Unit)? = null,
    refreshing: Boolean = false,
    /** A small, fixed bar instead of the flexible one: for content that does not scroll (an embedded browser). */
    small: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    toolbar: (@Composable (PaddingValues) -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val window = LocalWindowClass.current
    val details = LocalDetails.current
    val detail = details.current.takeIf { window.twoPane }
    if (window.compact) {
        PageBody(title, subtitle, onBack, maxWidth, action, onRefresh, refreshing, small, actions, toolbar, content, modifier, wide = false)
        return
    }
    Row(
        modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End))
            .padding(top = Dimens.paneGap, bottom = Dimens.paneGap, end = Dimens.paneGap),
    ) {
        Pane(Modifier.weight(1f)) {
            PageBody(
                title,
                subtitle,
                onBack,
                maxWidth,
                action,
                onRefresh,
                refreshing,
                small,
                actions,
                toolbar,
                content,
                Modifier,
                wide = true,
            )
        }
        AnimatedVisibility(
            detail != null,
            enter = expandHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(),
            exit = shrinkHorizontally(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeOut(),
        ) {
            Row {
                Spacer(Modifier.width(Dimens.paneGap))
                Pane(Modifier.width(Dimens.detailPane).fillMaxHeight()) {
                    val render = LocalDetailRenderer.current
                    val motion = MaterialTheme.motionScheme
                    // Keep the last detail while the pane animates out.
                    AnimatedContent(
                        detail,
                        transitionSpec = { fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut() },
                        label = "detail",
                    ) { d ->
                        if (d != null) CompositionLocalProvider(LocalSheetPlacement provides SheetPlacement.PANE) { render(d) }
                    }
                }
            }
        }
    }
}

/** A rounded surface on the window background: the page, or the details beside it. */
@Composable
private fun Pane(
    modifier: Modifier,
    content: @Composable () -> Unit,
) = Surface(
    modifier.fillMaxHeight(),
    shape = MaterialTheme.shapes.extraLarge,
    color = MaterialTheme.colorScheme.surface,
    content = content,
)

@Suppress("LongParameterList")
@Composable
private fun PageBody(
    title: String,
    subtitle: String?,
    onBack: (() -> Unit)?,
    maxWidth: Dp?,
    action: PageAction?,
    onRefresh: (() -> Unit)?,
    refreshing: Boolean,
    small: Boolean,
    actions: @Composable RowScope.() -> Unit,
    toolbar: (@Composable (PaddingValues) -> Unit)?,
    content: @Composable (PaddingValues) -> Unit,
    modifier: Modifier,
    wide: Boolean,
) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val c = MaterialTheme.colorScheme
    val navigation: @Composable () -> Unit = {
        onBack?.let { Tip("Back (Esc)") { IconButton(onClick = it) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } } }
    }
    val titleText: @Composable () -> Unit = {
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
    }
    val subtitleText: (@Composable () -> Unit)? = subtitle?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
    val allActions: @Composable RowScope.() -> Unit = {
        actions()
        if (wide && action != null) {
            Button(onClick = action.onClick, modifier = Modifier.padding(horizontal = 8.dp)) {
                Icon(action.icon, null, Modifier.padding(end = 8.dp))
                Text(action.label)
            }
        }
    }
    Scaffold(
        modifier = if (wide || small) modifier else modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = Color.Transparent,
        topBar = {
            if (small) {
                TopAppBar(
                    title = titleText,
                    subtitle = subtitleText ?: {},
                    navigationIcon = navigation,
                    actions = allActions,
                    windowInsets = if (wide) WindowInsets(0) else TopAppBarDefaults.windowInsets,
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = c.surface),
                )
            } else if (wide) {
                WideHeader(title, subtitle, onBack, allActions)
            } else {
                // Medium, not large: on a phone the large bar ate a quarter of the screen before scrolling.
                MediumFlexibleTopAppBar(
                    title = titleText,
                    subtitle = subtitleText,
                    navigationIcon = navigation,
                    actions = allActions,
                    scrollBehavior = scroll,
                    colors = TopAppBarDefaults.topAppBarColors(scrolledContainerColor = c.surfaceContainer),
                )
            }
        },
        floatingActionButton = {
            if (!wide && action != null) {
                ExtendedFloatingActionButton(
                    text = { Text(action.label) },
                    icon = { Icon(action.icon, null) },
                    onClick = action.onClick,
                )
            }
        },
        contentWindowInsets = WindowInsets(0),
    ) { inner ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(top = inner.calculateTopPadding())) {
            val margin = if (wide) Dimens.marginWide else Dimens.marginCompact
            val side = if (maxWidth == null) margin else max(margin, (this.maxWidth - maxWidth) / 2)
            val fab = LocalFabSpace.current + if (!wide && action != null) PAGE_FAB_SPACE else 0.dp
            val padding = PaddingValues(start = side, end = side, top = 4.dp, bottom = inner.calculateBottomPadding() + fab + BOTTOM_SPACE)
            Column(Modifier.fillMaxSize()) {
                toolbar?.invoke(PaddingValues(start = side, end = side))
                Box(Modifier.weight(1f)) {
                    if (onRefresh != null) {
                        val state = rememberPullToRefreshState()
                        PullToRefreshBox(
                            isRefreshing = refreshing,
                            onRefresh = onRefresh,
                            state = state,
                            modifier = Modifier.settlePull(state, refreshing, onRefresh),
                            indicator = {
                                PullToRefreshDefaults.LoadingIndicator(
                                    state = state,
                                    isRefreshing = refreshing,
                                    modifier = Modifier.align(Alignment.TopCenter),
                                )
                            },
                        ) { content(padding) }
                    } else {
                        content(padding)
                    }
                }
            }
        }
    }
}

/** How long input has to be quiet, with no pointer down, before [settlePull] finishes a pull. */
private const val SETTLE_PULL_MS = 300L

/**
 * Finishes a pull that Material's pull-to-refresh left hanging. It hides its indicator in the fling after the
 * finger lifts, so a touch that stops that fling (a tap, or holding to stop the list) cancels the hide and leaves the
 * indicator half pulled for good; a mouse wheel or touchpad pulls without any fling at all. Once no pointer is down
 * and input has been quiet a moment, this refreshes if the pull went far enough and hides the indicator either way,
 * as a released pull does.
 */
@Composable
private fun Modifier.settlePull(
    state: PullToRefreshState,
    refreshing: Boolean,
    onRefresh: () -> Unit,
): Modifier {
    // Read only in the effect below, so pointer events do not recompose the page.
    var pressed by remember { mutableStateOf(false) }
    var scrolls by remember { mutableIntStateOf(0) }
    val refresh by rememberUpdatedState(onRefresh)
    LaunchedEffect(state, refreshing) {
        if (refreshing) return@LaunchedEffect
        snapshotFlow { Triple(state.distanceFraction > 0f, pressed, scrolls) }.collectLatest { (shown, down, _) ->
            if (!shown || down) return@collectLatest
            delay(SETTLE_PULL_MS)
            if (state.isAnimating) return@collectLatest // Material is hiding it itself.
            if (state.distanceFraction >= 1f) refresh()
            state.animateToHidden()
        }
    }
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                pressed = event.changes.any { it.pressed }
                if (event.type == PointerEventType.Scroll) scrolls++
            }
        }
    }
}

/**
 * The header of a page on wide windows: one row with the title (and subtitle) on the leading side and the actions
 * on the trailing side. It does not collapse; the content below gets the height.
 */
@Composable
private fun WideHeader(
    title: String,
    subtitle: String?,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = if (onBack != null) 12.dp else Dimens.marginWide, end = 12.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        onBack?.let {
            Tip("Back (Esc)") { IconButton(onClick = it) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineLargeEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** A plain bar for full-screen flows (login, player) that are not a list page. */
@Composable
fun FlowBar(
    title: String,
    subtitle: String?,
    navigation: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
) = TopAppBar(
    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() }) },
    subtitle = subtitle?.let { { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) } } ?: {},
    navigationIcon = navigation,
    actions = actions,
    windowInsets = WindowInsets(0),
    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
)

/**
 * A plain tooltip with the button's name (and its shortcut on desktop). Icon-only buttons get one, so a mouse user
 * can find out what they do without trying.
 */
@Composable
fun Tip(
    text: String,
    content: @Composable () -> Unit,
) {
    // Touch screens have no hover; a tooltip box per row there only costs composition and layout.
    if (!hoverTooltips) {
        content()
        return
    }
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(text) } },
        state = rememberTooltipState(),
        content = content,
    )
}

/** Whether [Tip] shows tooltips: desktop and web (mouse), not Android (touch). */
expect val hoverTooltips: Boolean

/** Room the page FAB (56) plus its 16 dp margin takes. */
private val PAGE_FAB_SPACE = 72.dp
private val BOTTOM_SPACE = 24.dp
