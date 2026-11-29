package app.tumplanner.shared.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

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

    @Test
    fun bonusImprovesAPassedExamByOneStep() {
        assertEquals(1.7, Grades.withBonus(2.0))
        assertEquals(3.7, Grades.withBonus(4.0))
        assertEquals(1.0, Grades.withBonus(1.0))
        assertEquals(1.3, Grades.withBonus(1.5), "between steps: the next better step")
        assertEquals(4.3, Grades.withBonus(4.3), "a failed exam stays failed")
        val g = GradeView("1", "GBS", 6.0, 4.3, null, null, bonus = true)
        assertEquals(4.3, g.counted)
        assertTrue(!g.passed)
        assertTrue(GradeView("2", "ERA", 6.0, 4.0, null, null, bonus = true).let { it.passed && it.counted == 3.7 })
    }

    @Test
    fun officialAverageDropsTheSecondDecimal() {
        assertEquals(1.8, Grades.official(1.86))
        assertEquals(2.0, Grades.official(2.0))
        assertEquals(
            1.6,
            DegreeProgress
                .of(
                    listOf(GradeView("1", "DS", 8.0, 1.3, null, null), GradeView("2", "ERA", 6.0, 2.0, null, null)),
                ).officialAverage,
        )
    }

    @Test
    fun neededAverageForTheRemainingEcts() {
        // 90 ECTS at 2.0; 90 left. Official 1.9 or better: overall below 2.0, so the rest below 2.0 too.
        val d = DegreeProgress.of(listOf(GradeView("1", "Half", 90.0, 2.0, null, null)))
        assertEquals(2.0, d.neededAverage(1.9)!!, 1e-9)
        assertEquals(1.0, d.neededAverage(1.4)!!, 1e-9)
        assertNull(DegreeProgress.of(listOf(GradeView("1", "All", 180.0, 2.0, null, null))).neededAverage(1.5))
    }
}

class StudyWeekTest {
    @Test
    fun minutesPerCourseInTheWeekAndTargetsFromEcts() {
        val m = 60_000L
        val sessions =
            listOf(
                StudyView("1", "ds", 0, 50 * m),
                StudyView("2", "ds", 100 * m, 125 * m),
                StudyView("3", null, 200 * m, 230 * m),
                StudyView("4", "ds", 10_000 * m, 10_060 * m),
            )
        val w = StudyWeek.of(sessions, 0, 1_000 * m, mapOf("ds" to 6.0, "era" to 0.0))
        assertEquals(mapOf("ds" to 75, null to 30), w.minutes)
        assertEquals(105, w.total)
        assertEquals(mapOf("ds" to 720), w.targets, "6 ECTS × 30 h / 15 weeks = 12 h a week")
    }
}

class ActivityTest {
    @Test
    fun daysAndStreak() {
        val days = Activity.byDay(listOf(10L, 10L, 12L), mapOf(11L to 1), mapOf(12L to 45, 8L to 20))
        assertEquals(DayActivity(2, 0, 0), days[10])
        assertEquals(2, days.getValue(12).score, "a task and 45 min (one half hour)")
        assertEquals(3, Activity.streak(days, 12), "10, 11, 12")
        assertEquals(3, Activity.streak(days, 13), "an empty today does not break it")
        assertEquals(0, Activity.streak(days, 15))
        assertEquals(1, Activity.streak(days, 8), "20 min of study is still a day")
    }
}
