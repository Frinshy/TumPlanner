package app.tumplanner

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI

/**
 * Android 17 asks the user before an app talks to a device on the local network. Many users run their server on a
 * box at home (deploy/README.md), so the app asks before it uses such a server. Servers on the internet need nothing.
 */
class LocalNetwork(
    private val context: Context,
) {
    /** Set by the activity while it exists: shows Android's question and returns the answer. */
    var ask: (suspend () -> Boolean)? = null

    /** Servers already asked about at start, so a "no" is not asked again each time the app comes back. */
    private val asked = mutableSetOf<String>()

    /**
     * Whether the app may reach [url]: true for servers on the internet, or when access is granted (asking first).
     * With [once], asks at most once per server and process: for the saved server when the app starts.
     */
    suspend fun reach(
        url: String,
        once: Boolean = false,
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN || granted() || !isLocal(url)) return true
        if (once && !asked.add(url)) return false
        return withContext(Dispatchers.Main) { ask?.invoke() } ?: false
    }

    @RequiresApi(Build.VERSION_CODES.CINNAMON_BUN)
    private fun granted() = context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED

    /** Whether [url]'s host is on the local network: a private or link-local address, or an mDNS name. */
    private suspend fun isLocal(url: String): Boolean {
        val host = runCatching { URI(url).host }.getOrNull() ?: return false
        if (host.endsWith(".local", ignoreCase = true)) return true
        val addresses = withContext(Dispatchers.IO) { runCatching { InetAddress.getAllByName(host).toList() }.getOrNull() }
        return addresses.orEmpty().any { it.isSiteLocalAddress || it.isLinkLocalAddress || it.isUniqueLocal() }
    }

    // fc00::/7, IPv6's private range; InetAddress.isSiteLocalAddress only knows the old fec0::/10.
    private fun InetAddress.isUniqueLocal() = this is Inet6Address && (address[0].toInt() and ULA_MASK) == ULA_PREFIX

    private companion object {
        const val ULA_MASK = 0xFE
        const val ULA_PREFIX = 0xFC
    }
}
