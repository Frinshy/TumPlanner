@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import app.tumplanner.App
import app.tumplanner.AppConfig
import app.tumplanner.createModel
import app.tumplanner.shared.client.LocalStorageBlobStore
import app.tumplanner.webNotifier
import kotlinx.browser.document
import kotlinx.browser.window

/**
 * Settings from `config.js` (window.TUMPLANNER_CONFIG), which the deploy stack fills from its `.env` at runtime. Missing
 * or empty keys fall back to the build-time [AppConfig]; an empty `apiUrl` from the host means the page's own origin.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    fun setting(key: String) = runtimeSetting(key)?.takeIf { it.isNotBlank() }
    val server =
        when (val api = runtimeSetting("apiUrl")) {
            null -> AppConfig.API_URL
            "" -> pageOrigin()
            else -> api
        }
    val model =
        createModel(
            LocalStorageBlobStore(),
            webNotifier(),
            supabaseUrl = setting("supabaseUrl") ?: AppConfig.SUPABASE_URL,
            supabasePublishableKey = setting("supabasePublishableKey") ?: AppConfig.SUPABASE_PUBLISHABLE_KEY,
            server = server,
            isOnline = { navigatorOnline() },
        )
    // Sync as soon as the network is back or the tab is looked at again; rarely while the tab is hidden.
    window.addEventListener("online", { model.wake() })
    model.setForeground(pageVisible())
    document.addEventListener("visibilitychange", { model.setForeground(pageVisible()) })
    ComposeViewport { App(model) }
}

private fun runtimeSetting(key: String): String? =
    js("{ var c = window.TUMPLANNER_CONFIG; var v = c ? c[key] : undefined; return typeof v === 'string' ? v : null; }")

private fun navigatorOnline(): Boolean = js("navigator.onLine")

private fun pageVisible(): Boolean = js("document.visibilityState === 'visible'")

private fun pageOrigin(): String = js("window.location.origin")
