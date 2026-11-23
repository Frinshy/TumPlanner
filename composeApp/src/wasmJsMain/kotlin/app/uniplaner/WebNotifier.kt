@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package app.uniplaner

import app.uniplaner.data.Notifier
import app.uniplaner.data.TimerNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.time.Clock

/** Browser notifications while the tab is open. The browser asks the user once ([Notifier.requestPermission]). */
fun webNotifier(): Notifier =
    TimerNotifier(
        CoroutineScope(SupervisorJob() + Dispatchers.Default),
        { Clock.System.now().toEpochMilliseconds() },
        isAvailable = ::granted,
        display = { t, m -> if (granted()) notify(t, m) },
        permission = ::askPermission,
    )

private fun granted(): Boolean = js("typeof Notification !== 'undefined' && Notification.permission === 'granted'")

private fun askPermission(): Unit = js("{ if (typeof Notification !== 'undefined') Notification.requestPermission(); }")

private fun notify(
    title: String,
    body: String,
): Unit = js("{ new Notification(title, { body: body }); }")
