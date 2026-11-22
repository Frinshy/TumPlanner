import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import app.uniplaner.App
import app.uniplaner.createModel
import app.uniplaner.shared.client.LocalStorageBlobStore

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val model = createModel(LocalStorageBlobStore())
    ComposeViewport { App(model) }
}
