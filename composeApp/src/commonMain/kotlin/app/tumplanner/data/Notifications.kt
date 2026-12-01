package app.tumplanner.data

import app.tumplanner.shared.model.Reminder
import app.tumplanner.shared.model.Source
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Which system channel a notification goes to; on Android each can be silenced on its own. */
enum class NoticeKind { DEADLINE, NEWS, ACCOUNT }

/**
 * A notification to show now. Notices with the same [tag] replace each other. [link] says what a tap opens
 * (see [Links]); null opens the app where it was.
 */
data class Notice(
    val kind: NoticeKind,
    val tag: String,
    val title: String,
    val text: String,
    val link: String? = null,
)

/** Where a tapped notification or widget leads. Plain strings, so they fit in an Android intent. */
object Links {
    const val TODAY = "today"
    const val TASKS = "tasks"
    const val LECTURES = "lectures"
    const val SETTINGS = "settings"

    /** The list of notifications sent. */
    const val NOTIFICATIONS = "notifications"

    /** The Customize page, above Settings. */
    const val CUSTOMIZE = "customize"
    const val TASK = "task:"
    const val CONNECTOR = "connector:"
    const val CALENDAR = "calendar"
    const val EVENT = "event:"

    /** The study timer. */
    const val TIMER = "timer"

    /** App shortcuts: the new-task form, and the recording last watched. */
    const val NEW_TASK = "new-task"
    const val RESUME = "resume"

    fun task(id: String) = TASK + id

    fun event(id: String) = EVENT + id

    fun connector(source: Source) = CONNECTOR + source.name

    /** Shared by every reminder of one task, so the 2 h reminder replaces the 24 h one. */
    fun dueTag(taskId: String) = "due:$taskId"

    fun of(r: Reminder) =
        if (r.taskId.isEmpty()) {
            Notice(NoticeKind.NEWS, r.key, r.title, r.text, r.link)
        } else {
            Notice(NoticeKind.DEADLINE, dueTag(r.taskId), r.title, r.text, task(r.taskId))
        }
}

/** Whether this device may show notifications, and what the user can do about it. */
enum class NotifyAccess {
    ALLOWED,

    /** Not decided yet: [Notifier.requestPermission] shows the system's question. */
    ASK,

    /** Refused; only the system or browser settings can turn them back on. */
    BLOCKED,

    /** The platform has none (a desktop without libnotify or a tray, an old browser). */
    UNSUPPORTED,
}

/** The platform's notifications. */
interface Notifier {
    /** Read again whenever the settings show it: the user may change it in the system settings at any time. */
    val access: NotifyAccess

    /** Shows a notification now. */
    fun show(notice: Notice)

    /**
     * Replaces all pending reminders with [reminders]. Android hands them to the system, so they fire with the app
     * closed; desktop and web keep a timer while the app runs.
     */
    fun schedule(reminders: List<Reminder>)

    /** Removes a notification still on screen, e.g. the reminder of a task just ticked off. */
    fun dismiss(tag: String) = Unit

    /** Asks the user for permission where needed (web, Android 13+). */
    fun requestPermission() = Unit

    /** Opens the system's notification settings for the app, where [NotifyAccess.BLOCKED] can be undone. */
    fun openSettings() = Unit

    /** Whether [openSettings] does anything here. */
    val canOpenSettings: Boolean get() = false

    /** Scheduled reminders appear while the app is closed (Android); elsewhere only while it runs. */
    val firesWhileClosed: Boolean get() = false
}

object NoNotifier : Notifier {
    override val access = NotifyAccess.UNSUPPORTED

    override fun show(notice: Notice) = Unit

    override fun schedule(reminders: List<Reminder>) = Unit
}

/**
 * Fires reminders from a coroutine while the app runs (desktop, web). Reminders already past are dropped.
 * Waits in short steps against the wall clock, so a laptop waking from sleep catches up instead of
 * firing late by however long it slept.
 */
class TimerNotifier(
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val accessNow: () -> NotifyAccess,
    private val display: (Notice) -> Unit,
    private val permission: () -> Unit = {},
) : Notifier {
    override val access get() = accessNow()

    private var job: Job? = null
    private val shown = mutableSetOf<String>()

    override fun show(notice: Notice) = display(notice)

    override fun schedule(reminders: List<Reminder>) {
        job?.cancel()
        val pending = reminders.filter { it.at > now() && it.key !in shown }.sortedBy { it.at }
        job =
            scope.launch {
                for (r in pending) {
                    while (now() < r.at) delay((r.at - now()).coerceIn(1, STEP_MS))
                    shown += r.key
                    display(Links.of(r))
                }
            }
    }

    override fun requestPermission() = permission()

    private companion object {
        const val STEP_MS = 60_000L
    }
}
