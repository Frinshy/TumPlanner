package app.tumplanner

import app.tumplanner.ui.Fmt
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class FmtTest {
    @AfterTest
    fun restore() {
        Fmt.hour12 = false
        Fmt.weekStart = DayOfWeek.MONDAY
    }

    @Test
    fun clockIn24And12Hours() {
        assertEquals(listOf("00:05", "09:30", "12:00", "23:59"), listOf(5, 570, 720, 1439).map(Fmt::clock))
        Fmt.hour12 = true
        assertEquals(listOf("12:05 AM", "9:30 AM", "12:00 PM", "11:59 PM"), listOf(5, 570, 720, 1439).map(Fmt::clock))
        assertEquals(listOf("12 AM", "9 AM", "12 PM", "1 PM"), listOf(0, 9, 12, 13).map(Fmt::hour))
    }

    @Test
    fun weeksStartOnTheUsersDay() {
        val wed = LocalDate(2026, 11, 25)
        assertEquals(LocalDate(2026, 11, 23), Fmt.weekStartOf(wed))
        Fmt.weekStart = DayOfWeek.SUNDAY
        assertEquals(LocalDate(2026, 11, 22), Fmt.weekStartOf(wed))
        assertEquals(LocalDate(2026, 11, 22), Fmt.weekStartOf(LocalDate(2026, 11, 22)), "a Sunday starts its own week")
        Fmt.weekStart = DayOfWeek.SATURDAY
        assertEquals(LocalDate(2026, 11, 21), Fmt.weekStartOf(wed))
    }
}
