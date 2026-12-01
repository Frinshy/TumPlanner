package app.tumplanner.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Touch lists on Android show no scrollbar. */
@Composable
actual fun ListScrollbar(
    state: LazyListState,
    modifier: Modifier,
) = Unit

@Composable
actual fun ColumnScrollbar(
    state: ScrollState,
    modifier: Modifier,
) = Unit

@Composable
actual fun GridScrollbar(
    state: LazyGridState,
    modifier: Modifier,
) = Unit

actual val hoverTooltips: Boolean = false
