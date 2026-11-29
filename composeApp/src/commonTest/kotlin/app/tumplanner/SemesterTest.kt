package app.tumplanner

import app.tumplanner.data.Semester
import app.tumplanner.shared.model.CourseView
import app.tumplanner.shared.model.EventSource
import app.tumplanner.shared.model.EventView
import app.tumplanner.shared.model.LectureSource
import app.tumplanner.shared.model.LectureView
import app.tumplanner.shared.model.Source
import app.tumplanner.shared.model.TaskView
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.Test
import kotlin.test.assertEquals

class SemesterTest {
    @Test
    fun tumSemesters() {
        assertEquals(Semester("WiSe 26/27", LocalDate(2026, 10, 1)), Semester.of(LocalDate(2026, 11, 27)))
        assertEquals(Semester("WiSe 26/27", LocalDate(2026, 10, 1)), Semester.of(LocalDate(2027, 3, 31)))
        assertEquals(Semester("SoSe 27", LocalDate(2027, 4, 1)), Semester.of(LocalDate(2027, 4, 1)))
        assertEquals("WiSe 99/00", Semester.of(LocalDate(2099, 12, 1)).name)
    }

    @Test
    fun onlyThisSemesterKeepsWhatIsNewOrStillOpen() {
        val zone = TimeZone.UTC
        val s = Semester.of(LocalDate(2026, 11, 1))
        val since = s.start.atStartOfDayIn(zone).toEpochMilliseconds()
        val day = 86_400_000L

        fun course(id: String) = CourseView(id, id, null, null, false)

        fun task(
            id: String,
            due: Long?,
            done: Boolean = false,
            course: String? = null,
        ) = TaskView(id, id, due, course, false, null, Source.USER, null, done, 0, null, emptySet())

        fun lecture(
            id: String,
            start: Long,
            course: String,
        ) = LectureView(id, LectureSource(Source.TUMLIVE, id, start = start, courseId = course), false, course)
        val shown =
            s.only(
                courses = listOf(course("old"), course("new"), course("event"), course("task")),
                tasks =
                    listOf(
                        task("oldTask", since - day, course = "old"),
                        task("newTask", since + day),
                        task("undatedOpen", null, course = "task"),
                        task("undatedDone", null, done = true),
                    ),
                lectures = listOf(lecture("l1", since - day, "old"), lecture("l2", since + day, "new")),
                events =
                    listOf(
                        EventView("e", EventSource(Source.TUMONLINE, "E", since + day, since + day + 1), false, courseId = "event"),
                    ),
                zone = zone,
            )
        assertEquals(listOf("newTask", "undatedOpen"), shown.tasks.map { it.id })
        assertEquals(listOf("l2"), shown.lectures.map { it.id })
        assertEquals(listOf("new", "event", "task"), shown.courses.map { it.id })
    }
}
