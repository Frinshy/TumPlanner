package app.tumplanner.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import javafx.application.Platform
import javafx.embed.swing.JFXPanel
import javafx.scene.Scene
import javafx.scene.web.WebView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.CookieHandler
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.URI

actual val embeddedLoginSupported: Boolean = true

/**
 * JavaFX WebView (WebKit), shipped with the app as a library: nothing to download at runtime.
 * WebView keeps its cookies in the JVM-wide [CookieHandler]. We install a plain [CookieManager] there before the
 * first page loads, so we can read HttpOnly cookies, which page scripts cannot.
 */
internal object Fx {
    val cookies: CookieManager by lazy {
        CookieManager(null, CookiePolicy.ACCEPT_ALL).also { CookieHandler.setDefault(it) }
    }

    init {
        // Closing the login panel must not shut the JavaFX toolkit down; the next login needs it again.
        Platform.setImplicitExit(false)
    }

    /**
     * Starts JavaFX if needed. Starting it pumps AWT events on the calling thread, so it must not run on the
     * event thread: a pointer event dispatched mid-measure makes Compose re-enter layout and crash.
     */
    fun start() {
        try {
            Platform.startup {}
        } catch (
            @Suppress("SwallowedException") e: IllegalStateException,
        ) {
            // Already running.
        }
    }
}

@Composable
actual fun EmbeddedBrowser(
    modifier: Modifier,
    onReady: (EmbeddedPage) -> Unit,
) {
    // Created after composition and measure, once JavaFX runs: see Fx.start.
    var panel by remember { mutableStateOf<JFXPanel?>(null) }
    LaunchedEffect(Unit) {
        Fx.cookies
        withContext(Dispatchers.IO) { Fx.start() }
        panel =
            JFXPanel().also { p ->
                Platform.runLater {
                    val view = WebView()
                    p.scene = Scene(view)
                    onReady(Page(view))
                }
            }
    }
    val p = panel ?: return
    DisposableEffect(p) {
        onDispose { Platform.runLater { (p.scene?.root as? WebView)?.engine?.load(null) } }
    }
    SwingPanel(factory = { p }, modifier = modifier)
}

private class Page(
    private val view: WebView,
) : EmbeddedPage {
    override fun load(url: String) = Platform.runLater { view.engine.load(url) }

    override suspend fun cookie(
        origin: String,
        name: String,
    ): String? =
        Fx.cookies.cookieStore
            .get(URI(origin))
            .firstOrNull { it.name == name && !it.hasExpired() }
            ?.value
            ?.takeIf { it.isNotEmpty() }

    override suspend fun clearCookie(
        origin: String,
        name: String,
    ) {
        val store = Fx.cookies.cookieStore
        store.get(URI(origin)).filter { it.name == name }.forEach { store.remove(null, it) }
    }
}
