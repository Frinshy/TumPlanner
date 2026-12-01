package app.tumplanner.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.defaultScrollbarStyle
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Whether scrollbars show. Always in the app; the screenshot renderer turns them off for its phone-sized pictures,
 * since a phone has none.
 */
val LocalShowScrollbars = staticCompositionLocalOf { true }

/** A draggable pill scrollbar in the theme's colours. */
@Composable
private fun style() =
    defaultScrollbarStyle().copy(
        thickness = 6.dp,
        shape = CircleShape,
        unhoverColor = MaterialTheme.colorScheme.outlineVariant,
        hoverColor = MaterialTheme.colorScheme.outline,
    )

@Composable
actual fun ListScrollbar(
    state: LazyListState,
    modifier: Modifier,
) {
    if (LocalShowScrollbars.current) VerticalScrollbar(rememberScrollbarAdapter(state), modifier, style = style())
}

@Composable
actual fun ColumnScrollbar(
    state: ScrollState,
    modifier: Modifier,
) {
    if (LocalShowScrollbars.current) VerticalScrollbar(rememberScrollbarAdapter(state), modifier, style = style())
}

@Composable
actual fun GridScrollbar(
    state: LazyGridState,
    modifier: Modifier,
) {
    if (LocalShowScrollbars.current) VerticalScrollbar(rememberScrollbarAdapter(state), modifier, style = style())
}

actual val hoverTooltips: Boolean = true
