@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package app.tumplanner.ui.shell

import androidx.compose.runtime.Composable

/** Escape runs it; the root of the app passes the key on to [BackDispatcher] when nothing focused used it. */
@Composable
actual fun SystemBack(onBack: () -> Unit) = BackDispatcher.Register(onBack)

/** No gesture to follow: Escape goes back at once. */
@Composable
actual fun PredictiveBack(
    onProgress: (BackProgress) -> Unit,
    onCancel: () -> Unit,
    onBack: () -> Unit,
) = BackDispatcher.Register(onBack)

@Composable
actual fun TabBack(onBack: () -> Unit) = Unit

actual val isMac: Boolean = macPlatform()

private fun macPlatform(): Boolean = js("navigator.platform.indexOf('Mac') >= 0")
