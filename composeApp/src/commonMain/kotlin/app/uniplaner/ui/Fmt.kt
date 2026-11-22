package app.uniplaner.ui

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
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

    fun weekday(d: DayOfWeek): String = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")[d.ordinal]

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

    private fun two(n: Int) = n.toString().padStart(2, '0')

    private const val MINUTE = 60_000L
    private const val HOUR_MIN = 60L
    private const val WEEK = 6L
}
