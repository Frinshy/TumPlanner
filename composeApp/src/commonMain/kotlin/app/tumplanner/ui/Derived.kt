package app.tumplanner.ui

import app.tumplanner.data.Connection
import app.tumplanner.data.SyncStatus
import app.tumplanner.shared.model.ConnectorState
import app.tumplanner.shared.model.CourseView
import app.tumplanner.shared.model.EventKind
import app.tumplanner.shared.model.EventView
import app.tumplanner.shared.model.LectureView
import app.tumplanner.shared.model.TaskView
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

// Plain derivations the screens share: sorting, grouping and the short texts built from the model.

/** Open first by due date (undated last); important ones float to the top. */
fun List<TaskView>.sortedForWork(): List<TaskView> =
    sortedWith(compareByDescending<TaskView> { it.priority > 0 }.thenBy { it.due ?: Long.MAX_VALUE }.thenBy { it.title })

/** The task's course is marked as having mandatory tasks. */
fun TaskView.isMandatory(courses: List<CourseView>): Boolean =
    courseId != null && courses.firstOrNull { it.id == courseId }?.tasksMandatory == true

/** Unwatched recordings, oldest first: the catch-up backlog. */
fun List<LectureView>.backlog(): List<LectureView> = filter { !it.watched }

/** "5 to watch, about 6 h 30 min", plus "(4 h 20 min at 1.5×)" when the player runs at another [rate]. */
fun List<LectureView>.backlogText(rate: Float = 1f): String {
    val min = sumOf { it.remainingMin }
    val atRate = atRate(min, rate)?.let { " (${Fmt.duration(it)} at ${rate.toDouble().fmt()}×)" }.orEmpty()
    return "$size to watch" + if (min > 0) ", about ${Fmt.duration(min)}$atRate" else ""
}

/** [minutes] of video at [rate], or null when that is the same as [minutes]. */
fun atRate(
    minutes: Int,
    rate: Float,
): Int? = if (minutes <= 0 || rate == 1f || rate <= 0f) null else (minutes / rate).toInt()

/** One course's part of the backlog: what is left and how much of the course is watched. */
data class CourseBacklog(
    val courseId: String?,
    val name: String,
    val toWatch: Int,
    val minutesLeft: Int,
    /** Share of the course's recordings watched, by length where known, 0 to 1. */
    val watchedShare: Float,
)

/** The backlog per course, the most time left first; courses with nothing left are left out. */
fun List<LectureView>.backlogByCourse(names: Map<String, String>): List<CourseBacklog> =
    groupBy { it.courseId ?: it.source.courseName }
        .mapNotNull { (key, list) ->
            val open = list.filter { !it.watched }
            if (open.isEmpty()) return@mapNotNull null
            val total = list.sumOf { it.source.durationSec ?: 0 }.toDouble()
            val left = list.sumOf { it.remainingMin * SECONDS_PER_MIN }.toDouble()
            val share = if (total > 0) 1 - left / total else list.count { it.watched }.toDouble() / list.size
            val id = list.first().courseId
            CourseBacklog(
                id,
                id?.let(names::get) ?: list.first().source.courseName ?: key ?: "Other",
                open.size,
                open.sumOf { it.remainingMin },
                share.toFloat().coerceIn(0f, 1f),
            )
        }.sortedByDescending { it.minutesLeft }

/**
 * A pace that clears the backlog within a week, counted from [today]: "2 a day: caught up by Fri 5.12.".
 * Null when there is nothing to watch.
 */
fun List<LectureView>.catchUpPace(today: LocalDate): String? {
    if (isEmpty()) return null
    val perDay = (size + PACE_DAYS - 1) / PACE_DAYS
    val days = (size + perDay - 1) / perDay
    val finish = today.plus(days - 1, DateTimeUnit.DAY)
    val by =
        when (days) {
            1 -> "today"
            2 -> "by tomorrow"
            else -> "by ${Fmt.day(finish)}"
        }
    return "$perDay a day: caught up $by"
}

/** Started and not finished, the most recently held first: what to pick up again. */
fun List<LectureView>.continueWatching(): List<LectureView> =
    filter { !it.watched && it.progress > 0 && it.stream != null }.sortedByDescending { it.source.start ?: 0 }

/** The recording of the session [e]: same course, started between shortly before [e] and its end. */
fun List<LectureView>.recordingOf(e: EventView): LectureView? {
    val course = e.courseId ?: return null
    return firstOrNull { l ->
        l.courseId == course && l.source.start.let { it != null && it in (e.source.start - MATCH_EARLY_MS)..e.source.end }
    }
}

/**
 * Each of [events] that has a playable recording, by event id, matched as [recordingOf] does. Lookups for whole
 * lists (agenda, week grid) without scanning every recording per session.
 */
fun List<LectureView>.recordingsFor(events: List<EventView>): Map<String, LectureView> {
    val byCourse = filter { it.stream != null }.groupBy { it.courseId }
    if (byCourse.isEmpty()) return emptyMap()
    return buildMap {
        for (e in events) {
            val course = e.courseId ?: continue
            byCourse[course]?.recordingOf(e)?.let { put(e.id, it) }
        }
    }
}

/** What a play control says about [l]: "Watch recording", "Resume · 23 min left", "Watch again". */
fun watchLabel(l: LectureView): String =
    when {
        l.watched -> "Watch again"
        l.progress > 0 && l.remainingMin > 0 -> "Resume · ${Fmt.duration(l.remainingMin)} left"
        else -> "Watch recording"
    }

/** Number of each recording within its course, counted from the first: "lecture 7". */
fun List<LectureView>.numbers(): Map<String, Int> =
    groupBy { it.courseId ?: it.source.courseName }
        .values
        .flatMap { list -> list.sortedBy { it.source.start ?: Long.MAX_VALUE }.mapIndexed { i, l -> l.id to i + 1 } }
        .toMap()

/** Errors and unsynced changes for a page subtitle; null when all is well. */
fun syncLine(s: SyncStatus): String? {
    // Short: it shares one line with the page's own subtitle. The full text is on the sync button and in Settings.
    val state =
        when (s.connection) {
            Connection.OK -> null
            Connection.NO_INTERNET -> "No internet"
            Connection.UNREACHABLE -> "Server unreachable"
            Connection.SERVER_ERROR -> "Server error"
        }
    val pending = if (s.pending > 0) "${s.pending} change(s) not synced yet" else null
    // Edits waiting while online are on their way within a second; only call them out when they are stuck.
    return listOfNotNull(state, pending.takeIf { state != null }).joinToString(" · ").ifEmpty { null }
}

fun ConnectorState.needsAttention() =
    this == ConnectorState.DEGRADED || this == ConnectorState.NEEDS_REAUTH || this == ConnectorState.PENDING

val EventKind.label: String?
    get() =
        when (this) {
            EventKind.LECTURE -> "Lecture"
            EventKind.TUTORIAL -> "Tutorial"
            EventKind.EXAM -> "Exam"
            EventKind.DEADLINE -> "Deadline"
            EventKind.OTHER -> null
        }

/** Up to [decimals] decimals, without trailing zeros unless [decimals] are asked for in full (grades: "1.0"). */
internal fun Double.fmt(decimals: Int = -1): String {
    if (decimals >= 0) {
        var f = 1.0
        repeat(decimals) { f *= TEN }
        val r = kotlin.math.round(this * f).toLong()
        if (decimals == 0) return r.toString()
        val whole = r / f.toLong()
        val frac = (kotlin.math.abs(r) % f.toLong()).toString().padStart(decimals, '0')
        return "$whole.$frac"
    }
    val r = kotlin.math.round(this * TEN) / TEN
    return if (r == kotlin.math.floor(r)) r.toLong().toString() else r.toString()
}

private const val TEN = 10.0
private const val SECONDS_PER_MIN = 60
private const val PACE_DAYS = 7
private const val MATCH_EARLY_MS = 30 * 60_000L
