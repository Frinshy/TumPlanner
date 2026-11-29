package app.tumplanner.shared.model

/** What happened on one day: tasks ticked off, recordings finished, minutes studied. */
data class DayActivity(
    val done: Int = 0,
    val watched: Int = 0,
    val studyMin: Int = 0,
) {
    /** One number for the heatmap: a task or a recording counts 1, half an hour of study counts 1. */
    val score: Int get() = done + watched + studyMin / STUDY_UNIT_MIN

    val any: Boolean get() = done > 0 || watched > 0 || studyMin > 0

    companion object {
        const val STUDY_UNIT_MIN = 30
    }
}

/** Activity by epoch day, and the streak of active days. Days are passed in already, so this is time-zone free. */
object Activity {
    /** Id of the [Collections.ACTIVITY] record of [epochDay]. */
    fun dayId(epochDay: Long) = "day:$epochDay"

    const val WATCHED_TAG = "w:"

    fun epochDayOf(id: String): Long? = id.removePrefix("day:").toLongOrNull()

    /**
     * [doneDays]: the day of each task ticked off; [watched]: epoch day to recordings finished; [studied]: epoch
     * day to minutes.
     */
    fun byDay(
        doneDays: List<Long>,
        watched: Map<Long, Int>,
        studied: Map<Long, Int>,
    ): Map<Long, DayActivity> {
        val days = doneDays.toSet() + watched.keys + studied.keys
        val done = doneDays.groupingBy { it }.eachCount()
        return days.associateWith { DayActivity(done[it] ?: 0, watched[it] ?: 0, studied[it] ?: 0) }
    }

    /** Active days in a row up to [today]; a today without activity yet does not break it. */
    fun streak(
        days: Map<Long, DayActivity>,
        today: Long,
    ): Int {
        var d = if (days[today]?.any == true) today else today - 1
        var n = 0
        while (days[d]?.any == true) {
            n++
            d--
        }
        return n
    }
}
