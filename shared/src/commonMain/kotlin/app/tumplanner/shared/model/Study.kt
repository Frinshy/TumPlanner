package app.tumplanner.shared.model

import app.tumplanner.shared.sync.SyncRecord

/** A stretch of study time from the timer: user-only records in [Collections.STUDY]. */
data class StudyView(
    val id: String,
    val courseId: String?,
    val start: Long,
    val end: Long,
) {
    val minutes: Int get() = ((end - start) / MINUTE_MS).toInt()
}

fun SyncRecord.toStudyView(): StudyView? {
    if (user.deleted) return null
    val start = userLong(UserFields.START) ?: return null
    val end = userLong(UserFields.END)?.takeIf { it > start } ?: return null
    return StudyView(id, userString(UserFields.COURSE_ID)?.takeIf { it.isNotEmpty() }, start, end)
}

/** Time studied per course in one stretch of days, against the workload its ECTS stand for. */
data class StudyWeek(
    /** Course id (null: no course) to minutes. */
    val minutes: Map<String?, Int>,
    /** Course id to the minutes a week its ECTS call for, for courses with known ECTS. */
    val targets: Map<String, Int>,
) {
    val total: Int get() = minutes.values.sum()

    companion object {
        /** 1 ECTS is about 30 h of work; a TUM semester has about 15 weeks of lectures and study. */
        const val HOURS_PER_ECTS = 30
        const val SEMESTER_WEEKS = 15

        /**
         * Sessions that end in [from, until), grouped by course; targets from [ects] (course id to credits) at
         * [hoursPerEcts] spread over [weeks], where [own] (course id to minutes a week) does not set one.
         */
        @Suppress("LongParameterList")
        fun of(
            sessions: List<StudyView>,
            from: Long,
            until: Long,
            ects: Map<String, Double>,
            hoursPerEcts: Int = HOURS_PER_ECTS,
            weeks: Int = SEMESTER_WEEKS,
            own: Map<String, Int> = emptyMap(),
        ): StudyWeek =
            StudyWeek(
                sessions
                    .filter { it.end in from until until }
                    .groupBy { it.courseId }
                    .mapValues { (_, s) -> s.sumOf { it.minutes } },
                ects
                    .filterValues { it > 0 }
                    .mapValues { (_, e) -> (e * hoursPerEcts * MINUTES_PER_HOUR / weeks.coerceAtLeast(1)).toInt() } +
                    own.filterValues { it > 0 },
            )
    }
}

private const val MINUTE_MS = 60_000L
private const val MINUTES_PER_HOUR = 60
