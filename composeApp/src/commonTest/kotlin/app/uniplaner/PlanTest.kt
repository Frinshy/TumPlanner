package app.uniplaner

import app.uniplaner.shared.model.EventSource
import app.uniplaner.shared.model.EventView
import app.uniplaner.shared.model.LectureSource
import app.uniplaner.shared.model.LectureView
import app.uniplaner.shared.model.Source
import app.uniplaner.shared.model.StudyPlanner
import app.uniplaner.shared.model.TaskView
import app.uniplaner.ui.Fmt
import app.uniplaner.ui.backlogByCourse
import app.uniplaner.ui.backlogText
import app.uniplaner.ui.watchMinutes
import app.uniplaner.ui.weekPlanInput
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
}
