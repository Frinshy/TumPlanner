package app.tumplanner.shared.model

import kotlin.test.Test
import kotlin.test.assertEquals

class TimeGridTest {
    private fun lay(vararg spans: Pair<Long, Long>) =
        TimeGrid.layout(spans.toList(), { it.first }, { it.second }).associate { it.item to (it.lane to it.lanes) }

    @Test
    fun separateEventsUseFullWidth() {
        assertEquals(mapOf((8L to 10L) to (0 to 1), (10L to 12L) to (0 to 1)), lay(8L to 10L, 10L to 12L))
    }

    @Test
    fun overlapsGoSideBySideAndFreedLanesAreReused() {
        val r = lay(8L to 12L, 9L to 10L, 10L to 11L, 13L to 14L)
        assertEquals(0 to 2, r[8L to 12L])
        assertEquals(1 to 2, r[9L to 10L])
        assertEquals(1 to 2, r[10L to 11L], "lane 1 is free again at 10")
        assertEquals(0 to 1, r[13L to 14L])
    }

    @Test
    fun threeAtOnce() {
        val r = lay(8L to 10L, 8L to 9L, 8L to 11L)
        assertEquals(setOf(0, 1, 2), r.values.map { it.first }.toSet())
        assertEquals(setOf(3), r.values.map { it.second }.toSet())
    }
}
