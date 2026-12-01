package app.tumplanner

import app.tumplanner.ui.components.repeatDays
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class RepeatTest {
    @Test
    fun weeklyUpToAndIncludingTheLastDay() {
        val first = LocalDate(2026, 10, 19)
        assertEquals(
            listOf(LocalDate(2026, 10, 19), LocalDate(2026, 10, 26), LocalDate(2026, 11, 2)),
            repeatDays(first, LocalDate(2026, 11, 2), 1),
        )
        assertEquals(listOf(first, LocalDate(2026, 11, 2)), repeatDays(first, LocalDate(2026, 11, 8), 2))
        assertEquals(60, repeatDays(first, LocalDate(2040, 1, 1), 1).size, "capped")
    }
}
