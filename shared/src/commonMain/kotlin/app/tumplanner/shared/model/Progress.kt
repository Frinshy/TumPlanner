package app.tumplanner.shared.model

import app.tumplanner.shared.sync.SyncRecord
import kotlin.math.floor
import kotlin.math.round

/** A module the user entered: done with a [grade], or planned/running without one. */
data class GradeView(
    val id: String,
    val title: String,
    val ects: Double,
    /** The grade as entered: the exam's grade when [bonus] applies. */
    val grade: Double?,
    val semester: String?,
    val courseId: String?,
    val bonus: Boolean = false,
) {
    /** What counts for the degree: [grade], one step better with the bonus. */
    val counted: Double? get() = grade?.let { if (bonus) Grades.withBonus(it) else it }

    /** TUM: 4.0 is the worst passing grade. */
    val passed: Boolean get() = counted.let { it != null && it <= Grades.PASS_LIMIT }
}

fun SyncRecord.toGradeView(): GradeView? {
    if (user.deleted) return null
    val title = userString(UserFields.TITLE)?.takeIf { it.isNotBlank() } ?: return null
    return GradeView(
        id = id,
        title = title,
        ects = userDouble(UserFields.ECTS) ?: 0.0,
        grade = userDouble(UserFields.GRADE),
        semester = userString(UserFields.SEMESTER)?.takeIf { it.isNotBlank() },
        courseId = userString(UserFields.COURSE_ID)?.takeIf { it.isNotEmpty() },
        bonus = userBool(UserFields.BONUS) == true,
    )
}

/** TUM's grade scale. */
object Grades {
    const val PASS_LIMIT = 4.0
    const val BEST = 1.0

    /** The grades an exam can get, best first. */
    val STEPS = listOf(1.0, 1.3, 1.7, 2.0, 2.3, 2.7, 3.0, 3.3, 3.7, 4.0, 4.3, 4.7, 5.0)

    /**
     * A grade bonus improves a passed exam by one step (2.0 becomes 1.7, 4.0 becomes 3.7); 1.0 stays 1.0 and a
     * failed exam stays failed. Grades between steps go to the next better step.
     */
    fun withBonus(grade: Double): Double {
        if (grade > PASS_LIMIT + EPS) return grade
        // The step at or just above the grade; one better than that is the next better step in both cases.
        val i = STEPS.indexOfFirst { it >= grade - EPS }.takeIf { it >= 0 } ?: return grade
        return STEPS[maxOf(i - 1, 0)]
    }

    /** TUM's rule for averages: one decimal, further decimals dropped without rounding (1.86 is 1.8). */
    fun official(average: Double): Double = floor(average * TEN + EPS) / TEN

    private const val EPS = 1e-9
    private const val TEN = 10.0
}

/**
 * ECTS towards the degree and the ECTS-weighted average of passed modules, with TUM's truncation as
 * [officialAverage]. TUM's degree grade can still weight or drop single modules; that is not modelled.
 */
data class DegreeProgress(
    val passedEcts: Double,
    val plannedEcts: Double,
    val target: Double,
    val average: Double?,
    /** Sum of ECTS × grade over passed modules, for [neededAverage]. */
    val gradePoints: Double = 0.0,
) {
    val officialAverage: Double? get() = average?.let(Grades::official)

    /** ECTS still missing to [target]. */
    val remainingEcts: Double get() = (target - passedEcts).coerceAtLeast(0.0)

    /**
     * The average the remaining ECTS need for an official final grade of [goal] or better: the overall average must
     * stay below [goal] + 0.1, since the decimals after the first are dropped. Null when nothing is left to earn.
     * A result under 1.0 means the goal is out of reach; over 4.0, that any pass will do.
     */
    fun neededAverage(goal: Double): Double? {
        val left = remainingEcts
        if (left <= 0) return null
        val limit = goal + STEP
        return (limit * target - gradePoints) / left
    }

    companion object {
        /** B.Sc. Informatik. */
        const val BSC_ECTS = 180.0

        fun of(
            grades: List<GradeView>,
            target: Double = BSC_ECTS,
        ): DegreeProgress {
            val passed = grades.filter { it.passed && it.ects > 0 }
            val ects = passed.sumOf { it.ects }
            val points = passed.sumOf { it.ects * (it.counted ?: 0.0) }
            val avg = if (ects > 0) points / ects else null
            return DegreeProgress(
                passedEcts = round1(ects),
                plannedEcts = round1(grades.filter { it.grade == null }.sumOf { it.ects }),
                target = target,
                average = avg?.let { round(it * HUNDRED) / HUNDRED },
                gradePoints = points,
            )
        }
    }
}

private fun round1(x: Double) = round(x * TEN) / TEN

private const val TEN = 10.0
private const val HUNDRED = 100.0
private const val STEP = 0.1
