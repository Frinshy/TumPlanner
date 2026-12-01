package app.tumplanner

import app.tumplanner.shared.model.CourseView
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.tasks.parseQuickTask
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QuickAddTest {
    private val courses = listOf(CourseView("c1", "Diskrete Strukturen", "IN0015", null, false, short = "DS"))

    /** Wednesday 26.11.2026, 10:00. */
    private val wed = LocalDate(2026, 11, 25)
    private val now = Fmt.at(wed, 10 * 60)

    @Test
    fun courseDayTimeAndImportance() {
        val q = parseQuickTask("+ DS sheet 4 fri 14 !", courses, now)!!
        assertEquals("sheet 4", q.title)
        assertEquals("c1", q.courseId)
        assertEquals(Fmt.at(wed.plus(2, DateTimeUnit.DAY), 14 * 60), q.due)
        assertEquals(true, q.important)
    }

    @Test
    fun aDayWithoutATimeIsDueAtTheUsersTime() {
        assertEquals(Fmt.at(wed.plus(2, DateTimeUnit.DAY), 23 * 60 + 59), parseQuickTask("sheet fri", courses, now)!!.due)
        assertEquals(Fmt.at(wed.plus(2, DateTimeUnit.DAY), 12 * 60), parseQuickTask("sheet fri", courses, now, 12 * 60)!!.due)
    }

    @Test
    fun numbersStayInTheTitleWithoutADay() {
        val q = parseQuickTask("read chapter 4", courses, now)!!
        assertEquals("read chapter 4", q.title)
        assertNull(q.due)
    }

    @Test
    fun datesAndGermanWords() {
        assertEquals(Fmt.at(LocalDate(2026, 12, 18), 23 * 60 + 59), parseQuickTask("Abgabe 18.12.", courses, now)!!.due)
        assertEquals(Fmt.at(LocalDate(2027, 1, 3), 23 * 60 + 59), parseQuickTask("plan 3.1.", courses, now)!!.due, "next year")
        assertEquals(Fmt.at(wed.plus(1, DateTimeUnit.DAY), 9 * 60), parseQuickTask("lernen morgen 9", courses, now)!!.due)
        assertEquals("in0015 code", parseQuickTask("IN0015 in0015 code", courses, now)!!.title, "only the first picks the course")
    }

    @Test
    fun aTimeAloneIsTodayOrTomorrow() {
        assertEquals(Fmt.at(wed, 14 * 60), parseQuickTask("call 14:00", courses, now)!!.due)
        assertEquals(Fmt.at(wed.plus(1, DateTimeUnit.DAY), 8 * 60), parseQuickTask("gym 8h", courses, now)!!.due)
    }

    @Test
    fun nothingLeftIsNoTask() {
        assertNull(parseQuickTask("+ DS fri", courses, now))
        assertNull(parseQuickTask("+", courses, now))
    }
}
