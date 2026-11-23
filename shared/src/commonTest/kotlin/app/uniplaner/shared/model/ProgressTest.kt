package app.uniplaner.shared.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProgressTest {
    private val now = 1_000_000L

    private fun ex(
        points: Double?,
        score: Double? = null,
        due: Long? = null,
        scoring: Scoring? = Scoring.GRADED,
        origin: Source = Source.ARTEMIS,
    ) = TaskView(
        id = "t",
        title = "t",
        due = due,
        courseId = null,
        courseManual = false,
        courseName = null,
        origin = origin,
        url = null,
        submitted = null,
        score = score,
        maxScore = null,
        done = false,
        priority = 0,
        notes = null,
        tags = emptySet(),
        points = points,
        scoring = scoring,
    )

    @Test
    fun artemisPointsSoFarOpenAndBonus() {
        val p =
            ArtemisProgress.of(
                listOf(
                    ex(10.0, score = 8.0),
                    ex(10.0, due = now - 1),
                    ex(20.0, due = now + 1),
                    ex(5.0),
                    ex(4.0, score = 3.0, scoring = Scoring.BONUS),
                    ex(4.0, score = 4.0, scoring = Scoring.UNGRADED),
                    ex(7.0, origin = Source.MOODLE),
                ),
                now,
            )!!
        assertEquals(8.0, p.earned)
        assertEquals(20.0, p.reachable, "the scored one plus the missed one")
        assertEquals(25.0, p.open, "not due yet, or without a due date")
        assertEquals(3.0, p.bonus)
        assertEquals(40.0, p.percent)
        assertEquals(1, p.graded)
        assertEquals(5, p.exercises)
    }

    @Test
    fun noArtemisNoProgress() {
        assertNull(ArtemisProgress.of(listOf(ex(5.0, origin = Source.MOODLE)), now))
        assertNull(ArtemisProgress.of(listOf(ex(10.0, due = now + 1)), now)!!.percent)
    }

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
