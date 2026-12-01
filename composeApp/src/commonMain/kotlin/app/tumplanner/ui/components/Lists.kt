@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.tumplanner.ui.theme.Dimens

/*
 * The app's design system on top of Material 3 Expressive. Every screen builds from these pieces:
 * lists are segmented groups under a [Section] (this file); highlights are [HeroCard]s and numbers [StatTile]s
 * (Cards.kt); view switches are [SegmentedToggle]s (Controls.kt); course marks and shapes are in Badges.kt;
 * nothing to show is [Empty].
 */

/** A vertical list with the page's padding and, on desktop and web, a scrollbar along the trailing edge. */
@Composable
fun AppList(
    padding: PaddingValues,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    Box(modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = padding, content = content)
        ListScrollbar(state, Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(SCROLLBAR_GAP))
    }
}

/**
 * [columns] as lists side by side, each scrolling on its own, sharing the page's padding: how wide windows use
 * their width instead of stretching one list. One column is a plain [AppList].
 */
@Composable
fun ListColumns(
    padding: PaddingValues,
    columns: List<LazyListScope.() -> Unit>,
    modifier: Modifier = Modifier,
) {
    if (columns.size == 1) {
        AppList(padding, modifier, content = columns.single())
        return
    }
    val dir = LocalLayoutDirection.current
    val vertical = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())
    Row(
        modifier.fillMaxSize().padding(start = padding.calculateStartPadding(dir), end = padding.calculateEndPadding(dir)),
        horizontalArrangement = Arrangement.spacedBy(COLUMN_GAP),
    ) {
        columns.forEach { AppList(vertical, Modifier.weight(1f).fillMaxHeight(), content = it) }
    }
}

/** Scrollbar for a [LazyColumn]; desktop and web only. */
@Composable
expect fun ListScrollbar(
    state: LazyListState,
    modifier: Modifier,
)

/** Scrollbar for a scrolling [Column]; desktop and web only. */
@Composable
expect fun ColumnScrollbar(
    state: ScrollState,
    modifier: Modifier,
)

/** A section header in a list, with an optional count and a trailing action. */
@Composable
fun Section(
    title: String,
    modifier: Modifier = Modifier,
    count: Int? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().padding(start = 4.dp, top = 28.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() },
        )
        count?.let {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Text(
                    it.toString(),
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        Box(Modifier.weight(1f))
        action?.invoke()
    }
}

/** A section's way to the tab or page that shows all of it. */
@Composable
fun SeeAll(
    label: String,
    onClick: () -> Unit,
) = TextButton(onClick = onClick, contentPadding = ButtonDefaults.TextButtonWithIconContentPadding) {
    Text(label)
    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp))
}

/** Container colour of rows in a group; boards raise it so rows stand out from their column. */
val LocalRowContainer = compositionLocalOf<Color?> { null }

/** Row colours inside a segmented group: a tonal container that stands out from the page. */
@Composable
fun groupColors() =
    ListItemDefaults.segmentedColors(
        containerColor = LocalRowContainer.current ?: MaterialTheme.colorScheme.surfaceContainer,
        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
    )

/**
 * Wide windows: [columns] side by side as a board, each its own scrolling list in a tonal column, so a whole
 * week of work is visible at once instead of one long list. Columns share the width (never narrower than
 * [minColumn]; then the board scrolls sideways). Empty columns are left out by the caller.
 */
@Composable
fun <T> Board(
    columns: List<Pair<String, List<T>>>,
    padding: PaddingValues,
    key: (T) -> Any,
    modifier: Modifier = Modifier,
    minColumn: Dp = BOARD_COLUMN,
    accent: (String) -> Color? = { null },
    item: @Composable (T, ListItemShapes) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val dir = LocalLayoutDirection.current
        val start = padding.calculateStartPadding(dir)
        val end = padding.calculateEndPadding(dir)
        val n = columns.size.coerceAtLeast(1)
        val width = maxOf(minColumn, (maxWidth - start - end - BOARD_GAP * (n - 1)) / n)
        LazyRow(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = start, end = end, top = padding.calculateTopPadding(), bottom = BOARD_GAP),
            horizontalArrangement = Arrangement.spacedBy(BOARD_GAP),
        ) {
            items(columns, key = { it.first }) { (title, list) ->
                Surface(
                    Modifier.width(width).fillMaxHeight().animateItem(),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            accent(title)?.let { Box(Modifier.size(10.dp).clip(CircleShape).background(it)) }
                            Text(
                                title,
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                                Text(
                                    list.size.toString(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                        CompositionLocalProvider(LocalRowContainer provides MaterialTheme.colorScheme.surfaceContainerHigh) {
                            AppList(
                                PaddingValues(start = 8.dp, end = 8.dp, bottom = 8.dp),
                            ) { group(list, key) { t, shapes -> item(t, shapes) } }
                        }
                    }
                }
            }
        }
    }
}

/** A grid of cards with full-width section headers; the wide-window form of a list of things to pick from. */
@Composable
fun CardGrid(
    padding: PaddingValues,
    modifier: Modifier = Modifier,
    minCell: Dp = CARD_CELL,
    state: LazyGridState = rememberLazyGridState(),
    content: LazyGridScope.() -> Unit,
) {
    Box(modifier.fillMaxSize()) {
        LazyVerticalGrid(
            GridCells.Adaptive(minCell),
            Modifier.fillMaxSize(),
            state = state,
            contentPadding = padding,
            horizontalArrangement = Arrangement.spacedBy(Dimens.gap),
            verticalArrangement = Arrangement.spacedBy(Dimens.gap),
            content = content,
        )
        GridScrollbar(state, Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(SCROLLBAR_GAP))
    }
}

/** A header across the whole [CardGrid]. */
fun LazyGridScope.header(
    key: Any,
    content: @Composable () -> Unit,
) = item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

/** Scrollbar for a [LazyVerticalGrid]; desktop and web only. */
@Composable
expect fun GridScrollbar(
    state: LazyGridState,
    modifier: Modifier,
)

/**
 * [items] as one segmented group: rounded outer corners, small inner ones, a small gap between rows.
 * The expressive replacement for divided lists; every list in the app is made of these.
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
                .padding(bottom = if (i < items.lastIndex) ListItemDefaults.SegmentedGap else 0.dp),
        ) { content(t, ListItemDefaults.segmentedShapes(i, items.size)) }
    }
}

/** A segmented group outside a lazy list (sheets, the details pane). */
@Composable
fun <T> Group(
    items: List<T>,
    content: @Composable (T, ListItemShapes) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        items.forEachIndexed { i, t -> content(t, ListItemDefaults.segmentedShapes(i, items.size)) }
    }
}

private val SCROLLBAR_GAP = 4.dp

private val BOARD_COLUMN = 264.dp

private val BOARD_GAP = 12.dp

private val COLUMN_GAP = 24.dp

private val CARD_CELL = 272.dp
