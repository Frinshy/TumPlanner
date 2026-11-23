package app.uniplaner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.data.label
import app.uniplaner.shared.model.Source
import kotlinx.coroutines.delay

/** A site we log in to through TUM login in an embedded browser, to take its `jwt` session cookie. */
enum class LoginSite(
    val source: Source,
    val start: String,
    val origin: String,
    val hint: String,
) {
    // Starts the OIDC "TUM Login" directly. Artemis sets the cookie on its server before its web app loads,
    // so this also works in engines that cannot run that app (JavaFX WebView lacks WebAssembly and crypto.subtle).
    ARTEMIS(
        Source.ARTEMIS,
        "https://artemis.tum.de/oauth2/authorization/oidc?rememberMe=true",
        "https://artemis.tum.de",
        "Log in with your TUM ID. Tick \"keep me logged in\" so the next site needs only one click.",
    ),
    TUMLIVE(
        Source.TUMLIVE,
        "https://live.rbg.tum.de/saml/out",
        "https://live.rbg.tum.de",
        "Log in with your TUM ID. If you just logged in to Artemis, this is one click.",
    ),
}

/** The platform's embedded browser, as the login flow needs it. */
interface EmbeddedPage {
    fun load(url: String)

    /** Value of cookie [name] for [origin], including HttpOnly cookies; null if not set. */
    suspend fun cookie(
        origin: String,
        name: String,
    ): String?

    suspend fun clearCookie(
        origin: String,
        name: String,
    )
}

/** False on the web: a web page cannot read another site's cookies. */
expect val embeddedLoginSupported: Boolean

/** An embedded browser filling [modifier]. Calls [onReady] once it can load pages. */
@Composable
expect fun EmbeddedBrowser(
    modifier: Modifier,
    onReady: (EmbeddedPage) -> Unit,
)

/**
 * Logs in to each of [sites] in turn and hands each session cookie to the server. TUM login runs on TUM's own
 * pages, so the password and 2FA never pass through UniPlaner. After the first site, TUM login usually remembers
 * the user, so the next site takes one click.
 */
@Composable
fun SessionLoginFlow(
    model: AppModel,
    sites: List<LoginSite>,
    onClose: () -> Unit,
) {
    var page by remember { mutableStateOf<EmbeddedPage?>(null) }
    var step by remember { mutableIntStateOf(0) }
    val site = sites.getOrNull(step)
    if (site == null) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    LaunchedEffect(page, step) {
        val p = page ?: return@LaunchedEffect
        // An old cookie may belong to a session the site already ended; start from a fresh login.
        p.clearCookie(site.origin, COOKIE)
        p.load(site.start)
        while (true) {
            delay(POLL_MS)
            val value = p.cookie(site.origin, COOKIE)?.takeIf { JWT.matches(it) } ?: continue
            model.connect(site.source, value)
            step++
            break
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val counter = if (sites.size > 1) " (${step + 1} of ${sites.size})" else ""
                Text("Connect ${site.source.label}$counter", style = MaterialTheme.typography.titleMedium)
                Text(site.hint, style = MaterialTheme.typography.bodySmall)
            }
            if (step < sites.lastIndex) TextButton(onClick = { step++ }) { Text("Skip") }
            TextButton(onClick = onClose) { Text("Cancel") }
        }
        EmbeddedBrowser(Modifier.weight(1f).fillMaxWidth()) { page = it }
    }
}

private const val COOKIE = "jwt"
private const val POLL_MS = 1_000L
private val JWT = Regex("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+")
