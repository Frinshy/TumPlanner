package app.tumplanner

import androidx.compose.foundation.focusable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onKeyEvent
import app.tumplanner.data.AppModel
import app.tumplanner.data.NoNotifier
import app.tumplanner.data.NoOfflineVideos
import app.tumplanner.data.Notifier
import app.tumplanner.data.OfflineVideos
import app.tumplanner.data.ThemeMode
import app.tumplanner.shared.client.BlobStore
import app.tumplanner.ui.components.LocalWindowClass
import app.tumplanner.ui.components.WindowClass
import app.tumplanner.ui.lectures.PlayerScreen
import app.tumplanner.ui.shell.MainScreen
import app.tumplanner.ui.shell.Shortcuts
import app.tumplanner.ui.signin.SignInScreen
import app.tumplanner.ui.theme.AppTheme

/**
 * Builds the app model with the build-time [AppConfig] (the server can be changed in the app). Each platform supplies its
 * own storage. The web app passes the values its host serves at runtime (`config.js`) instead.
 */
fun createModel(
    blobs: BlobStore,
    notifier: Notifier = NoNotifier,
    supabaseUrl: String = AppConfig.SUPABASE_URL,
    supabasePublishableKey: String = AppConfig.SUPABASE_PUBLISHABLE_KEY,
    server: String = AppConfig.API_URL,
    isOnline: () -> Boolean? = { null },
    onWidgetFeed: () -> Unit = {},
    offline: OfflineVideos = NoOfflineVideos,
    reach: suspend (url: String) -> Boolean = { true },
): AppModel = AppModel(blobs, supabaseUrl, supabasePublishableKey, server, notifier, isOnline, onWidgetFeed, offline, reach)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun App(model: AppModel) {
    val appearance by model.appearance.collectAsState()
    val dark =
        when (appearance.theme) {
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
    AppTheme(dark = dark, dynamic = appearance.dynamicColor, accent = appearance.accent) {
        // Escape that nothing focused used goes back (desktop and web; Android has its own back); Ctrl/Cmd keys
        // run the shortcuts. The root takes focus at start so keys arrive before anything else is focused.
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        Surface(
            Modifier
                .fillMaxSize()
                .focusRequester(focus)
                .focusable()
                .onKeyEvent(Shortcuts::handle),
        ) {
            val ready by model.ready.collectAsState()
            val session by model.session.collectAsState()
            // Every layout decision (bar or rail, bottom or side sheet, one or two panes) reads this one value.
            BoxWithConstraints(Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalWindowClass provides WindowClass.of(maxWidth)) {
                    when {
                        !ready -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ContainedLoadingIndicator() }
                        session == null -> SignInScreen(model)
                        else -> {
                            val playing by model.playing.collectAsState()
                            // The player covers the main screen, which stays composed so its tab and scroll survive.
                            Box(Modifier.fillMaxSize()) {
                                MainScreen(model)
                                // Keyed by the recording: going to the next lecture starts a fresh player.
                                playing?.let { id -> Surface(Modifier.fillMaxSize()) { key(id) { PlayerScreen(model, id) } } }
                            }
                        }
                    }
                }
            }
        }
    }
}
