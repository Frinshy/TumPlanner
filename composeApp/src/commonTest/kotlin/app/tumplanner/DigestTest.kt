package app.tumplanner

import app.tumplanner.data.Digest
import app.tumplanner.data.DigestPart
import app.tumplanner.shared.model.CourseView
import app.tumplanner.shared.model.EventKind
import app.tumplanner.shared.model.EventSource
import app.tumplanner.shared.model.EventView
import app.tumplanner.shared.model.LectureSource
import app.tumplanner.shared.model.LectureView
import app.tumplanner.shared.model.Source
import app.tumplanner.shared.model.TaskView
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DigestTest {
    // UTC: the web test runner has no time-zone database.
    private val zone = TimeZone.UTC
    private val day = LocalDate(2026, 11, 30)
    private val midnight = day.atStartOfDayIn(zone).toEpochMilliseconds()
    private val h = 3_600_000L
    private val courses = listOf(CourseView("ds", "Diskrete Strukturen", null, null, false, short = "DS"))

    private fun session(
        id: String,
        at: Long,
        kind: EventKind = EventKind.LECTURE,
        hidden: Boolean = false,
    ) = EventView(id, EventSource(Source.TUMONLINE, "Vorlesung $id", at, at + 2 * h, kind = kind), hidden, courseId = "ds")

    private fun task(
        title: String,
        due: Long,
        done: Boolean = false,
    ) = TaskView(title, title, due, null, false, null, Source.MOODLE, null, done, 0, null, emptySet())

    @Test
    fun theDayInOneLine() {
        val events = listOf(session("a", midnight + 14 * h), session("b", midnight + 10 * h), session("c", midnight + 8 * h, hidden = true))
        val tasks =
            listOf(
                task("Blatt 4", midnight + 23 * h),
                task("Done", midnight + 12 * h, done = true),
                task(
                    "Tomorrow",
                    midnight + 30 * h,
                ),
            )
        val lectures = listOf(LectureView("l", LectureSource(Source.TUMLIVE, "L", durationSec = 5400), false))
        val (title, text) = Digest.text(day, events, tasks, lectures, courses, zone)!!
        assertEquals("Your day", title)
        assertEquals("2 sessions, first DS at 10:00. Due: Blatt 4. 1 to watch (1 h 30 min)", text)
    }

    @Test
    fun examsComeFirstAndEmptyDaysAreSkipped() {
        val (_, text) = Digest.text(day, listOf(session("x", midnight + 9 * h, EventKind.EXAM)), emptyList(), emptyList(), courses, zone)!!
        assertEquals("Exam: DS at 09:00. 1 session, first DS at 09:00", text)
        assertNull(Digest.text(day, emptyList(), emptyList(), emptyList(), courses, zone))
    }

    @Test
    fun plansTheNextMorningsAtTheSetTime() {
        val lectures = listOf(LectureView("l", LectureSource(Source.TUMLIVE, "L"), false))
        val r = Digest.reminders(midnight + 8 * h, 7 * 60 + 30, emptyList(), emptyList(), lectures, courses, zone)
        assertEquals(Digest.DAYS, r.size)
        assertEquals(midnight + 24 * h + 7 * h + 30 * 60_000L, r.first().at, "today's 7:30 has passed: tomorrow first")
        assertEquals("A free day", r.first().title)
    }

    @Test
    fun saysOnlyThePartsTheUserWants() {
        val events = listOf(session("x", midnight + 9 * h, EventKind.EXAM), session("b", midnight + 10 * h))
        val tasks = listOf(task("Blatt 4", midnight + 23 * h))
        val (_, text) = Digest.text(day, events, tasks, emptyList(), courses, zone, setOf(DigestPart.EXAMS, DigestPart.DUE))!!
        assertEquals("Exam: DS at 09:00. Due: Blatt 4", text)
        assertNull(Digest.text(day, emptyList(), tasks, emptyList(), courses, zone, setOf(DigestPart.SESSIONS)), "nothing left to say")
    }
}
