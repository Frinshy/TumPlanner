import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import app.uniplaner.App
import app.uniplaner.createModel
import app.uniplaner.shared.client.LocalStorageBlobStore
import app.uniplaner.webNotifier

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val model = createModel(LocalStorageBlobStore(), webNotifier())
    ComposeViewport { App(model) }
}
