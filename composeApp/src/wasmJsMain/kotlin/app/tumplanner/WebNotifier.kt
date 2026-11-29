@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package app.tumplanner

import app.tumplanner.data.NoticeKind
import app.tumplanner.data.Notifier
import app.tumplanner.data.NotifyAccess
import app.tumplanner.data.TimerNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.time.Clock

/** Browser notifications while the tab is open. The browser asks the user once ([Notifier.requestPermission]). */
fun webNotifier(): Notifier =
    TimerNotifier(
        CoroutineScope(SupervisorJob() + Dispatchers.Default),
        { Clock.System.now().toEpochMilliseconds() },
        accessNow = {
            when (permission()) {
                "granted" -> NotifyAccess.ALLOWED
                "denied" -> NotifyAccess.BLOCKED
                "default" -> NotifyAccess.ASK
                else -> NotifyAccess.UNSUPPORTED
            }
        },
        display = { n ->
            if (permission() == "granted") {
                notify(if (n.kind == NoticeKind.DEADLINE) "Due soon: ${n.title}" else n.title, n.text, n.tag)
            }
        },
        permission = ::askPermission,
    )

/** "granted", "denied", "default", or "" where the browser has no notifications. */
private fun permission(): String = js("typeof Notification === 'undefined' ? '' : Notification.permission")

private fun askPermission(): Unit = js("{ if (typeof Notification !== 'undefined') Notification.requestPermission(); }")

/** A click brings the tab to the front. The same [tag] replaces an older notification. */
private fun notify(
    title: String,
    body: String,
    tag: String,
): Unit =
    js(
        """{
        const n = new Notification(title, { body: body, tag: tag, icon: 'icon.png' });
        n.onclick = () => { window.focus(); n.close(); };
    }""",
    )
