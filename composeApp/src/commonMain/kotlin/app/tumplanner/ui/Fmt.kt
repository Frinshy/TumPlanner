package app.tumplanner.ui

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

/** Date and time display. All inputs are epoch milliseconds; output is in the device time zone. */
object Fmt {
    val zone: TimeZone get() = TimeZone.currentSystemDefault()

    fun now(): Long = Clock.System.now().toEpochMilliseconds()

    fun local(ms: Long): LocalDateTime = Instant.fromEpochMilliseconds(ms).toLocalDateTime(zone)

    fun today(): LocalDate = local(now()).date

    fun startOf(day: LocalDate): Long = day.atStartOfDayIn(zone).toEpochMilliseconds()

    fun time(ms: Long): String = local(ms).let { "${two(it.hour)}:${two(it.minute)}" }

    fun day(d: LocalDate): String = "${weekday(d.dayOfWeek)} ${d.day}.${d.month.ordinal + 1}."

    /** [day] of the local day [ms] falls on; for callers without kotlinx-datetime (the Android widgets). */
    fun dayOf(ms: Long): String = day(local(ms).date)

    fun weekday(d: DayOfWeek): String = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")[d.ordinal]

    /** "Monday, 23 November". */
    fun dayLong(d: LocalDate): String =
        "${listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")[d.dayOfWeek.ordinal]}, " +
            "${d.day} ${month(d)}"

    /** "November". */
    fun month(d: LocalDate): String =
        listOf(
            "January",
            "February",
            "March",
            "April",
            "May",
            "June",
            "July",
            "August",
            "September",
            "October",
            "November",
            "December",
        )[d.month.ordinal]

    /** "today 14:00", "tomorrow 23:59", "Fri 5.12. 12:00", or the date with year when far away. */
    fun dueText(ms: Long): String {
        val d = local(ms).date
        val days = d.toEpochDays() - today().toEpochDays()
        val dayText =
            when {
                days == 0L -> "today"
                days == 1L -> "tomorrow"
                days == -1L -> "yesterday"
                days in -WEEK..WEEK -> day(d)
                else -> "${d.day}.${d.month.ordinal + 1}.${d.year}"
            }
        return "$dayText ${time(ms)}"
    }

    /** "in 12 min", "in 3 h", "now", "5 min ago". */
    fun relative(ms: Long): String {
        val min = (ms - now()) / MINUTE
        return when {
            min in -1..1 -> "now"
            min > 0 && min < HOUR_MIN -> "in $min min"
            min > 0 -> "in ${min / HOUR_MIN} h"
            -min < HOUR_MIN -> "${-min} min ago"
            else -> "${-min / HOUR_MIN} h ago"
        }
    }

    /** [day] at [minutes] after local midnight, as epoch ms. */
    fun at(
        day: LocalDate,
        minutes: Int,
    ): Long = LocalDateTime(day, LocalTime(minutes / HOUR_MIN.toInt(), minutes % HOUR_MIN.toInt())).toInstant(zone).toEpochMilliseconds()

    /** Minutes after local midnight. */
    fun minuteOfDay(ms: Long): Int = local(ms).let { it.hour * HOUR_MIN.toInt() + it.minute }

    /** "9", "9:30", "09.30" or "0930" to minutes after midnight; null if it is not a time. */
    fun parseTime(text: String): Int? {
        val m = TIME.matchEntire(text.trim()) ?: return null
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].ifEmpty { "0" }.toInt()
        return if (h < HOURS && min < HOUR_MIN) h * HOUR_MIN.toInt() + min else null
    }

    fun clock(minutes: Int): String = "${two(minutes / HOUR_MIN.toInt())}:${two(minutes % HOUR_MIN.toInt())}"

    /** "30 min", "1 h", "1 h 30 min". */
    fun duration(minutes: Int): String {
        val h = minutes / HOUR_MIN.toInt()
        val m = minutes % HOUR_MIN.toInt()
        return listOfNotNull(h.takeIf { it > 0 }?.let { "$it h" }, m.takeIf { it > 0 || h == 0 }?.let { "$it min" }).joinToString(" ")
    }

    private val TIME = Regex("([01]?\\d|2[0-3])(?:[:.]?([0-5]\\d))?")
    private const val HOURS = 24

    private fun two(n: Int) = n.toString().padStart(2, '0')

    private const val MINUTE = 60_000L
    private const val HOUR_MIN = 60L
    private const val WEEK = 6L
}
