package app.tumplanner.ui.settings

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

actual val embeddedLoginSupported: Boolean = true

/** System WebView. Its CookieManager also returns HttpOnly cookies, which page scripts cannot read. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
actual fun EmbeddedBrowser(
    modifier: Modifier,
    onReady: (EmbeddedPage) -> Unit,
) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                webViewClient = WebViewClient()
                onReady(Page(this))
            }
        },
        onRelease = { it.destroy() },
    )
}

private class Page(
    private val view: WebView,
) : EmbeddedPage {
    private val cookies = CookieManager.getInstance()

    override fun load(url: String) = view.loadUrl(url)

    override suspend fun cookie(
        origin: String,
        name: String,
    ): String? =
        cookies
            .getCookie(origin)
            ?.split(';')
            ?.map { it.trim() }
            ?.firstOrNull { it.startsWith("$name=") }
            ?.substringAfter('=')
            ?.takeIf { it.isNotEmpty() }

    override suspend fun clearCookie(
        origin: String,
        name: String,
    ) = suspendCoroutine { cont ->
        cookies.setCookie(origin, "$name=; Max-Age=0; Path=/; Secure") { cont.resume(Unit) }
    }
}
