package app.uniplaner.data

import app.uniplaner.shared.model.Reminder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The platform's notifications. */
interface Notifier {
    /** False where the platform has none (or the user refused); the settings explain that. */
    val available: Boolean

    /** Shows a notification now. */
    fun show(
        title: String,
        text: String,
    )

    /**
     * Replaces all pending reminders with [reminders]. Android hands them to the system, so they fire with the app
     * closed; desktop and web keep a timer while the app runs.
     */
    fun schedule(reminders: List<Reminder>)

    /** Asks the user for permission where needed (web, Android 13+). */
    fun requestPermission() = Unit
}

object NoNotifier : Notifier {
    override val available = false

    override fun show(
        title: String,
        text: String,
    ) = Unit

    override fun schedule(reminders: List<Reminder>) = Unit
}

/** Fires reminders from a coroutine while the app runs (desktop, web). Reminders already past are dropped. */
class TimerNotifier(
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val isAvailable: () -> Boolean,
    private val display: (title: String, text: String) -> Unit,
    private val permission: () -> Unit = {},
) : Notifier {
    override val available get() = isAvailable()

    private var job: Job? = null
    private val shown = mutableSetOf<String>()

    override fun show(
        title: String,
        text: String,
    ) = display(title, text)

    override fun schedule(reminders: List<Reminder>) {
        job?.cancel()
        val pending = reminders.filter { it.at > now() && it.key !in shown }.sortedBy { it.at }
        job =
            scope.launch {
                for (r in pending) {
                    delay((r.at - now()).coerceAtLeast(0))
                    shown += r.key
                    display(r.title, r.text)
                }
            }
    }

    override fun requestPermission() = permission()
}
