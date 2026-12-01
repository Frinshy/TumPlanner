package app.tumplanner

import app.tumplanner.data.WidgetFeed
import app.tumplanner.shared.model.CourseView
import app.tumplanner.shared.model.EventKind
import app.tumplanner.shared.model.EventSource
import app.tumplanner.shared.model.EventView
import app.tumplanner.shared.model.LectureSource
import app.tumplanner.shared.model.LectureView
import app.tumplanner.shared.model.Source
import app.tumplanner.shared.model.TaskView
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.backlog
import app.tumplanner.ui.catchUpPace
import app.tumplanner.ui.recordingsFor
import app.tumplanner.ui.today.countdown
import app.tumplanner.ui.today.daysUntil
import app.tumplanner.ui.today.upcomingExams
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DerivedTest {
    private val day = 24 * 3_600_000L

    /** Noon today, so whole-day offsets stay on the intended calendar day. */
    private val now = Fmt.at(Fmt.today(), 12 * 60)

    private fun event(
        id: String,
        start: Long,
        kind: EventKind,
        hidden: Boolean = false,
    ) = EventView(id, EventSource(Source.TUMONLINE, "E $id", start, start + 3_600_000L, kind = kind), hidden, courseId = "c1")

    private fun task(
        id: String,
        due: Long?,
        done: Boolean = false,
    ) = TaskView(id, "T $id", due, "c1", false, null, Source.USER, null, done, 0, null, emptySet())

    @Test
    fun sessionsFindTheirPlayableRecordingOfTheSameCourse() {
        val held = event("held", now - day, EventKind.LECTURE)
        val other = event("other", now - 2 * day, EventKind.LECTURE)
        val none = event("none", now - 3 * day, EventKind.LECTURE)

        fun rec(
            id: String,
            start: Long,
            course: String = "c1",
            url: String? = "https://live.rbg.tum.de/w/ds/$id",
        ) = LectureView(id, LectureSource(Source.TUMLIVE, id, start = start, courseId = course, url = url), false, course)
        val lectures =
            listOf(
                // Started a few minutes late: still this session.
                rec("1", held.source.start + 5 * 60_000L),
                // Same slot, but another course.
                rec("2", other.source.start, course = "c2"),
                // Right course, but no stream to play.
                rec("3", none.source.start, url = null),
            )
        val found = lectures.recordingsFor(listOf(held, other, none))
        assertEquals(mapOf("held" to "1"), found.mapValues { it.value.id })
    }

    @Test
    fun widgetFeedRoundTripsUpcomingSessionsAndOpenDeadlines() {
        val events =
            listOf(
                event("past", now - day, EventKind.LECTURE),
                event("soon", now + 3_600_000L, EventKind.LECTURE),
                event("hidden", now + 2 * 3_600_000L, EventKind.LECTURE, hidden = true),
                event("far", now + 30 * day, EventKind.LECTURE),
            )
        val tasks = listOf(task("open", now + day), task("done", now + day, done = true), task("undated", null))
        val courses = listOf(CourseView("c1", "Diskrete Strukturen", "IN0015", null, false, short = "DS"))
        val feed = WidgetFeed.decode(WidgetFeed.encode(events, tasks, courses, now))!!
        assertEquals(listOf("E soon"), feed.sessions.map { it.title })
        assertEquals("DS", feed.sessions.single().course)
        assertEquals(listOf("T open"), feed.deadlines.map { it.title })
        assertEquals("soon", feed.sessions.single().id)
        assertEquals("open", feed.deadlines.single().id)
        assertNull(WidgetFeed.decode("not json"))
        assertNull(WidgetFeed.decode(null))
    }

    @Test
    fun widgetFeedCarriesExamsAndTheRecordingBacklog() {
        val events =
            listOf(
                event("lecture", now + day, EventKind.LECTURE),
                event("exam", now + 20 * day, EventKind.EXAM),
                event("too far", now + 90 * day, EventKind.EXAM),
            )

        fun rec(
            id: String,
            watched: Boolean,
        ) = LectureView(id, LectureSource(Source.TUMLIVE, "L $id", start = now - day, durationSec = 5400), watched)
        val lectures = listOf(rec("1", false), rec("2", true), rec("3", false))
        val feed = WidgetFeed.decode(WidgetFeed.encode(events, emptyList(), emptyList(), now, lectures))!!
        assertEquals(listOf("exam"), feed.exams.map { it.id })
        assertEquals(EventKind.EXAM, feed.exams.single().kind)
        assertEquals(2, feed.backlogCount)
        assertEquals(180, feed.backlogMin)
        assertEquals(listOf("L 1", "L 3"), feed.backlog.map { it.title })
        // A feed written by an older version still reads, with nothing in the new parts.
        val old = WidgetFeed.decode("""{"sessions":[],"deadlines":[{"title":"T","due":1}]}""")!!
        assertEquals(null, old.deadlines.single().id)
        assertEquals(0, old.backlogCount)
    }

    @Test
    fun examsAreVisibleUpcomingOnesWithinTheHorizonSoonestFirst() {
        val events =
            listOf(
                event("later", now + 20 * day, EventKind.EXAM),
                event("sooner", now + 3 * day, EventKind.EXAM),
                event("lecture", now + day, EventKind.LECTURE),
                event("hidden", now + 2 * day, EventKind.EXAM, hidden = true),
                event("past", now - 2 * day, EventKind.EXAM),
                event("beyond", now + 90 * day, EventKind.EXAM),
            )
        assertEquals(listOf("sooner", "later"), events.upcomingExams(now).map { it.id })
        assertEquals(3, daysUntil(now, now + 3 * day))
        assertEquals("Today", countdown(0))
        assertEquals("Tomorrow", countdown(1))
        assertEquals("In 12 days", countdown(12))
    }

    @Test
    fun catchUpPaceClearsTheBacklogWithinAWeek() {
        val today = LocalDate(2026, 11, 23)

        fun backlog(n: Int) = List(n) { LectureView("l$it", LectureSource(Source.TUMLIVE, "L$it"), watched = false) }
        assertNull(emptyList<LectureView>().catchUpPace(today))
        assertEquals("1 a day: caught up today", backlog(1).catchUpPace(today))
        assertEquals("1 a day: caught up by tomorrow", backlog(2).catchUpPace(today))
        // 10 at 2 a day takes 5 days: today to Friday.
        assertEquals("2 a day: caught up by ${Fmt.day(today.plus(4, DateTimeUnit.DAY))}", backlog(10).catchUpPace(today))
    }
}
