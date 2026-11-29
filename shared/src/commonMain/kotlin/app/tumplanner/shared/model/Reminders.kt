package app.tumplanner.shared.model

/**
 * A deadline notification to show at [at] (epoch ms). [key] is stable, so rescheduling does not show it twice.
 * All reminders of one task share [taskId]: a later one replaces the earlier one, and ticking the task off
 * clears it.
 */
data class Reminder(
    val key: String,
    val at: Long,
    val title: String,
    val text: String,
    /** The task it reminds of; empty for other reminders (a study timer, the morning digest), which use [link]. */
    val taskId: String,
    val link: String? = null,
)

/** Pure planning, so it can be tested without a platform. */
object Reminders {
    /** What the settings offer, in minutes before the deadline, longest first. */
    val OPTIONS_MIN = listOf(7 * 24 * 60, 3 * 24 * 60, 24 * 60, 6 * 60, 2 * 60, 60, 30)
    val DEFAULT_MIN = listOf(24 * 60, 2 * 60)

    /** Deadlines this far beyond the longest offset are planned on a later run. */
    private const val HORIZON_MS = 14 * 24 * 3_600_000L
    private const val MAX = 60
    private const val MS_PER_MIN = 60_000L
    private const val MIN_PER_H = 60
    private const val MIN_PER_DAY = 24 * 60
    private const val DAYS_PER_WEEK = 7

    /** Reminders [offsets] (minutes) before each open deadline coming up, soonest first. */
    fun deadlines(
        tasks: List<TaskView>,
        courseName: (String?) -> String?,
        now: Long,
        offsets: List<Int> = DEFAULT_MIN,
    ): List<Reminder> {
        val horizon = now + HORIZON_MS + (offsets.maxOrNull() ?: 0) * MS_PER_MIN
        return tasks
            .filter { t -> !t.done && t.due.let { it != null && it > now && it <= horizon } }
            .flatMap { t ->
                val due = t.due ?: 0
                offsets.distinct().mapNotNull { off ->
                    val at = due - off * MS_PER_MIN
                    if (at <= now) return@mapNotNull null
                    val text = listOfNotNull("Due in ${span(off)}", courseName(t.courseId) ?: t.courseName).joinToString(" · ")
                    Reminder("due:${t.id}:$due:$off", at, t.title, text, t.id)
                }
            }.sortedBy { it.at }
            .take(MAX)
    }

    /** "30 min", "2 hours", "1 day", "1 week". */
    fun span(min: Int): String {
        fun n(
            v: Int,
            unit: String,
        ) = if (v == 1) "1 $unit" else "$v ${unit}s"
        return when {
            min < MIN_PER_H -> "$min min"
            min < MIN_PER_DAY -> n(min / MIN_PER_H, "hour")
            min % (MIN_PER_DAY * DAYS_PER_WEEK) == 0 -> n(min / (MIN_PER_DAY * DAYS_PER_WEEK), "week")
            else -> n(min / MIN_PER_DAY, "day")
        }
    }

    /** Ids in [current] that were not in [known]. Nothing when there is no baseline yet (first sync). */
    fun added(
        known: Set<String>?,
        current: Set<String>,
    ): Set<String> = if (known.isNullOrEmpty()) emptySet() else current - known

    /** "a, b, c and 2 more". */
    fun list(
        items: List<String>,
        shown: Int = 3,
    ): String =
        if (items.size <= shown) {
            items.joinToString(", ")
        } else {
            items.take(shown).joinToString(", ") + " and ${items.size - shown} more"
        }
}
