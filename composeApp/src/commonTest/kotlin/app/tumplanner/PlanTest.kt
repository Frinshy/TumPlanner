package app.tumplanner

import app.tumplanner.shared.model.CourseView
import app.tumplanner.shared.model.EventKind
import app.tumplanner.shared.model.EventSource
import app.tumplanner.shared.model.EventView
import app.tumplanner.shared.model.LectureSource
import app.tumplanner.shared.model.LectureView
import app.tumplanner.shared.model.PlanPrefs
import app.tumplanner.shared.model.Source
import app.tumplanner.shared.model.StudyPlanner
import app.tumplanner.shared.model.TaskView
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.backlogByCourse
import app.tumplanner.ui.backlogText
import app.tumplanner.ui.today.revisionWeeks
import app.tumplanner.ui.today.watchMinutes
import app.tumplanner.ui.today.weekPlanInput
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlanTest {
    private val h = 3_600_000L

    private fun rec(
        id: String,
        course: String,
        min: Int?,
        progress: Double = 0.0,
        watched: Boolean = false,
    ) = LectureView(
        id,
        LectureSource(Source.TUMLIVE, "L $id", durationSec = min?.times(60), courseId = course, url = "https://live.rbg.tum.de/w/x/1"),
        watched,
        course,
        progress,
    )

    @Test
    fun backlogTextAddsTheTimeAtTheUsersSpeed() {
        val backlog = listOf(rec("1", "c", 90), rec("2", "c", 90))
        assertEquals("2 to watch, about 3 h", backlog.backlogText())
        assertEquals("2 to watch, about 3 h (2 h at 1.5×)", backlog.backlogText(1.5f))
    }

    @Test
    fun backlogByCourseSortsByTimeLeftAndMeasuresWatchedShare() {
        val lectures =
            listOf(
                rec("a1", "a", 60, watched = true),
                rec("a2", "a", 60, progress = 0.5),
                rec("b1", "b", 90),
                rec("b2", "b", 90),
                rec("c1", "c", 60, watched = true),
            )
        val r = lectures.backlogByCourse(mapOf("a" to "Algo", "b" to "Betriebssysteme"))
        assertEquals(listOf("b", "a"), r.map { it.courseId }, "c is all watched")
        assertEquals(180, r[0].minutesLeft)
        assertEquals(0.75f, r[1].watchedShare)
        assertEquals("Algo", r[1].name)
    }

    @Test
    fun watchMinutesCountsAtTheSpeedAndRoundsUp() {
        assertEquals(60, watchMinutes(rec("1", "c", 90), 1.5f))
        assertEquals(65, watchMinutes(rec("1", "c", 91), 1.4f))
        assertEquals(90, watchMinutes(rec("1", "c", null), 1f), "unknown length")
    }

    @Test
    fun weekInputSkipsDoneAndFarTasksAndReplacesFuturePlannedBlocks() {
        val today = Fmt.today()
        val monday = today.minus(today.dayOfWeek.ordinal, DateTimeUnit.DAY)
        val days = (0 until 7).map { monday.plus(it, DateTimeUnit.DAY) }
        val now = Fmt.at(today, 8 * 60)
        val weekEnd = Fmt.startOf(monday.plus(7, DateTimeUnit.DAY))

        fun task(
            id: String,
            due: Long?,
            done: Boolean = false,
            priority: Int = 0,
        ) = TaskView(id, id, due, "c", false, null, Source.MOODLE, null, done, priority, null, emptySet(), estimateMin = 45)
        val tasks =
            listOf(
                task("soon", now + 2 * h),
                task("overdue", now - 2 * h),
                task("done", now + 2 * h, done = true),
                task("far", weekEnd + 30 * 24 * h),
                task("undated", null),
                task("important", null, priority = 1),
            )
        val session = EventView("s", EventSource(Source.TUMONLINE, "DS", now + h, now + 3 * h), hidden = false)
        val planned =
            EventView("p", EventSource(Source.USER, "Old plan", now + 4 * h, now + 5 * h), hidden = false, planFor = "soon")
        val input =
            weekPlanInput(days, now, listOf(session, planned), tasks, listOf(rec("r", "c", 60)), emptyList(), 1f, true, true, false)
        assertEquals(setOf("soon", "overdue", "important", "r"), input.work.map { it.id }.toSet())
        assertEquals(weekEnd, input.work.first { it.id == "overdue" }.due, "overdue aims for the week's end")
        assertEquals(listOf(planned), input.replace)
        assertEquals(listOf(session.source.start to session.source.end), input.busy, "the old plan is not busy time")
        assertTrue(input.windows.all { it.second > now })
        assertTrue(input.windows.size <= 5, "no weekend")
        assertTrue(input.work.first { it.kind == StudyPlanner.Kind.TASK }.minutes == 45)
    }

    @Test
    fun weekPlanFollowsTheUsersHoursDaysAndDefaultEstimate() {
        // A week well ahead, so no window is cut off by now.
        val monday = Fmt.today().let { it.minus(it.dayOfWeek.ordinal, DateTimeUnit.DAY) }.plus(14, DateTimeUnit.DAY)
        val days = (0 until 7).map { monday.plus(it, DateTimeUnit.DAY) }
        val now = Fmt.now()
        val task = TaskView("t", "t", null, "c", false, null, Source.USER, null, false, 1, null, emptySet())
        val prefs = PlanPrefs(fromMin = 7 * 60 + 30, untilMin = 12 * 60, days = setOf(2, 4, 6), defaultTaskMin = 40)
        val input = weekPlanInput(days, now, emptyList(), listOf(task), emptyList(), emptyList(), 1f, true, false, false, prefs)
        assertEquals(
            listOf(1, 3, 5).map { d -> Fmt.at(days[d], 7 * 60 + 30) to Fmt.at(days[d], 12 * 60) },
            input.windows,
            "Tuesday, Thursday and Saturday from 7:30 to 12:00",
        )
        assertEquals(40, input.work.single().minutes)
        val withWeekend = weekPlanInput(days, now, emptyList(), listOf(task), emptyList(), emptyList(), 1f, true, false, true, prefs)
        assertEquals(4, withWeekend.windows.size, "the weekend chip adds Sunday")
    }

    @Test
    fun revisionWeeksGroupLecturesBeforeTheExamByWeek() {
        val monday = Fmt.today().let { it.minus(it.dayOfWeek.ordinal, DateTimeUnit.DAY) }.minus(21, DateTimeUnit.DAY)

        fun at(
            day: Int,
            hour: Int = 10,
        ) = Fmt.at(monday.plus(day, DateTimeUnit.DAY), hour * 60)

        fun lecture(
            id: String,
            start: Long,
        ) = EventView(id, EventSource(Source.TUMONLINE, "DS", start, start + 2 * h, kind = EventKind.LECTURE), false, courseId = "c")

        fun recording(
            id: String,
            start: Long,
            watched: Boolean,
        ) = LectureView(id, LectureSource(Source.TUMLIVE, id, start = start, durationSec = 5400, courseId = "c"), watched, "c")
        val course = CourseView("c", "DS", null, null, false, revised = setOf(monday.toEpochDays()))
        val exam = at(14)
        val events = listOf(lecture("a", at(0)), lecture("b", at(2)), lecture("c", at(7)), lecture("after", at(15)))
        val recs = listOf(recording("ra", at(0), true), recording("rc", at(7), false))
        val weeks = revisionWeeks(course, exam, events, recs)
        assertEquals(listOf(monday, monday.plus(7, DateTimeUnit.DAY)), weeks.map { it.monday })
        assertEquals(listOf(2, 1), weeks.map { it.sessions })
        assertEquals(listOf(0, 1), weeks.map { it.toWatch })
        assertEquals(listOf(true, false), weeks.map { it.revised })
        assertEquals(90, weeks[1].minutesLeft)
    }
}
