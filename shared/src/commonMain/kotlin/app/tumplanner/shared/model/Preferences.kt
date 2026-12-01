package app.tumplanner.shared.model

import app.tumplanner.shared.sync.SyncRecord
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * What the user customised, synced so every device agrees. Lives in the [Prefs.APP] record of [Collections.PREF],
 * one user field per setting (`timer.presets`, `calendar.hour12`, …), so two devices changing different settings
 * both keep their change; last write wins per setting. Unknown or broken values fall back to their defaults, one
 * by one.
 *
 * Per-device settings (theme, accent colour, notifications) are not here: a phone and a laptop may differ.
 */
data class Preferences(
    val timer: TimerPrefs = TimerPrefs(),
    val plan: PlanPrefs = PlanPrefs(),
    val targets: TargetPrefs = TargetPrefs(),
    val calendar: CalendarPrefs = CalendarPrefs(),
    val player: PlayerPrefs = PlayerPrefs(),
    val today: TodayPrefs = TodayPrefs(),
    val tasks: TaskPrefs = TaskPrefs(),
    val widgets: WidgetPrefs = WidgetPrefs(),
) {
    /** Every setting as a user field of [Prefs.APP], `group.name` to its JSON value. */
    fun fields(): Map<String, JsonElement> =
        buildMap {
            fun <T> group(
                key: String,
                serializer: KSerializer<T>,
                value: T,
            ) = PrefsJson.encodeToJsonElement(serializer, value).jsonObject.forEach { (name, v) -> put("$key.$name", v) }
            group(TIMER, TimerPrefs.serializer(), timer)
            group(PLAN, PlanPrefs.serializer(), plan)
            group(TARGETS, TargetPrefs.serializer(), targets)
            group(CALENDAR, CalendarPrefs.serializer(), calendar)
            group(PLAYER, PlayerPrefs.serializer(), player)
            group(TODAY, TodayPrefs.serializer(), today)
            group(TASKS, TaskPrefs.serializer(), tasks)
            group(WIDGETS, WidgetPrefs.serializer(), widgets)
        }

    /** Only the settings that differ from [old]: what an edit has to send. */
    fun changedFrom(old: Preferences): Map<String, JsonElement> {
        val before = old.fields()
        return fields().filter { (k, v) -> before[k] != v }
    }

    /** Every value inside its sensible range, so a hand-edited backup or an old client cannot break the app. */
    fun sane(): Preferences =
        copy(
            timer = timer.sane(),
            plan = plan.sane(),
            targets = targets.sane(),
            calendar = calendar.sane(),
            player = player.sane(),
            today = today.sane(),
            tasks = tasks.sane(),
            widgets = widgets.sane(),
        )

    companion object {
        const val TIMER = "timer"
        const val PLAN = "plan"
        const val TARGETS = "targets"
        const val CALENDAR = "calendar"
        const val PLAYER = "player"
        const val TODAY = "today"
        const val TASKS = "tasks"
        const val WIDGETS = "widgets"
        val GROUPS = listOf(TIMER, PLAN, TARGETS, CALENDAR, PLAYER, TODAY, TASKS, WIDGETS)

        /** Defaults are written too: going back to one has to reach the other devices as a change. */
        private val PrefsJson =
            Json(ModelJson) {
                encodeDefaults = true
                explicitNulls = true
            }

        /** Reads the user fields of [Prefs.APP]; any setting missing or unreadable keeps its default. */
        fun from(fields: Map<String, JsonElement?>): Preferences {
            fun <T> group(
                key: String,
                serializer: KSerializer<T>,
                default: T,
            ): T {
                val own =
                    fields
                        .filterKeys { it.startsWith("$key.") }
                        .mapNotNull { (k, v) -> v?.let { k.removePrefix("$key.") to it } }

                fun decode(entries: List<Pair<String, JsonElement>>) =
                    runCatching { ModelJson.decodeFromJsonElement(serializer, JsonObject(entries.toMap())) }.getOrNull()
                // All at once; if one value is broken, keep the others that read.
                return decode(own)
                    ?: own
                        .fold(emptyList<Pair<String, JsonElement>>()) { ok, e -> if (decode(ok + e) != null) ok + e else ok }
                        .let(::decode) ?: default
            }
            return Preferences(
                timer = group(TIMER, TimerPrefs.serializer(), TimerPrefs()),
                plan = group(PLAN, PlanPrefs.serializer(), PlanPrefs()),
                targets = group(TARGETS, TargetPrefs.serializer(), TargetPrefs()),
                calendar = group(CALENDAR, CalendarPrefs.serializer(), CalendarPrefs()),
                player = group(PLAYER, PlayerPrefs.serializer(), PlayerPrefs()),
                today = group(TODAY, TodayPrefs.serializer(), TodayPrefs()),
                tasks = group(TASKS, TaskPrefs.serializer(), TaskPrefs()),
                widgets = group(WIDGETS, WidgetPrefs.serializer(), WidgetPrefs()),
            ).sane()
        }
    }
}

fun SyncRecord.toPreferences(): Preferences =
    if (user.deleted) {
        Preferences()
    } else {
        Preferences.from(
            user.fields.mapValues {
                it.value.value
            },
        )
    }

/** The study timer. Minutes; a preset of 0 is a free session that runs until stopped. */
@Serializable
data class TimerPrefs(
    /** Focus lengths offered, in this order; "Free" is always offered after them. */
    val presets: List<Int> = listOf(25, 50),
    /** Preselected when the timer opens: one of [presets], or 0 for free. */
    val defaultMin: Int = 25,
    /** Preselected course, or null for none. */
    val defaultCourseId: String? = null,
    /** What the Android Quick Settings tile starts: one of [presets], or 0 for free. */
    val tileMin: Int = 25,
    /** After a focus block, a break; after the break the next focus block, or a notification to start it. */
    val pomodoro: Boolean = false,
    val shortBreakMin: Int = 5,
    val longBreakMin: Int = 15,
    /** Every this many focus blocks, the break is a long one. */
    val longBreakEvery: Int = 4,
    /** The next focus block starts by itself when a break ends; off: the timer stops and notifies. */
    val autoContinue: Boolean = false,
) {
    fun sane(): TimerPrefs {
        val p =
            presets
                .filter { it in 1..MAX_FOCUS }
                .distinct()
                .take(MAX_PRESETS)
                .ifEmpty { listOf(DEFAULT_FOCUS) }
        return copy(
            presets = p,
            defaultMin = defaultMin.takeIf { it == 0 || it in p } ?: p.first(),
            tileMin = tileMin.takeIf { it == 0 || it in p } ?: p.first(),
            shortBreakMin = shortBreakMin.coerceIn(1, MAX_BREAK),
            longBreakMin = longBreakMin.coerceIn(1, MAX_BREAK),
            longBreakEvery = longBreakEvery.coerceIn(2, MAX_CYCLE),
        )
    }

    /** The break after focus block number [done] (1-based). */
    fun breakAfter(done: Int): Int = if (done > 0 && done % longBreakEvery == 0) longBreakMin else shortBreakMin

    companion object {
        const val MAX_FOCUS = 4 * 60
        const val MAX_BREAK = 60
        const val MAX_CYCLE = 10
        const val MAX_PRESETS = 5
        private const val DEFAULT_FOCUS = 25
    }
}

/** "Plan my week". Times of day are minutes after midnight; days are ISO numbers (1 Monday to 7 Sunday). */
@Serializable
data class PlanPrefs(
    val fromMin: Int = 9 * 60,
    val untilMin: Int = 20 * 60,
    val days: Set<Int> = (1..5).toSet(),
    val dailyCapMin: Int = 3 * 60,
    val maxBlockMin: Int = 90,
    val minBlockMin: Int = 25,
    val breakMin: Int = 15,
    /** What a task without an estimate counts as. */
    val defaultTaskMin: Int = 60,
) {
    fun sane(): PlanPrefs {
        val from = fromMin.coerceIn(0, DAY_MIN - STEP)
        val maxBlock = maxBlockMin.coerceIn(STEP, MAX_BLOCK)
        return copy(
            fromMin = from,
            untilMin = untilMin.coerceIn(from + STEP, DAY_MIN),
            days = days.filter { it in 1..7 }.toSet().ifEmpty { (1..5).toSet() },
            dailyCapMin = dailyCapMin.coerceIn(STEP, DAY_MIN),
            maxBlockMin = maxBlock,
            minBlockMin = minBlockMin.coerceIn(STEP, maxBlock),
            breakMin = breakMin.coerceIn(0, MAX_BREAK),
            defaultTaskMin = defaultTaskMin.coerceIn(STEP, MAX_BLOCK * 4),
        )
    }

    companion object {
        const val DAY_MIN = 24 * 60
        const val STEP = 15
        const val MAX_BLOCK = 4 * 60
        const val MAX_BREAK = 60
    }
}

/** What a week of study should be per course, in Progress. */
@Serializable
data class TargetPrefs(
    /** Workload of one ECTS credit; TUM uses about 30 hours. */
    val hoursPerEcts: Int = StudyWeek.HOURS_PER_ECTS,
    /** Weeks the workload spreads over. */
    val semesterWeeks: Int = StudyWeek.SEMESTER_WEEKS,
    /** Course id to the user's own target in minutes a week; overrides the ECTS-based one. */
    val perCourseMin: Map<String, Int> = emptyMap(),
    /** Preselected grade goal in Progress. */
    val gradeGoal: Double = 2.0,
) {
    fun sane(): TargetPrefs =
        copy(
            hoursPerEcts = hoursPerEcts.coerceIn(MIN_HOURS, MAX_HOURS),
            semesterWeeks = semesterWeeks.coerceIn(1, MAX_WEEKS),
            perCourseMin = perCourseMin.filterValues { it in 1..MAX_WEEK_MIN },
            gradeGoal = gradeGoal.coerceIn(BEST, PASS),
        )

    companion object {
        const val MIN_HOURS = 20
        const val MAX_HOURS = 40
        const val MAX_WEEKS = 30
        const val MAX_WEEK_MIN = 60 * 60
        const val BEST = 1.0
        const val PASS = 4.0
    }
}

/** How the calendar and every time on screen look. */
@Serializable
data class CalendarPrefs(
    /** The view the calendar opens with: [AUTO] (agenda on phones, week on wide windows), [AGENDA] or [WEEK]. */
    val view: String = AUTO,
    /** Hours the day and week grids show at least; sessions outside widen them. */
    val firstHour: Int = 8,
    val lastHour: Int = 20,
    /** ISO day the week starts on: 1 Monday, 6 Saturday, 7 Sunday. */
    val weekStart: Int = 1,
    /** "2:30 PM" instead of "14:30". */
    val hour12: Boolean = false,
    /** The week grid shows Saturday and Sunday even when nothing happens then. */
    val weekends: Boolean = true,
) {
    fun sane(): CalendarPrefs {
        val first = firstHour.coerceIn(0, LAST_HOUR - 1)
        return copy(
            view = view.takeIf { it in VIEWS } ?: AUTO,
            firstHour = first,
            lastHour = lastHour.coerceIn(first + 1, LAST_HOUR),
            weekStart = weekStart.takeIf { it in 1..7 } ?: 1,
        )
    }

    companion object {
        const val AUTO = "auto"
        const val AGENDA = "agenda"
        const val WEEK = "week"
        val VIEWS = listOf(AUTO, AGENDA, WEEK)
        private const val LAST_HOUR = 24
    }
}

/** The recording player. */
@Serializable
data class PlayerPrefs(
    /** Seconds the skip buttons, arrow keys and double-taps jump. */
    val skipSec: Int = 10,
    /** Silence at least this long offers "Skip silence". */
    val silenceSec: Int = 20,
    /** Share of a recording after which it counts as watched. */
    val watchedAt: Double = 0.9,
    /** At the end of a recording, the next one of the course plays. */
    val autoplayNext: Boolean = false,
    /** Each course keeps its own speed ([rates]); off: one speed for all, per device. */
    val ratePerCourse: Boolean = false,
    /** Course id to its speed, filled while [ratePerCourse] is on. */
    val rates: Map<String, Float> = emptyMap(),
) {
    fun sane(): PlayerPrefs =
        copy(
            skipSec = skipSec.coerceIn(1, MAX_SKIP),
            silenceSec = silenceSec.coerceIn(MIN_SILENCE, MAX_SILENCE),
            watchedAt = watchedAt.coerceIn(MIN_WATCHED, 1.0),
            // The most recently set ones last; old courses drop out.
            rates =
                rates
                    .filterValues { it in MIN_RATE..MAX_RATE }
                    .entries
                    .toList()
                    .takeLast(MAX_RATES)
                    .associate { it.key to it.value },
        )

    companion object {
        val SKIP_OPTIONS = listOf(5, 10, 15, 30)
        private const val MAX_SKIP = 120
        private const val MIN_SILENCE = 5
        private const val MAX_SILENCE = 300
        private const val MIN_WATCHED = 0.5
        private const val MIN_RATE = 0.25f
        private const val MAX_RATE = 4f
        private const val MAX_RATES = 30
    }
}

/** The Today tab and where the app opens. */
@Serializable
data class TodayPrefs(
    /** Parts left out of Today, by [CARDS] key. */
    val hidden: Set<String> = emptySet(),
    /** The parts of Today top to bottom ([CARDS] keys); wide windows fill their columns left to right in this order. */
    val order: List<String> = CARDS,
    /** The tab the app opens on: a [TABS] key. */
    val startTab: String = TODAY,
    /** Due soon shows deadlines this many days ahead. */
    val deadlineDays: Int = 7,
    /** Exams shows exams this many days ahead (also exam prep). */
    val examDays: Int = 60,
    val maxDeadlines: Int = 8,
    val maxExams: Int = 3,
) {
    fun sane(): TodayPrefs =
        copy(
            hidden = hidden.filter { it in CARDS }.toSet(),
            // Every part exactly once, so new parts and broken lists still show everything.
            order = (order.filter { it in CARDS } + CARDS).distinct(),
            startTab = startTab.takeIf { it in TABS } ?: TODAY,
            deadlineDays = deadlineDays.coerceIn(1, MAX_DAYS),
            examDays = examDays.coerceIn(1, MAX_EXAM_DAYS),
            maxDeadlines = maxDeadlines.coerceIn(1, MAX_ITEMS),
            maxExams = maxExams.coerceIn(1, MAX_ITEMS),
        )

    fun shows(card: String): Boolean = card !in hidden

    companion object {
        const val NOW = "now"
        const val STATS = "stats"
        const val EXAMS = "exams"
        const val SCHEDULE = "schedule"
        const val DEADLINES = "deadlines"
        const val CATCH_UP = "catchUp"
        val CARDS = listOf(NOW, STATS, EXAMS, SCHEDULE, DEADLINES, CATCH_UP)

        const val TODAY = "today"
        const val CALENDAR = "calendar"
        const val TASKS = "tasks"
        const val LECTURES = "lectures"
        const val COURSES = "courses"
        val TABS = listOf(TODAY, CALENDAR, TASKS, LECTURES, COURSES)
        private const val MAX_DAYS = 30
        private const val MAX_EXAM_DAYS = 365
        private const val MAX_ITEMS = 20
    }
}

/** Defaults for tasks. */
@Serializable
data class TaskPrefs(
    /** Minutes after midnight a quick-added task with a day but no time is due. */
    val quickDueMin: Int = 23 * 60 + 59,
    /** Estimate chips offered on a task, in minutes. */
    val estimates: List<Int> = listOf(15, 30, 60, 120, 240),
    /** Priority of a new own task: 0 normal, 1 important. */
    val defaultPriority: Int = 0,
    /** Done tasks leave the lists this many days after ticking off; null keeps them. */
    val hideDoneAfterDays: Int? = null,
) {
    fun sane(): TaskPrefs =
        copy(
            quickDueMin = quickDueMin.coerceIn(0, DAY_MIN - 1),
            estimates =
                estimates
                    .filter { it in 1..MAX_ESTIMATE }
                    .distinct()
                    .sorted()
                    .take(MAX_CHIPS)
                    .ifEmpty { TaskPrefs().estimates },
            defaultPriority = defaultPriority.coerceIn(0, 1),
            hideDoneAfterDays = hideDoneAfterDays?.coerceIn(0, MAX_DAYS),
        )

    companion object {
        const val DAY_MIN = 24 * 60
        const val MAX_ESTIMATE = 24 * 60
        const val MAX_CHIPS = 8
        const val MAX_DAYS = 365
    }
}

/** What the Android home-screen widgets show. */
@Serializable
data class WidgetPrefs(
    /** Sessions and deadlines this many days ahead. */
    val days: Int = 7,
    /** Exams this many days ahead. */
    val examDays: Int = 60,
    val maxDeadlines: Int = 20,
    val maxRecordings: Int = 6,
) {
    fun sane(): WidgetPrefs =
        copy(
            days = days.coerceIn(1, MAX_DAYS),
            examDays = examDays.coerceIn(1, MAX_EXAM_DAYS),
            maxDeadlines = maxDeadlines.coerceIn(1, MAX_ITEMS),
            maxRecordings = maxRecordings.coerceIn(1, MAX_ITEMS),
        )

    companion object {
        const val MAX_DAYS = 30
        const val MAX_EXAM_DAYS = 365
        const val MAX_ITEMS = 40
    }
}
