package app.tumplanner

import android.Manifest
import android.app.Application
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import app.tumplanner.data.AndroidOfflineVideos
import app.tumplanner.data.AppModel
import app.tumplanner.shared.client.FileBlobStore

/** Holds the one [AppModel] so it survives activity recreation (rotation, dark mode). */
class TumPlannerApp : Application() {
    val notifier by lazy { AndroidNotifier(this) }
    private val connectivity by lazy { getSystemService(ConnectivityManager::class.java) }
    val model: AppModel by lazy {
        createModel(
            FileBlobStore(filesDir.toPath().resolve("tumplanner")),
            notifier,
            isOnline = ::online,
            onWidgetFeed = { Widgets.refresh(this) },
            offline = AndroidOfflineVideos(this),
        ).also { m ->
            // Sync as soon as a network comes up again.
            connectivity.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) = m.wake()
                },
            )
        }
    }

    private fun online(): Boolean =
        connectivity.activeNetwork
            ?.let { connectivity.getNetworkCapabilities(it) }
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}

class MainActivity : ComponentActivity() {
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Content draws behind the system bars; the floating navigation bar and the top app bars pad themselves.
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as TumPlannerApp
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            app.notifier.askPermission = { permission.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
        setContent { App(app.model) }
        // Opened from a notification: go to what it is about. Not again when the activity is recreated.
        if (savedInstanceState == null) openLink(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openLink(intent)
    }

    private fun openLink(intent: Intent) {
        intent.getStringExtra(AndroidNotifier.EXTRA_LINK)?.let { (application as TumPlannerApp).model.openLink(it) }
    }

    override fun onStart() {
        super.onStart()
        // Back in the foreground: catch up with what changed meanwhile, and keep syncing often while shown.
        (application as TumPlannerApp).model.setForeground(true)
    }

    override fun onStop() {
        super.onStop()
        (application as TumPlannerApp).model.setForeground(false)
    }
}
