package app.uniplaner

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import app.uniplaner.data.AppModel
import app.uniplaner.shared.client.FileBlobStore

/** Holds the one [AppModel] so it survives activity recreation (rotation, dark mode). */
class UniPlanerApp : Application() {
    val model: AppModel by lazy { createModel(FileBlobStore(filesDir.toPath().resolve("uniplaner"))) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val model = (application as UniPlanerApp).model
        setContent { App(model) }
    }
}
