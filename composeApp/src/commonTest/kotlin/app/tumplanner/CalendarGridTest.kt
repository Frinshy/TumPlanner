package app.tumplanner

import app.tumplanner.shared.model.EventKind
import app.tumplanner.shared.model.EventSource
import app.tumplanner.shared.model.EventView
import app.tumplanner.shared.model.Source
import app.tumplanner.ui.calendar.onTimeGrid
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CalendarGridTest {
    private val hour = 3_600_000L
    private val start = 1_800_000_000_000L

    private fun event(
        hours: Long,
        allDay: Boolean = false,
    ) = EventView("e", EventSource(Source.ARTEMIS, "E", start, start + hours * hour, allDay = allDay, kind = EventKind.EXAM), false)

    @Test
    fun sessionsAndShortNightEventsStayOnTheGrid() {
        assertTrue(event(2).onTimeGrid())
        assertTrue(event(3).onTimeGrid(), "an event across midnight that is only hours long")
        assertTrue(event(23).onTimeGrid())
    }

    @Test
    fun allDayAndMultiDayEventsGoAboveTheGrid() {
        assertFalse(event(24, allDay = true).onTimeGrid())
        assertFalse(event(24).onTimeGrid())
        // A practice exam open from Monday morning to Sunday night: one lane per day column, top to bottom, otherwise.
        assertFalse(event(133).onTimeGrid())
    }
}
