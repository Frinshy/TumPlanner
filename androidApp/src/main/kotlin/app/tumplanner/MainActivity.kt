package app.tumplanner

import android.Manifest
import android.annotation.SuppressLint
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.tumplanner.data.AndroidOfflineVideos
import app.tumplanner.data.AppModel
import app.tumplanner.shared.client.FileBlobStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch

/** Holds the one [AppModel] so it survives activity recreation (rotation, dark mode). */
class TumPlannerApp : Application() {
    val notifier by lazy { AndroidNotifier(this) }
    val localNetwork by lazy { LocalNetwork(this) }
    private val connectivity by lazy { getSystemService(ConnectivityManager::class.java) }
    val model: AppModel by lazy {
        createModel(
            FileBlobStore(filesDir.toPath().resolve("tumplanner")),
            notifier,
            isOnline = ::online,
            onWidgetFeed = { Widgets.refresh(this) },
            offline = AndroidOfflineVideos(this),
            reach = { localNetwork.reach(it) },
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
    private var localNetworkAnswer: CompletableDeferred<Boolean>? = null
    private val localNetworkPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { localNetworkAnswer?.complete(it) }

    // Only called on Android 17+ (LocalNetwork.reach checks the version first).
    @SuppressLint("InlinedApi")
    private val askLocalNetwork: suspend () -> Boolean = {
        localNetworkAnswer?.cancel()
        CompletableDeferred<Boolean>()
            .also {
                localNetworkAnswer = it
                localNetworkPermission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
            }.await()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Content draws behind the system bars; the floating navigation bar and the top app bars pad themselves.
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as TumPlannerApp
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            app.notifier.askPermission = { permission.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
        app.localNetwork.ask = askLocalNetwork
        setContent { App(app.model) }
        // A server at home saved before Android 17 (or before this permission): ask once when the app is shown.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.model.server.collect { app.localNetwork.reach(it, once = true) }
            }
        }
        // Opened from a notification: go to what it is about. Not again when the activity is recreated.
        if (savedInstanceState == null) openLink(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        val app = application as TumPlannerApp
        // Do not keep a destroyed activity; a newer one (after rotation) has already set its own.
        if (app.localNetwork.ask === askLocalNetwork) app.localNetwork.ask = null
        localNetworkAnswer?.cancel()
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
