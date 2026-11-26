@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import app.uniplaner.ui.theme.CourseHues
import app.uniplaner.ui.theme.Dimens
import app.uniplaner.ui.theme.courseColors
import app.uniplaner.ui.theme.stableHash

/*
 * The app's design system on top of Material 3 Expressive. Every screen builds from these pieces:
 * lists are segmented groups under a [Section]; highlights are [HeroCard]s; numbers are [StatTile]s;
 * view switches are [SegmentedToggle]s (connected button groups); nothing to show is [Empty].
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

/**
 * A setting that is on or off: the whole row toggles, the switch shows the state. The row keeps its neutral
 * colour; only the switch changes.
 */
@Composable
fun SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    shapes: ListItemShapes,
    hint: String? = null,
) {
    val haptics = rememberHaptics()
    SegmentedListItem(
        onClick = {
            haptics.toggle(!checked)
            onCheckedChange(!checked)
        },
        shapes = shapes,
        colors = groupColors(),
        verticalAlignment = Alignment.CenterVertically,
        supportingContent = hint?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        modifier = Modifier.semantics { stateDescription = if (checked) "On" else "Off" },
    ) { Text(label) }
}

/** A small label on a tonal container: a session's kind, where a task comes from. */
@Composable
fun Tag(
    text: String,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Surface(shape = CircleShape, color = container, contentColor = content) {
        Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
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
        modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        icon?.let {
            ShapeIcon(
                it,
                MaterialShapes.Cookie9Sided,
                MaterialTheme.colorScheme.secondaryContainer,
                MaterialTheme.colorScheme.onSecondaryContainer,
                Modifier.springIn(),
                size = 96.dp,
            )
        }
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * The one highlight of a screen (the session now, degree progress, a problem to fix): a large tonal card with an
 * expressive shape in its corner.
 */
@Composable
fun HeroCard(
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    decoration: ImageVector? = null,
    shape: RoundedPolygon = MaterialShapes.Cookie12Sided,
    onClick: (() -> Unit)? = null,
    body: @Composable ColumnScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motion = MaterialTheme.motionScheme
    // Pressed, the corners tighten and the decoration turns: the card answers the finger, not just a ripple.
    val corner by animateDpAsState(if (pressed) HERO_CORNER_PRESSED else HERO_CORNER, motion.fastSpatialSpec(), label = "corner")
    val turn by animateFloatAsState(
        if (pressed) DECOR_ROTATION + DECOR_PRESS_TURN else DECOR_ROTATION,
        motion.defaultSpatialSpec(),
        label = "turn",
    )
    val inner: @Composable () -> Unit = {
        Box {
            decoration?.let {
                ShapeIcon(
                    it,
                    shape,
                    content.copy(alpha = DECOR_ALPHA),
                    content.copy(alpha = DECOR_ICON_ALPHA),
                    // In the corner and partly cut off by the card, so it never sits under the text.
                    Modifier.align(Alignment.BottomEnd).offset(x = 28.dp, y = 28.dp),
                    size = 160.dp,
                    rotation = turn,
                )
            }
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = body)
        }
    }
    val m = modifier.fillMaxWidth()
    val cardShape = RoundedCornerShape(corner)
    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = cardShape,
            color = container,
            contentColor = content,
            interactionSource = interaction,
            modifier = m.squish(interaction, HERO_SQUISH),
        ) {
            inner()
        }
    } else {
        Surface(shape = cardShape, color = container, contentColor = content, modifier = m) { inner() }
    }
}

/** A message with one action: something to set up (primary) or to fix (error). */
@Composable
fun Banner(
    title: String,
    text: String,
    icon: ImageVector,
    action: String,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    onAction: () -> Unit,
) {
    Surface(shape = MaterialTheme.shapes.largeIncreased, color = container, contentColor = content, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ShapeIcon(icon, MaterialShapes.Cookie9Sided, content, container, size = 48.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
                Text(text, style = MaterialTheme.typography.bodyMedium)
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(containerColor = content, contentColor = container),
                    modifier = Modifier.padding(top = 8.dp),
                ) { Text(action) }
            }
        }
    }
}

/** A number with its label; tappable when it leads somewhere. */
@Composable
fun StatTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accent: Color = MaterialTheme.colorScheme.primary,
    /** Icon, number and label in one row: for a column of tiles beside a hero. */
    horizontal: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val labelText: @Composable () -> Unit = {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    val body: @Composable () -> Unit = {
        if (horizontal) {
            Row(
                Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                icon?.let { ShapeIcon(it, MaterialShapes.Cookie9Sided, accent.copy(alpha = TILE_ICON_ALPHA), accent, size = 44.dp) }
                Text(value, style = MaterialTheme.typography.headlineMediumEmphasized, color = accent, maxLines = 1)
                labelText()
            }
        } else {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                icon?.let { Icon(it, null, tint = accent, modifier = Modifier.size(20.dp)) }
                Text(value, style = MaterialTheme.typography.headlineMediumEmphasized, color = accent, maxLines = 1)
                labelText()
            }
        }
    }
    val color = MaterialTheme.colorScheme.surfaceContainer
    if (onClick != null) {
        val interaction = remember { MutableInteractionSource() }
        Surface(
            onClick = onClick,
            shape = MaterialTheme.shapes.largeIncreased,
            color = color,
            interactionSource = interaction,
            modifier = modifier.squish(interaction),
        ) { body() }
    } else {
        Surface(shape = MaterialTheme.shapes.largeIncreased, color = color, modifier = modifier) { body() }
    }
}

/**
 * One choice of a few (views, filters) as a connected button group. Fills the width when [fill], else hugs its
 * content.
 */
@Composable
fun <T> SegmentedToggle(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    fill: Boolean = true,
    icon: ((T) -> ImageVector?)? = null,
) {
    val haptics = rememberHaptics()
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        options.forEachIndexed { i, o ->
            ToggleButton(
                checked = o == selected,
                onCheckedChange = {
                    if (o != selected) haptics.tick()
                    onSelect(o)
                },
                shapes = connectedShapes(i, options.size),
                modifier = if (fill) Modifier.weight(1f) else Modifier,
            ) {
                icon?.invoke(o)?.let {
                    Icon(it, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                }
                Text(label(o), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Shapes for the [i]th of [n] buttons in a connected button group. */
@Composable
fun connectedShapes(
    i: Int,
    n: Int,
) = when {
    n == 1 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
    i == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
    i == n - 1 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
}

/** An icon and one line of text: time, place. */
@Composable
fun InfoLine(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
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

/** Short text (a course abbreviation, a lecture number) on an expressive shape. */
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
            text.take(MAX_LABEL),
            style = if (text.length <= 3) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = content,
            maxLines = 1,
        )
    }
}

/** The badge shapes courses cycle through, so neighbouring courses are easy to tell apart. */
private val CourseShapes: List<RoundedPolygon>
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

/** Stable shape and colours per course. */
class CourseBadge(
    val shape: RoundedPolygon,
    val container: Color,
    val content: Color,
)

@Composable
fun courseBadge(id: String): CourseBadge {
    val colors = courseColors(id)
    val h = stableHash(id)
    return CourseBadge(CourseShapes[h / CourseHues.size % CourseShapes.size], colors.container, colors.content)
}

/** A course's badge with [text] on it. */
@Composable
fun CourseMark(
    courseId: String,
    text: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
) {
    val b = courseBadge(courseId)
    ShapeLabel(text, b.shape, b.container, b.content, modifier, size)
}

/** First letter of the account on a cookie shape. */
@Composable
fun Avatar(
    email: String?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .clip(MaterialShapes.Cookie9Sided.toShape())
            .background(MaterialTheme.colorScheme.primary)
            .semantics { contentDescription = "Settings and connections" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            email?.firstOrNull()?.uppercase() ?: "?",
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

/** The pill-shaped text field for search and quick add. */
@Composable
fun PillField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    leadingIcon: ImageVector,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    imeAction: ImeAction = ImeAction.Search,
    onAction: () -> Unit = {},
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(leadingIcon, null) },
        trailingIcon = trailing,
        keyboardOptions = KeyboardOptions(imeAction = imeAction),
        keyboardActions = KeyboardActions(onAny = { onAction() }),
        shape = CircleShape,
        colors =
            TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
        modifier = modifier.fillMaxWidth(),
    )
}

private const val ICON_SHARE = 0.5f
private const val TILE_ICON_ALPHA = 0.16f
private const val MAX_LABEL = 5
private const val DECOR_ALPHA = 0.10f
private const val DECOR_ICON_ALPHA = 0.25f
private const val DECOR_ROTATION = 12f
private const val DECOR_PRESS_TURN = 30f
private const val HERO_SQUISH = 0.98f
private val HERO_CORNER = 32.dp
private val HERO_CORNER_PRESSED = 20.dp
private val SCROLLBAR_GAP = 4.dp
private val BOARD_COLUMN = 264.dp
private val BOARD_GAP = 12.dp
private val COLUMN_GAP = 24.dp
private val CARD_CELL = 272.dp
