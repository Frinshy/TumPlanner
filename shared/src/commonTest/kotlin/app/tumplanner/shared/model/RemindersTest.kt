package app.tumplanner.shared.model

import kotlin.test.Test
import kotlin.test.assertEquals

class RemindersTest {
    private val h = 3_600_000L
    private val now = 1_000 * h

    private fun task(
        id: String,
        due: Long?,
        done: Boolean = false,
        remind: List<Int>? = null,
    ) = TaskView(
        id = id,
        title = "Blatt $id",
        due = due,
        courseId = "course:IN0015",
        courseManual = false,
        courseName = "DS 26/27",
        origin = Source.MOODLE,
        url = null,
        done = done,
        priority = 0,
        notes = null,
        tags = emptySet(),
        remindMin = remind,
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
        assertEquals("Blatt a", r[1].title)
        assertEquals("Due in 1 day · Diskrete Strukturen", r[1].text)
        assertEquals("a", r[1].taskId)
        assertEquals(r.size, r.map { it.key }.toSet().size)
    }

    @Test
    fun chosenOffsetsReachFurtherAhead() {
        val week = 7 * 24
        val r = Reminders.deadlines(listOf(task("x", now + 20 * 24 * h)), { null }, now, listOf(week * 60, 30))
        assertEquals(listOf(now + 13 * 24 * h, now + 20 * 24 * h - h / 2), r.map { it.at })
        assertEquals("Due in 1 week · DS 26/27", r[0].text)
    }

    @Test
    fun spansReadNaturally() {
        assertEquals(
            listOf("30 min", "1 hour", "2 hours", "1 day", "3 days", "1 week"),
            listOf(30, 60, 120, 1440, 4320, 10080).map(Reminders::span),
        )
        assertEquals("a, b, c and 2 more", Reminders.list(listOf("a", "b", "c", "d", "e")))
        assertEquals("a, b", Reminders.list(listOf("a", "b")))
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

    @Test
    fun aTaskWithItsOwnTimesUsesThemAndAnEmptyListMeansNone() {
        val r =
            Reminders.deadlines(
                listOf(
                    task("own", now + 30 * h, remind = listOf(45)),
                    task("quiet", now + 30 * h, remind = emptyList()),
                    task(
                        "usual",
                        now + 30 * h,
                    ),
                ),
                { null },
                now,
            )
        assertEquals(
            listOf("usual" to now + 6 * h, "usual" to now + 28 * h, "own" to now + 30 * h - 45 * 60_000L),
            r.map {
                it.taskId to
                    it.at
            },
        )
        assertEquals("Due in 45 min · DS 26/27", r[2].text)
    }

    @Test
    fun customTimesReadNaturally() {
        assertEquals("1 h 30 min", Reminders.span(90))
        assertEquals("1 d 6 h", Reminders.span(30 * 60))
        assertEquals("2 weeks", Reminders.span(14 * 24 * 60))
        assertEquals(36 * 60, Reminders.custom(36, 60))
        assertEquals(null, Reminders.custom(0, 60))
        assertEquals(null, Reminders.custom(60, 24 * 60), "more than four weeks")
    }
}
