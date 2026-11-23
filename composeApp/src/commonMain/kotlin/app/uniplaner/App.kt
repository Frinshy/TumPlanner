package app.uniplaner

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.uniplaner.data.AppModel
import app.uniplaner.data.NoNotifier
import app.uniplaner.data.Notifier
import app.uniplaner.shared.client.BlobStore
import app.uniplaner.ui.MainScreen
import app.uniplaner.ui.PlayerScreen
import app.uniplaner.ui.SignInScreen
import app.uniplaner.ui.theme.AppTheme

/** Builds the app model with the build-time [AppConfig]. Each platform supplies its own storage. */
fun createModel(
    blobs: BlobStore,
    notifier: Notifier = NoNotifier,
): AppModel = AppModel(blobs, AppConfig.SUPABASE_URL, AppConfig.SUPABASE_PUBLISHABLE_KEY, AppConfig.API_URL, notifier)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun App(model: AppModel) {
    AppTheme {
        Surface(Modifier.fillMaxSize()) {
            val ready by model.ready.collectAsState()
            val session by model.session.collectAsState()
            when {
                !ready -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ContainedLoadingIndicator() }
                session == null -> SignInScreen(model)
                else -> {
                    val playing by model.playing.collectAsState()
                    // The player covers the main screen, which stays composed so its tab and scroll survive.
                    Box(Modifier.fillMaxSize()) {
                        MainScreen(model)
                        playing?.let { id -> Surface(Modifier.fillMaxSize()) { PlayerScreen(model, id) } }
                    }
                }
            }
        }
    }
}
