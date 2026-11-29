package app.tumplanner.shared.model

import kotlin.test.Test
import kotlin.test.assertEquals

class RoomsTest {
    private fun ev(
        location: String?,
        codes: List<String> = emptyList(),
    ) = EventSource(Source.TUMONLINE, "x", 0, 1, location = location, roomCodes = codes)

    @Test
    fun tumOnlineLocations() {
        // Real strings from the spike calendar.
        assertEquals(
            listOf("MW 0001, Hörsaal" to "5510.EG.001", "101, Hörsaal 1, \"Interims I\"" to "5620.01.101"),
            ev("MW 0001, Hörsaal (5510.EG.001) · 101, Hörsaal 1, \"Interims I\" (5620.01.101)").rooms(),
        )
        assertEquals(
            listOf("Audimax im Galileo nur Mo-Di 7-19 Uhr" to "8120.01.101"),
            ev("Audimax im Galileo nur Mo-Di 7-19 Uhr (8120.01.101)").rooms(),
        )
    }

    @Test
    fun withoutCodeInText() {
        assertEquals(listOf("Online" to null), ev("Online").rooms())
        assertEquals(listOf("Hörsaal" to "5602.EG.001"), ev("Hörsaal", listOf("5602.EG.001")).rooms())
        assertEquals(listOf("5602.EG.001" to "5602.EG.001"), ev(null, listOf("5602.EG.001")).rooms())
    }

    @Test
    fun navigaTumLink() = assertEquals("https://nav.tum.de/room/5602.EG.001", navigaTumUrl("5602.EG.001"))
}
