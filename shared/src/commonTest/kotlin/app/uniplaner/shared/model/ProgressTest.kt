package app.uniplaner.shared.model

import kotlin.test.Test
import kotlin.test.assertEquals

class ProgressTest {
    @Test
    fun ectsAndWeightedAverageCountPassedModulesOnly() {
        val d =
            DegreeProgress.of(
                listOf(
                    GradeView("1", "DS", 8.0, 1.3, null, null),
                    GradeView("2", "ERA", 6.0, 2.0, null, null),
                    GradeView("3", "Failed", 5.0, 5.0, null, null),
                    GradeView("4", "EIDI", 6.0, null, null, null),
                ),
            )
        assertEquals(14.0, d.passedEcts)
        assertEquals(6.0, d.plannedEcts)
        assertEquals(1.6, d.average, "(8 × 1.3 + 6 × 2.0) / 14")
        assertEquals(180.0, d.target)
    }
}
