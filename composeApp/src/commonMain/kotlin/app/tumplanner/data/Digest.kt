package app.tumplanner.data

import app.tumplanner.shared.model.CourseView
import app.tumplanner.shared.model.EventKind
import app.tumplanner.shared.model.EventView
import app.tumplanner.shared.model.LectureView
import app.tumplanner.shared.model.Reminder
import app.tumplanner.shared.model.TaskView
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.lectures.clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * The morning summary: one notification at a set time with the day's sessions, what is due, and the catch-up
 * backlog. Planned a few mornings ahead with each day's text written now, so it still comes when the app was not
 * opened for a day or two.
 */
object Digest {
    /** Mornings planned ahead. */
    const val DAYS = 3

    @Suppress("LongParameterList")
    fun reminders(
        now: Long,
        atMinute: Int,
        events: List<EventView>,
        tasks: List<TaskView>,
        lectures: List<LectureView>,
        courses: List<CourseView>,
        zone: TimeZone = TimeZone.currentSystemDefault(),
        parts: Set<DigestPart> = DigestPart.entries.toSet(),
    ): List<Reminder> {
        val today = Instant.fromEpochMilliseconds(now).toLocalDateTime(zone).date
        return (0..DAYS)
            .map { today.plus(it, DateTimeUnit.DAY) }
            .map { d -> d to d.atTime(LocalTime(atMinute / MINUTES, atMinute % MINUTES)).toInstant(zone).toEpochMilliseconds() }
            .filter { (_, at) -> at > now }
            .take(DAYS)
            .mapNotNull { (d, at) ->
                text(d, events, tasks, lectures, courses, zone, parts)?.let { (title, body) ->
                    Reminder("digest:$d", at, title, body, "", Links.CALENDAR)
                }
            }
    }

    /** Title and text for [day]; null when there is nothing at all to say. */
    @Suppress("LongParameterList")
    fun text(
        day: LocalDate,
        events: List<EventView>,
        tasks: List<TaskView>,
        lectures: List<LectureView>,
        courses: List<CourseView>,
        zone: TimeZone = TimeZone.currentSystemDefault(),
        include: Set<DigestPart> = DigestPart.entries.toSet(),
    ): Pair<String, String>? {
        val from = day.atStartOfDayIn(zone).toEpochMilliseconds()
        val until = day.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone).toEpochMilliseconds()
        val shorts = courses.associate { it.id to it.short }
        val sessions =
            events
                .filter { it.visible && !it.source.allDay && it.source.start in from until until }
                .sortedBy { it.source.start }
        val due = tasks.filter { !it.done && it.due.let { d -> d != null && d in from until until } }.sortedBy { it.due }
        val backlog = lectures.filter { !it.watched }
        val parts =
            listOfNotNull(
                sessions
                    .firstOrNull { it.source.kind == EventKind.EXAM }
                    ?.takeIf { DigestPart.EXAMS in include }
                    ?.let { "Exam: ${it.courseId?.let(shorts::get) ?: it.source.title} at ${clock(it.source.start, zone)}" },
                sessions.firstOrNull()?.takeIf { DigestPart.SESSIONS in include }?.let { first ->
                    val name = first.courseId?.let(shorts::get) ?: first.source.title
                    "${count(sessions.size, "session")}, first $name at ${clock(first.source.start, zone)}"
                },
                due.takeIf { it.isNotEmpty() && DigestPart.DUE in include }?.let { d ->
                    "Due: " + d.take(MAX_TASKS).joinToString(", ") { it.title } +
                        if (d.size > MAX_TASKS) " and ${d.size - MAX_TASKS} more" else ""
                },
                backlog.takeIf { it.isNotEmpty() && DigestPart.BACKLOG in include }?.let { b ->
                    val min = b.sumOf { it.remainingMin }
                    "${b.size} to watch" + if (min > 0) " (${duration(min)})" else ""
                },
            )
        if (parts.isEmpty()) return null
        val title = if (sessions.isEmpty() && due.isEmpty()) "A free day" else "Your day"
        return title to parts.joinToString(". ")
    }

    private fun count(
        n: Int,
        what: String,
    ) = if (n == 1) "1 $what" else "$n ${what}s"

    private fun clock(
        ms: Long,
        zone: TimeZone,
    ): String = Instant.fromEpochMilliseconds(ms).toLocalDateTime(zone).let { Fmt.clock(it.hour * MINUTES + it.minute) }

    private fun duration(min: Int): String =
        listOfNotNull((min / MINUTES).takeIf { it > 0 }?.let { "$it h" }, (min % MINUTES).takeIf { it > 0 }?.let { "$it min" })
            .joinToString(" ")

    private const val MINUTES = 60
    private const val MAX_TASKS = 3
}
