package app.tumplanner.shared.model

import app.tumplanner.shared.model.StudyPlanner.Kind
import app.tumplanner.shared.model.StudyPlanner.Settings
import app.tumplanner.shared.model.StudyPlanner.Work
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StudyPlannerTest {
    private val h = 60 * StudyPlanner.MINUTE
    private val day = 24 * h

    /** Day [d] at [hour] o'clock (UTC, the planner does not care). */
    private fun at(
        d: Int,
        hour: Double,
    ) = d * day + (hour * h).toLong()

    private fun week(days: Int = 7) = (0 until days).map { at(it, 9.0) to at(it, 20.0) }

    private fun task(
        id: String,
        min: Int,
        due: Long? = null,
        priority: Int = 0,
    ) = Work(id, id, min, Kind.TASK, due, priority)

    @Test
    fun fillsTheFirstFreeTimeAndKeepsABreakAroundSessions() {
        val busy = listOf(at(0, 9.0) to at(0, 11.0))
        val p = StudyPlanner.plan(listOf(task("a", 60)), busy, Settings(week()), now = 0)
        val b = p.blocks.single()
        assertEquals(at(0, 11.25), b.start, "15 min after the session")
        assertEquals(at(0, 12.25), b.end)
    }

    @Test
    fun deadlinesGoFirstAndBlocksEndBeforeThem() {
        val later = task("later", 60, due = at(5, 12.0))
        val soon = task("soon", 60, due = at(0, 10.5))
        val p = StudyPlanner.plan(listOf(later, soon), emptyList(), Settings(week()), now = 0)
        assertEquals(listOf("soon", "later"), p.blocks.map { it.work.id })
        assertTrue(p.blocks.all { it.end <= (it.work.due ?: Long.MAX_VALUE) })
    }

    @Test
    fun aTaskThatCannotFinishBeforeItsDeadlineIsReported() {
        val p = StudyPlanner.plan(listOf(task("x", 120, due = at(0, 10.0))), emptyList(), Settings(week()), now = 0)
        assertTrue(p.blocks.all { it.end <= at(0, 10.0) })
        assertEquals(60, p.unplanned.single().second, "an hour fits before 10, an hour is left")
    }

    @Test
    fun longWorkSplitsAndRespectsTheDailyLimit() {
        val p = StudyPlanner.plan(listOf(task("big", 300)), emptyList(), Settings(week(), dailyCapMin = 180), now = 0)
        assertEquals(300, p.blocks.sumOf { it.minutes })
        assertTrue(p.blocks.all { it.minutes <= 90 })
        val perDay = p.blocks.groupBy { it.start / day }.mapValues { (_, bs) -> bs.sumOf { it.minutes } }
        assertTrue(perDay.values.all { it <= 180 }, "$perDay")
        assertEquals(p.blocks.size, p.blocks.last().parts)
        assertEquals((1..p.blocks.size).toList(), p.blocks.map { it.part })
    }

    @Test
    fun noStubShorterThanTheMinimum() {
        // 100 min with 90 min blocks would leave 10 min; the planner splits 75 + 25 instead.
        val p = StudyPlanner.plan(listOf(task("t", 100)), emptyList(), Settings(week()), now = 0)
        assertEquals(listOf(75, 25), p.blocks.map { it.minutes })
    }

    @Test
    fun startsAfterNowRoundedToFiveMinutes() {
        val now = at(0, 13.0) + 7 * StudyPlanner.MINUTE
        val p = StudyPlanner.plan(listOf(task("t", 30)), emptyList(), Settings(week()), now)
        assertEquals(at(0, 13.0) + 10 * StudyPlanner.MINUTE, p.blocks.single().start)
    }

    @Test
    fun blocksDoNotOverlapEachOtherOrSessions() {
        val busy = listOf(at(0, 10.0) to at(0, 12.0), at(1, 14.0) to at(1, 16.0))
        val work = (1..12).map { task("t$it", 50 + it * 5) }
        val p = StudyPlanner.plan(work, busy, Settings(week()), now = 0)
        val spans = (p.blocks.map { it.start to it.end } + busy).sortedBy { it.first }
        spans.zipWithNext().forEach { (a, b) -> assertTrue(a.second <= b.first, "$a overlaps $b") }
        p.blocks.forEach { b -> assertTrue(week().any { (f, u) -> b.start >= f && b.end <= u }) }
    }

    @Test
    fun freeSubtractsBusyTimes() {
        assertEquals(listOf(0L to 2L, 5L to 10L), StudyPlanner.free(0, 10, listOf(2L to 4L, 3L to 5L)))
        assertEquals(emptyList(), StudyPlanner.free(0, 10, listOf(-1L to 11L)))
    }
}
