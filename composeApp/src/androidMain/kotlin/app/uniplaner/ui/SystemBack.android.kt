package app.uniplaner.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable

@Composable
actual fun SystemBack(onBack: () -> Unit) = BackHandler(onBack = onBack)

@Composable
actual fun TabBack(onBack: () -> Unit) = BackHandler(onBack = onBack)

actual val isMac: Boolean = false
