package app.uniplaner

import android.Manifest
import android.app.Application
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import app.uniplaner.data.AppModel
import app.uniplaner.shared.client.FileBlobStore

/** Holds the one [AppModel] so it survives activity recreation (rotation, dark mode). */
class UniPlanerApp : Application() {
    val notifier by lazy { AndroidNotifier(this) }
    val model: AppModel by lazy { createModel(FileBlobStore(filesDir.toPath().resolve("uniplaner")), notifier) }
}

class MainActivity : ComponentActivity() {
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Content draws behind the system bars; the floating navigation bar and the top app bars pad themselves.
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as UniPlanerApp
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            app.notifier.askPermission = { permission.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
        setContent { App(app.model) }
    }
}
