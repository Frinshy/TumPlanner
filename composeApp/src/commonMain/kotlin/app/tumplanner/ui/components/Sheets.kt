@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.tumplanner.ui.shell.SystemBack
import app.tumplanner.ui.theme.Dimens

/** Where an [AdaptiveSheet] shows up. */
enum class SheetPlacement {
    /** Inline in the details pane beside the list (expanded and large windows). */
    PANE,

    /** A modal bottom sheet (phones). */
    BOTTOM,

    /** A modal side sheet from the trailing edge (medium windows). */
    SIDE,
}

/** Set to [SheetPlacement.PANE] by the details pane; elsewhere the window size decides. */
internal val LocalSheetPlacement = compositionLocalOf<SheetPlacement?> { null }

/**
 * Details of one thing (a task, a session, a connection). In the details pane on wide windows, a bottom sheet on
 * phones, a side sheet in between. The header is always the same: an optional [overline], the [title], a close
 * button where there is no swipe to close. [content] scrolls.
 */
@Composable
fun AdaptiveSheet(
    title: String,
    onDismiss: () -> Unit,
    overline: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val placement =
        LocalSheetPlacement.current ?: if (LocalWindowClass.current.compact) SheetPlacement.BOTTOM else SheetPlacement.SIDE
    when (placement) {
        SheetPlacement.PANE -> {
            SystemBack(onDismiss)
            SheetBody(title, overline, closable = true, fill = true, onClose = onDismiss, content = content)
        }
        SheetPlacement.BOTTOM ->
            ModalBottomSheet(onDismissRequest = onDismiss, sheetState = fullSheetState()) {
                SheetBody(title, overline, closable = false, fill = false, onClose = onDismiss, content = content)
            }
        SheetPlacement.SIDE ->
            SideSheet(onDismiss) { close -> SheetBody(title, overline, closable = true, fill = true, onClose = close, content = content) }
    }
}

@Composable
private fun SheetBody(
    title: String,
    overline: (@Composable () -> Unit)?,
    closable: Boolean,
    fill: Boolean,
    onClose: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth().then(if (fill) Modifier.fillMaxHeight() else Modifier)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = if (closable) 12.dp else 24.dp, top = if (closable) 12.dp else 0.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f).padding(top = if (closable) 12.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                overline?.invoke()
                Text(title, style = MaterialTheme.typography.headlineSmallEmphasized, modifier = Modifier.semantics { heading() })
            }
            if (closable) Tip("Close (Esc)") { IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Close") } }
        }
        Column(
            Modifier
                .weight(1f, fill = fill)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(top = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            content = content,
        )
    }
}

/**
 * A form (new task, new event, a module): a bottom sheet on phones, a dialog on wider windows. [actions] (usually
 * [FormActions]) sit at the end, outside the scrolling fields.
 */
@Composable
fun FormSheet(
    title: String,
    onDismiss: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val body: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth()) {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.padding(horizontal = 24.dp).padding(top = 24.dp).semantics { heading() },
            )
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                content = content,
            )
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        }
    }
    if (LocalWindowClass.current.compact) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = fullSheetState(),
            modifier = Modifier.imePadding(),
        ) { body() }
    } else {
        SystemBack(onDismiss)
        Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier =
                    Modifier
                        .padding(24.dp)
                        .widthIn(max = Dimens.dialog)
                        .fillMaxWidth()
                        .heightIn(max = 720.dp),
            ) { body() }
        }
    }
}

/** A bottom sheet that opens fully: details and forms are short enough to show at once. */
@Composable
private fun fullSheetState(): SheetState =
    rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))

/** Cancel and the form's main action, the same in every form. */
@Composable
fun FormActions(
    confirm: String,
    enabled: Boolean,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    TextButton(onClick = onCancel) { Text("Cancel") }
    Button(onClick = onConfirm, enabled = enabled) { Text(confirm) }
}

/** Modal side sheet: slides in from the trailing edge over a scrim; a tap on the scrim, Escape or back closes it. */
@Composable
private fun SideSheet(
    onDismiss: () -> Unit,
    content: @Composable (close: () -> Unit) -> Unit,
) {
    val shown = remember { MutableTransitionState(false).apply { targetState = true } }
    val close = { shown.targetState = false }
    // Leave the composition only after the exit animation ran.
    LaunchedEffect(shown.isIdle, shown.currentState) {
        if (shown.isIdle && !shown.currentState && !shown.targetState) onDismiss()
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // The dialog draws the scrim; this layer only turns a tap on it into close.
        Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = close)) {
            AnimatedVisibility(
                shown,
                modifier = Modifier.align(Alignment.CenterEnd),
                enter = slideInHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec()) { it } + fadeIn(),
                exit = slideOutHorizontally(MaterialTheme.motionScheme.fastSpatialSpec()) { it } + fadeOut(),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier =
                        Modifier
                            .fillMaxHeight()
                            .safeDrawingPadding()
                            .padding(Dimens.paneGap)
                            .widthIn(max = Dimens.detailPane)
                            .fillMaxWidth()
                            // Taps inside the sheet must not reach the scrim's close.
                            .clickable(remember { MutableInteractionSource() }, null) {},
                ) { content(close) }
            }
        }
    }
}
