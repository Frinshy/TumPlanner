package app.tumplanner.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

actual val embeddedLoginSupported: Boolean = false

@Composable
actual fun EmbeddedBrowser(
    modifier: Modifier,
    onReady: (EmbeddedPage) -> Unit,
) = Unit
