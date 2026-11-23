@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import app.uniplaner.data.AppModel
import app.uniplaner.data.SyncStatus
import app.uniplaner.shared.model.ConnectorState

/** Space scrolling content leaves at the bottom so the floating navigation bar never covers the last item. */
val LocalNavBarPadding = compositionLocalOf { 0.dp }

/** Opens and closes the pages that cover the main tabs (settings, a course, progress). */
val LocalNavigator = compositionLocalOf<Navigator> { error("No navigator") }

/** The pages above the tabs, as a stack of routes. */
class Navigator(
    private val stack: MutableList<String>,
) {
    fun open(route: String) {
        if (stack.lastOrNull() != route) stack.add(route)
    }

    fun back() {
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
    }

    companion object {
        const val SETTINGS = "settings"
        const val PROGRESS = "progress"
        const val COURSE = "course/"

        fun course(id: String) = COURSE + id
    }
}

/**
 * The frame of every tab and page: a large flexible top app bar that collapses while the content scrolls.
 * [content] gets the padding to apply, already including the floating navigation bar.
 */
@Composable
fun AppPage(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    collapsing: Boolean = true,
    /** Content wider than this centres instead of stretching; null lets it fill the window (calendar grid). */
    maxContentWidth: Dp? = READABLE_WIDTH,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val navigation: @Composable () -> Unit = {
        onBack?.let { IconButton(onClick = it) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }
    }
    val titleText: @Composable () -> Unit = {
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
    }
    val subtitleText: (@Composable () -> Unit)? = subtitle?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
    // Wide windows: the whole page, bar included, centres at a readable width.
    val width = if (maxContentWidth == null) Modifier else Modifier.widthIn(max = maxContentWidth)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Scaffold(
            modifier = (if (collapsing) modifier.nestedScroll(scroll.nestedScrollConnection) else modifier).then(width),
            topBar = {
                if (collapsing) {
                    LargeFlexibleTopAppBar(
                        title = titleText,
                        subtitle = subtitleText,
                        navigationIcon = navigation,
                        actions = actions,
                        scrollBehavior = scroll,
                        colors = TopAppBarDefaults.topAppBarColors(scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer),
                    )
                } else {
                    TopAppBar(
                        title = {
                            Column {
                                titleText()
                                subtitleText?.let {
                                    CompositionLocalProvider(
                                        LocalTextStyle provides MaterialTheme.typography.labelMedium,
                                    ) { it() }
                                }
                            }
                        },
                        navigationIcon = navigation,
                        actions = actions,
                    )
                }
            },
            floatingActionButton = floatingActionButton,
        ) { padding ->
            val nav = LocalNavBarPadding.current
            val inner =
                PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + nav + BOTTOM_SPACE,
                )
            content(inner)
        }
    }
}

/** Sync now and the account button, shown on every tab. A badge on the account marks a source that needs attention. */
@Composable
fun RowScope.CommonActions(model: AppModel) {
    val sync by model.sync.collectAsState()
    val connectors by model.connectors.collectAsState()
    val session by model.session.collectAsState()
    val nav = LocalNavigator.current
    if (sync.running) {
        LoadingIndicator(Modifier.size(48.dp).padding(8.dp).semantics { contentDescription = "Syncing" })
    } else {
        IconButton(onClick = model::requestSync) { Icon(Icons.Rounded.Sync, "Sync now") }
    }
    val attention = connectors.any { it.state.needsAttention() }
    IconButton(onClick = { nav.open(Navigator.SETTINGS) }) {
        BadgedBox(badge = { if (attention) Badge() }) {
            Avatar(session?.email, Modifier.size(32.dp))
        }
    }
}

/** First letter of the account in a circle. */
@Composable
fun Avatar(
    email: String?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .semantics { contentDescription = "Settings and connections" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            email?.firstOrNull()?.uppercase() ?: "?",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

/** Errors and unsynced changes for a page subtitle; null when all is well. */
fun syncLine(s: SyncStatus): String? {
    val pending = if (s.pending > 0) "${s.pending} change(s) not synced yet" else null
    return listOfNotNull(s.error, pending).joinToString(" · ").ifEmpty { null }
}

fun ConnectorState.needsAttention() =
    this == ConnectorState.DEGRADED || this == ConnectorState.NEEDS_REAUTH || this == ConnectorState.PENDING

/** A section header inside a list. */
@Composable
fun Section(
    title: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 24.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        action?.invoke()
    }
}

/** Nothing to show: a soft shape with an icon, then a short line. */
@Composable
fun Empty(
    text: String,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        icon?.let {
            ShapeIcon(
                it,
                MaterialShapes.Cookie9Sided,
                MaterialTheme.colorScheme.secondaryContainer,
                MaterialTheme.colorScheme.onSecondaryContainer,
                size = 72.dp,
            )
        }
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** An icon on one of the expressive shapes (cookie, clover, burst). */
@Composable
fun ShapeIcon(
    icon: ImageVector,
    shape: RoundedPolygon,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    rotation: Float = 0f,
) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer { rotationZ = rotation }
                .clip(shape.toShape())
                .background(container),
        )
        Icon(icon, null, tint = content, modifier = Modifier.size(size * ICON_SHARE))
    }
}

/** Short text (a course abbreviation) on an expressive shape. */
@Composable
fun ShapeLabel(
    text: String,
    shape: RoundedPolygon,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
) {
    Box(modifier.size(size).clip(shape.toShape()).background(container), contentAlignment = Alignment.Center) {
        Text(
            text.take(MAX_BADGE),
            style = if (text.length <= 3) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = content,
            maxLines = 1,
        )
    }
}

/** The badge shapes courses cycle through, so neighbouring courses are easy to tell apart. */
val CourseShapes: List<RoundedPolygon>
    get() =
        listOf(
            MaterialShapes.Cookie9Sided,
            MaterialShapes.Clover4Leaf,
            MaterialShapes.Sunny,
            MaterialShapes.Cookie6Sided,
            MaterialShapes.SoftBurst,
            MaterialShapes.Pentagon,
            MaterialShapes.Gem,
            MaterialShapes.Flower,
        )

/** Stable shape and colours per course id. */
@Composable
fun courseBadge(id: String): Triple<RoundedPolygon, Color, Color> {
    val c = MaterialTheme.colorScheme
    val palette =
        listOf(
            c.primaryContainer to c.onPrimaryContainer,
            c.tertiaryContainer to c.onTertiaryContainer,
            c.secondaryContainer to c.onSecondaryContainer,
            c.primaryFixedDim to c.onPrimaryFixed,
            c.tertiaryFixedDim to c.onTertiaryFixed,
        )
    val h = id.hashCode().let { if (it == Int.MIN_VALUE) 0 else kotlin.math.abs(it) }
    val (bg, fg) = palette[h % palette.size]
    return Triple(CourseShapes[h / palette.size % CourseShapes.size], bg, fg)
}

/** Row colours inside a segmented group: a tonal container that stands out from the page. */
@Composable
fun groupColors() =
    ListItemDefaults.segmentedColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
    )

/**
 * [items] as one segmented group: rounded outer corners, small inner ones, a small gap between rows.
 * The expressive replacement for divided lists.
 */
inline fun <T> LazyListScope.group(
    items: List<T>,
    crossinline key: (T) -> Any,
    crossinline content: @Composable (T, ListItemShapes) -> Unit,
) {
    itemsIndexed(items, key = { _, t -> key(t) }) { i, t ->
        Box(
            Modifier
                .animateItem()
                .padding(horizontal = 16.dp)
                .padding(bottom = if (i < items.lastIndex) ListItemDefaults.SegmentedGap else 0.dp),
        ) { content(t, ListItemDefaults.segmentedShapes(i, items.size)) }
    }
}

private const val ICON_SHARE = 0.5f
private const val MAX_BADGE = 5
private val BOTTOM_SPACE = 24.dp
private val READABLE_WIDTH = 840.dp
