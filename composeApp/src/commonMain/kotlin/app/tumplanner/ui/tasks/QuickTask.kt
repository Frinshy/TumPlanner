package app.tumplanner.ui.tasks

import app.tumplanner.shared.model.CourseView
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.END_OF_DAY
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** A task typed as one line: "DS sheet 4 fri 14 !". */
data class QuickTask(
    val title: String,
    val due: Long?,
    val courseId: String?,
    val important: Boolean,
)

/**
 * Reads [text] as a task: a course's short name or code picks the course; "today", "tomorrow", a weekday or a date
 * ("18.12.") sets the day, a time ("14", "14:30", "14h") the hour; "!" marks it important; the rest is the title.
 * English and German words both work. A day without a time is due at [dueMin] (23:59 unless the user picked another
 * time); a time without a day is due today, or
 * tomorrow once that time has passed. A leading "+" is ignored. Null when no title is left.
 */
fun parseQuickTask(
    text: String,
    courses: List<CourseView>,
    now: Long,
    dueMin: Int = END_OF_DAY,
): QuickTask? {
    val today = Fmt.local(now).date
    var day: LocalDate? = null
    var minute: Int? = null
    var courseId: String? = null
    var important = false
    val words =
        text
            .trim()
            .removePrefix("+")
            .split(' ')
            .filter { it.isNotBlank() }
    val title = mutableListOf<String>()
    // A bare number is a time only right after the day word ("fri 14"), so "sheet 4" stays in the title.
    var afterDay = false
    for (w in words) {
        val lower = w.lowercase()
        val bare = afterDay
        afterDay = false
        when {
            w == "!" -> important = true
            day == null && dayOf(lower, today) != null -> {
                day = dayOf(lower, today)
                afterDay = true
            }
            minute == null && timeOf(lower, bare) != null -> minute = timeOf(lower, bare)
            courseId == null && courseOf(lower, courses) != null -> courseId = courseOf(lower, courses)
            else -> title += w
        }
    }
    if (title.isEmpty()) return null
    val due =
        when {
            day != null -> Fmt.at(day, minute ?: dueMin)
            minute != null -> Fmt.at(today, minute).let { if (it > now) it else Fmt.at(today.plus(1, DateTimeUnit.DAY), minute) }
            else -> null
        }
    return QuickTask(title.joinToString(" "), due, courseId, important)
}

private fun dayOf(
    w: String,
    today: LocalDate,
): LocalDate? {
    when (w) {
        "today", "heute" -> return today
        "tomorrow", "morgen" -> return today.plus(1, DateTimeUnit.DAY)
    }
    WEEKDAYS.indexOfFirst { w in it }.takeIf { it >= 0 }?.let { target ->
        val ahead = (target - today.dayOfWeek.ordinal + DAYS_A_WEEK) % DAYS_A_WEEK
        return today.plus(ahead, DateTimeUnit.DAY)
    }
    val m = DATE.matchEntire(w) ?: return null
    val d = m.groupValues[1].toInt()
    val month = m.groupValues[2].toInt()
    val year =
        m.groupValues[3]
            .takeIf { it.isNotEmpty() }
            ?.toInt()
            ?.let { if (it < CENTURY) it + MILLENNIUM else it }
    return runCatching {
        val date = LocalDate(year ?: today.year, month, d)
        // "3.1." in December means next January.
        if (year == null && date < today) LocalDate(today.year + 1, month, d) else date
    }.getOrNull()
}

private fun timeOf(
    w: String,
    bare: Boolean,
): Int? {
    val m = TIME.matchEntire(w) ?: return null
    val explicit = m.groupValues[2].isNotEmpty() || m.groupValues[3].isNotEmpty()
    if (!explicit && !bare) return null
    val h = m.groupValues[1].toInt()
    val min = m.groupValues[2].takeIf { it.isNotEmpty() }?.toInt() ?: 0
    return if (h < HOURS && min < MINUTES) h * MINUTES + min else null
}

private fun courseOf(
    w: String,
    courses: List<CourseView>,
): String? =
    courses
        .firstOrNull { c -> c.short.lowercase() == w || c.code?.lowercase() == w }
        ?.id

private val WEEKDAYS =
    listOf(
        setOf("mon", "monday", "mo", "montag"),
        setOf("tue", "tues", "tuesday", "di", "dienstag"),
        setOf("wed", "wednesday", "mi", "mittwoch"),
        // No "do" and "so": too common as words in a title.
        setOf("thu", "thurs", "thursday", "donnerstag"),
        setOf("fri", "friday", "fr", "freitag"),
        setOf("sat", "saturday", "sa", "samstag"),
        setOf("sun", "sunday", "sonntag"),
    )

private val DATE = Regex("(\\d{1,2})\\.(\\d{1,2})\\.?(\\d{2}|\\d{4})?")

/** "14" (next to a day only), "14:30", "14h", "14uhr". */
private val TIME = Regex("([01]?\\d|2[0-3])(?::([0-5]\\d))?(h|uhr)?")
private const val DAYS_A_WEEK = 7
private const val HOURS = 24
private const val MINUTES = 60
private const val CENTURY = 100
private const val MILLENNIUM = 2000
