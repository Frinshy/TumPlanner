package app.uniplaner.shared.model

import kotlin.test.Test
import kotlin.test.assertEquals

class RemindersTest {
    private val h = 3_600_000L
    private val now = 1_000 * h

    private fun task(
        id: String,
        due: Long?,
        done: Boolean = false,
    ) = TaskView(
        id = id,
        title = "Blatt $id",
        due = due,
        courseId = "course:IN0015",
        courseManual = false,
        courseName = "DS 26/27",
        origin = Source.MOODLE,
        url = null,
        submitted = null,
        score = null,
        maxScore = null,
        done = done,
        priority = 0,
        notes = null,
        tags = emptySet(),
    )

    @Test
    fun remindsTwentyFourAndTwoHoursBeforeOpenDeadlines() {
        val r =
            Reminders.deadlines(
                listOf(task("a", now + 30 * h), task("b", now + 5 * h), task("c", now + 30 * h, done = true), task("d", null)),
                { if (it == "course:IN0015") "Diskrete Strukturen" else null },
                now,
            )
        assertEquals(listOf(now + 3 * h, now + 6 * h, now + 28 * h), r.map { it.at }, "b's 24 h reminder is already past")
        assertEquals("Due in 24 h", r[1].title)
        assertEquals("Blatt a · Diskrete Strukturen", r[1].text)
        assertEquals(r.size, r.map { it.key }.toSet().size)
    }

    @Test
    fun farOffDeadlinesWaitForALaterSchedule() {
        assertEquals(emptyList(), Reminders.deadlines(listOf(task("x", now + 20 * 24 * h)), { null }, now))
    }

    @Test
    fun newItemsOnlyAgainstABaseline() {
        assertEquals(emptySet(), Reminders.added(null, setOf("a")), "first sync is the baseline")
        assertEquals(emptySet(), Reminders.added(emptySet(), setOf("a")))
        assertEquals(setOf("c"), Reminders.added(setOf("a", "b"), setOf("a", "c")))
    }
}
