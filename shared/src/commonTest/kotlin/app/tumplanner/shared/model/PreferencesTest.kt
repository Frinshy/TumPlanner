package app.tumplanner.shared.model

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PreferencesTest {
    @Test
    fun roundTripsThroughTheRecordFields() {
        val p =
            Preferences(
                timer = TimerPrefs(presets = listOf(30, 90), defaultMin = 90, pomodoro = true, longBreakEvery = 3),
                plan = PlanPrefs(fromMin = 8 * 60, days = setOf(1, 2, 3, 4, 5, 6)),
                calendar = CalendarPrefs(view = CalendarPrefs.WEEK, hour12 = true, weekStart = 7),
                player = PlayerPrefs(skipSec = 30, rates = mapOf("c1" to 1.5f)),
                today = TodayPrefs(hidden = setOf(TodayPrefs.STATS), startTab = TodayPrefs.TASKS),
            )
        assertEquals(p.sane(), Preferences.from(p.fields()))
        assertEquals(30, p.sane().timer.tileMin, "a tile length that is no preset falls back to the first")
    }

    @Test
    fun anEditSendsOnlyTheSettingsThatChanged() {
        val old = Preferences()
        val new = old.copy(player = PlayerPrefs(skipSec = 5))
        assertEquals(setOf("player.skipSec"), new.changedFrom(old).keys)
        assertEquals(setOf("player.skipSec"), old.changedFrom(new).keys, "back to the default is a change too")
    }

    @Test
    fun twoDevicesChangingDifferentSettingsOfOneGroupBothKeepTheirs() {
        val base = Preferences().fields()
        val a = Preferences(timer = TimerPrefs(pomodoro = true)).changedFrom(Preferences())
        val b = Preferences(timer = TimerPrefs(shortBreakMin = 10)).changedFrom(Preferences())
        val merged = Preferences.from(base + a + b)
        assertEquals(true, merged.timer.pomodoro)
        assertEquals(10, merged.timer.shortBreakMin)
    }

    @Test
    fun brokenOrUnknownValuesFallBackOneByOne() {
        val fields =
            mapOf(
                "timer.presets" to JsonPrimitive("not a list"),
                "timer.pomodoro" to JsonPrimitive(true),
                "player.skipSec" to JsonPrimitive(15),
                "player.fromTheFuture" to JsonPrimitive(true),
                "somethingElse" to JsonPrimitive(1),
            )
        val p = Preferences.from(fields)
        assertEquals(TimerPrefs().presets, p.timer.presets)
        assertEquals(true, p.timer.pomodoro, "the broken neighbour does not take it down")
        assertEquals(15, p.player.skipSec)
        assertEquals(Preferences(), Preferences.from(emptyMap()))
    }

    @Test
    fun saneKeepsValuesInRange() {
        val t = TimerPrefs(presets = listOf(0, -5, 25, 25, 9_999), defaultMin = 50, tileMin = 0, longBreakEvery = 1).sane()
        assertEquals(listOf(25), t.presets)
        assertEquals(25, t.defaultMin, "a default that is no preset falls back to the first")
        assertEquals(0, t.tileMin, "free stays free")
        assertEquals(2, t.longBreakEvery)
        val p = PlanPrefs(fromMin = 20 * 60, untilMin = 9 * 60, days = setOf(0, 8), minBlockMin = 200, maxBlockMin = 60).sane()
        assertTrue(p.untilMin > p.fromMin)
        assertEquals((1..5).toSet(), p.days)
        assertEquals(60, p.minBlockMin, "never longer than the longest block")
        val c = CalendarPrefs(view = "month", firstHour = 22, lastHour = 3, weekStart = 0).sane()
        assertEquals(CalendarPrefs.AUTO, c.view)
        assertEquals(23, c.lastHour)
        assertEquals(1, c.weekStart)
        assertEquals(setOf(TodayPrefs.EXAMS), TodayPrefs(hidden = setOf(TodayPrefs.EXAMS, "gone")).sane().hidden)
    }

    @Test
    fun everyFewBlocksTheBreakIsLong() {
        val t = TimerPrefs(shortBreakMin = 5, longBreakMin = 20, longBreakEvery = 3)
        assertEquals(listOf(5, 5, 20, 5, 5, 20), (1..6).map(t::breakAfter))
    }

    @Test
    fun ownWeeklyTargetsWinOverTheEctsOnes() {
        val week =
            StudyWeek.of(
                emptyList(),
                0,
                Long.MAX_VALUE,
                mapOf("a" to 6.0, "b" to 5.0),
                hoursPerEcts = 25,
                weeks = 10,
                own = mapOf("b" to 120, "c" to 60),
            )
        assertEquals(mapOf("a" to 6 * 25 * 60 / 10, "b" to 120, "c" to 60), week.targets)
    }
}
