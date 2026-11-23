package app.uniplaner.shared.model

import app.uniplaner.shared.sync.SyncRecord
import kotlin.math.round

/**
 * Artemis points of one course. Only [Scoring.GRADED] exercises count towards [earned] and [reachable]; bonus
 * points are extra. [reachable]: points of exercises that are graded or past their due date, which is what the
 * course score so far is measured against. [open]: points of exercises still to hand in.
 */
data class ArtemisProgress(
    val earned: Double,
    val reachable: Double,
    val open: Double,
    val bonus: Double,
    val graded: Int,
    val exercises: Int,
) {
    /** Percent of [reachable], or null before anything counts. */
    val percent: Double? get() = if (reachable > 0) round1(earned * PERCENT / reachable) else null

    companion object {
        /** Summarises [tasks] (any source; only Artemis exercises with points count). */
        fun of(
            tasks: List<TaskView>,
            now: Long,
        ): ArtemisProgress? {
            val ex = tasks.filter { it.origin == Source.ARTEMIS && (it.points ?: 0.0) > 0 && it.scoring != Scoring.UNGRADED }
            if (ex.isEmpty()) return null
            val (bonus, graded) = ex.partition { it.scoring == Scoring.BONUS }
            val scored = graded.filter { it.score != null }
            val past = graded.filter { it.score == null && it.due != null && it.due <= now }
            val open = graded.filter { it.score == null && (it.due == null || it.due > now) }
            return ArtemisProgress(
                earned = round1(scored.sumOf { it.score ?: 0.0 }),
                reachable = round1((scored + past).sumOf { it.points ?: 0.0 }),
                open = round1(open.sumOf { it.points ?: 0.0 }),
                bonus = round1(bonus.sumOf { it.score ?: 0.0 }),
                graded = scored.size,
                exercises = ex.size,
            )
        }
    }
}

/** A module the user entered: done with a [grade], or planned/running without one. */
data class GradeView(
    val id: String,
    val title: String,
    val ects: Double,
    val grade: Double?,
    val semester: String?,
    val courseId: String?,
) {
    /** TUM: 4.0 is the worst passing grade. */
    val passed: Boolean get() = grade != null && grade <= PASS_LIMIT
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
    )
}

/**
 * ECTS towards the degree and the ECTS-weighted average of passed modules. A plain weighted mean; TUM's official
 * degree grade can weight or drop modules differently.
 */
data class DegreeProgress(
    val passedEcts: Double,
    val plannedEcts: Double,
    val target: Double,
    val average: Double?,
) {
    companion object {
        /** B.Sc. Informatik. */
        const val BSC_ECTS = 180.0

        fun of(
            grades: List<GradeView>,
            target: Double = BSC_ECTS,
        ): DegreeProgress {
            val passed = grades.filter { it.passed && it.ects > 0 }
            val ects = passed.sumOf { it.ects }
            val avg = if (ects > 0) passed.sumOf { it.ects * (it.grade ?: 0.0) } / ects else null
            return DegreeProgress(
                passedEcts = round1(ects),
                plannedEcts = round1(grades.filter { it.grade == null }.sumOf { it.ects }),
                target = target,
                // Two decimals; the official rounding rules are not applied.
                average = avg?.let { round(it * HUNDRED) / HUNDRED },
            )
        }
    }
}

private fun round1(x: Double) = round(x * TEN) / TEN

private const val PERCENT = 100.0
private const val TEN = 10.0
private const val HUNDRED = 100.0
private const val PASS_LIMIT = 4.0
