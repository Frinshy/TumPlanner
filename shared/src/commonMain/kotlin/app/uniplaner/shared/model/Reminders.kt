package app.uniplaner.shared.model

/** A notification to show at [at] (epoch ms). [key] is stable, so rescheduling does not show it twice. */
data class Reminder(
    val key: String,
    val at: Long,
    val title: String,
    val text: String,
)

/** Pure planning, so it can be tested without a platform. */
object Reminders {
    val OFFSETS_MIN = listOf(24 * 60, 2 * 60)
    private const val HORIZON_MS = 14 * 24 * 3_600_000L
    private const val MAX = 60
    private const val MS_PER_MIN = 60_000L
    private const val MIN_PER_H = 60

    /** Reminders [OFFSETS_MIN] before each open deadline in the next two weeks, soonest first. */
    fun deadlines(
        tasks: List<TaskView>,
        courseName: (String?) -> String?,
        now: Long,
    ): List<Reminder> =
        tasks
            .filter { t -> !t.done && t.due.let { it != null && it > now && it <= now + HORIZON_MS } }
            .flatMap { t ->
                val due = t.due ?: 0
                OFFSETS_MIN.mapNotNull { off ->
                    val at = due - off * MS_PER_MIN
                    if (at <= now) return@mapNotNull null
                    val text = listOfNotNull(t.title, courseName(t.courseId) ?: t.courseName).joinToString(" · ")
                    Reminder("due:${t.id}:$due:$off", at, "Due in ${off / MIN_PER_H} h", text)
                }
            }.sortedBy { it.at }
            .take(MAX)

    /** Ids in [current] that were not in [known]. Nothing when there is no baseline yet (first sync). */
    fun added(
        known: Set<String>?,
        current: Set<String>,
    ): Set<String> = if (known.isNullOrEmpty()) emptySet() else current - known
}
