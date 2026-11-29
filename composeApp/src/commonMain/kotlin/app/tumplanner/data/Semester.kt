package app.tumplanner.data

import app.tumplanner.shared.model.CourseView
import app.tumplanner.shared.model.EventView
import app.tumplanner.shared.model.LectureView
import app.tumplanner.shared.model.TaskView
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * A TUM semester: winter from 1 October to 31 March, summer from 1 April to 30 September. [name] like
 * "WiSe 26/27" or "SoSe 27".
 */
data class Semester(
    val name: String,
    val start: LocalDate,
) {
    /** What belongs to this semester, for "only this semester". */
    data class Shown(
        val courses: List<CourseView>,
        val tasks: List<TaskView>,
        val lectures: List<LectureView>,
    )

    /**
     * Keeps tasks due from [start] on (undated open ones too), recordings from [start] on, and courses with
     * anything in this semester: a session, a recording or a task. Events are not filtered; the calendar keeps
     * its history.
     */
    fun only(
        courses: List<CourseView>,
        tasks: List<TaskView>,
        lectures: List<LectureView>,
        events: List<EventView>,
        zone: TimeZone = TimeZone.currentSystemDefault(),
    ): Shown {
        val since = start.atStartOfDayIn(zone).toEpochMilliseconds()
        val keptTasks = tasks.filter { t -> t.due?.let { it >= since } ?: !t.done }
        val keptLectures = lectures.filter { l -> (l.source.start ?: since) >= since }
        val active =
            buildSet {
                events.filter { it.source.end >= since }.forEach { e -> e.courseId?.let(::add) }
                keptLectures.forEach { l -> l.courseId?.let(::add) }
                keptTasks.forEach { t -> t.courseId?.let(::add) }
            }
        return Shown(courses.filter { it.id in active }, keptTasks, keptLectures)
    }

    companion object {
        private const val SUMMER_FROM = 4
        private const val WINTER_FROM = 10
        private const val CENTURY = 100

        fun of(date: LocalDate): Semester {
            val m = date.month.ordinal + 1
            return when {
                m >= WINTER_FROM -> winter(date.year)
                m >= SUMMER_FROM -> Semester("SoSe ${yy(date.year)}", LocalDate(date.year, SUMMER_FROM, 1))
                else -> winter(date.year - 1)
            }
        }

        fun current(
            now: Long,
            zone: TimeZone = TimeZone.currentSystemDefault(),
        ): Semester = of(Instant.fromEpochMilliseconds(now).toLocalDateTime(zone).date)

        private fun winter(year: Int) = Semester("WiSe ${yy(year)}/${yy(year + 1)}", LocalDate(year, WINTER_FROM, 1))

        private fun yy(year: Int) = (year % CENTURY).toString().padStart(2, '0')
    }
}
