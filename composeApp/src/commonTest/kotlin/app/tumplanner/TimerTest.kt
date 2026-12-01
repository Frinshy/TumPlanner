package app.tumplanner

import app.tumplanner.data.StudyTimer
import app.tumplanner.shared.model.TimerPrefs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TimerTest {
    private val min = 60_000L
    private val t0 = 1_000_000 * min
    private val breaks = TimerPrefs(pomodoro = true, shortBreakMin = 5, longBreakMin = 15, longBreakEvery = 3)

    @Test
    fun aFreeSessionNeverEndsByItself() {
        assertNull(StudyTimer(t0, null, null).step(breaks, t0 + 600 * min))
    }

    @Test
    fun withoutBreaksAFocusBlockIsSavedAndStops() {
        val s = StudyTimer(t0, "c", 25).step(TimerPrefs(), t0 + 25 * min)!!
        assertEquals(t0 to t0 + 25 * min, s.study)
        assertNull(s.next)
    }

    @Test
    fun aFocusBlockIsFollowedByABreakFromItsEnd() {
        val s = StudyTimer(t0, "c", 25).step(breaks, t0 + 25 * min)!!
        assertEquals(t0 to t0 + 25 * min, s.study)
        assertEquals(StudyTimer(t0 + 25 * min, "c", 25, breakMin = 5, round = 1), s.next)
        assertEquals(t0 + 30 * min, s.next!!.end)
    }

    @Test
    fun theLastBlockOfACycleGetsTheLongBreak() {
        val s = StudyTimer(t0, "c", 25, round = 3).step(breaks, t0 + 25 * min)!!
        assertEquals(15, s.next!!.breakMin)
    }

    @Test
    fun aBreakStopsUnlessTheUserWantsTheNextBlockByItself() {
        val pause = StudyTimer(t0, "c", 25, breakMin = 5, round = 1)
        val end = t0 + 5 * min
        assertEquals(null, pause.step(breaks, end)!!.next, "auto-continue off")
        val auto = breaks.copy(autoContinue = true)
        val s = pause.step(auto, end)!!
        assertNull(s.study, "a break is no study time")
        assertEquals(StudyTimer(end, "c", 25, round = 2), s.next, "the next block starts at the break's end")
    }

    @Test
    fun theCycleEndsAfterItsLongBreak() {
        val auto = breaks.copy(autoContinue = true)
        val long = StudyTimer(t0, "c", 25, breakMin = 15, round = 3)
        assertNull(long.step(auto, t0 + 15 * min)!!.next)
        assertEquals(1, long.nextFocus(auto, t0 + 10 * min).round, "skipping the long break starts a new cycle")
        assertEquals(3, StudyTimer(t0, "c", 25, breakMin = 5, round = 2).nextFocus(auto, t0).round)
    }

    @Test
    fun aClosedAppDoesNotPileUpStudyTime() {
        val auto = breaks.copy(autoContinue = true)
        // Closed during focus; opened hours later. The block counts up to its end, the break runs from then on.
        var t: StudyTimer = StudyTimer(t0, "c", 25)
        val later = t0 + 5 * 60 * min
        val first = t.step(auto, later)!!
        assertEquals(t0 to t0 + 25 * min, first.study)
        t = first.next!!
        // That break is long over too: it ends the chain instead of starting block after block.
        val second = t.step(auto, later)!!
        assertNull(second.study)
        assertNull(second.next)
        // Opened again a minute after a break ended: that one does go on.
        assertEquals(2, t.step(auto, t.end!! + min)!!.next!!.round)
    }
}
