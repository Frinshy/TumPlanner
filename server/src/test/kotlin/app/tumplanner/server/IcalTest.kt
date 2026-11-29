package app.tumplanner.server

import app.tumplanner.server.connectors.ArtemisConnector
import app.tumplanner.server.connectors.Ical
import app.tumplanner.server.connectors.MoodleIcalConnector
import app.tumplanner.server.connectors.NeedsReauth
import app.tumplanner.server.connectors.TumOnlineIcalConnector
import app.tumplanner.server.connectors.checkUrl
import app.tumplanner.shared.model.Collections
import app.tumplanner.shared.model.EventKind
import app.tumplanner.shared.model.EventSource
import app.tumplanner.shared.model.ModelJson
import app.tumplanner.shared.model.TaskSource
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.runBlocking
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IcalTest {
    private val http = HttpClient(MockEngine { respond("") })

    @Test
    fun parsesFoldingEscapesZonesAndAllDay() {
        val text =
            """
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            UID:1@x
            SUMMARY:Hausaufgabe 3\, Teil A is
              due
            DTSTART;TZID=Europe/Berlin:20261124T100000
            DTEND;TZID=Europe/Berlin:20261124T120000
            CATEGORIES:IN0001
            END:VEVENT
            BEGIN:VEVENT
            UID:2@x
            SUMMARY:Feiertag
            DTSTART;VALUE=DATE:20261225
            END:VEVENT
            BEGIN:VEVENT
            UID:3@x
            SUMMARY:UTC
            DTSTART:20261124T090000Z
            END:VEVENT
            END:VCALENDAR
            """.trimIndent().replace("\n", "\r\n")
        val (a, b, c) = Ical.parse(text)
        assertEquals("Hausaufgabe 3, Teil A is due", a.summary)
        assertEquals(ZonedDateTime.parse("2026-11-24T10:00+01:00[Europe/Berlin]").toInstant().toEpochMilli(), a.start)
        assertEquals(listOf("IN0001"), a.categories)
        assertTrue(b.allDay)
        assertEquals(24L * 3600 * 1000, b.end - b.start)
        assertEquals(ZonedDateTime.parse("2026-11-24T09:00Z").toInstant().toEpochMilli(), c.start)
    }

    @Test
    fun moodleEventsBecomeTasks() {
        val events =
            Ical.parse(
                "BEGIN:VEVENT\nUID:9@moodle\nSUMMARY:Blatt 4 ist fällig\nDTSTART:20261201T225900Z\nCATEGORIES:EIDI\nEND:VEVENT",
            )
        val task =
            MoodleIcalConnector(http)
                .map(events)
                .collections
                .getValue(Collections.TASK)
                .getValue("moodle:9@moodle")
        val s = ModelJson.decodeFromJsonElement(TaskSource.serializer(), task)
        assertEquals("Blatt 4 ist fällig", s.title)
        assertEquals("EIDI", s.courseName)
        assertNotNull(s.due)
    }

    @Test
    fun tumOnlineMergesRoomCopiesAndReadsType() {
        val ev = { uid: String, room: String ->
            "BEGIN:VEVENT\nUID:$uid\nSUMMARY:Einführung in die Informatik VO\nLOCATION:$room\n" +
                "DTSTART:20261124T080000Z\nDTEND:20261124T100000Z\nEND:VEVENT\n"
        }
        val out =
            TumOnlineIcalConnector(
                http,
            ).map(Ical.parse(ev("b", "MI HS 1") + ev("a", "MI HS 2"))).collections.getValue(Collections.EVENT)
        assertEquals(1, out.size)
        val s = ModelJson.decodeFromJsonElement(EventSource.serializer(), out.getValue("tumonline:a"))
        assertEquals("Einführung in die Informatik", s.title)
        assertEquals(EventKind.LECTURE, s.kind)
        assertEquals("MI HS 2 · MI HS 1", s.location)
    }

    @Test
    fun artemisCalendarGivesDeadlinesExamsAndTutorials() {
        // Shaped like Artemis' CalendarSubscriptionService output (ls1intum/Artemis develop, 2026-11-24).
        val ev = { uid: String, summary: String ->
            "BEGIN:VEVENT\nUID:urn:uuid:$uid\nSUMMARY:$summary\nDTSTART:20261201T225900Z\nDTEND:20261201T225900Z\nEND:VEVENT\n"
        }
        val out =
            ArtemisConnector(http).map(
                "512",
                Ical.parse(
                    ev("1", "pgdp2526 Exercise | Due: W01H01 Hello") +
                        ev("2", "pgdp2526 Exercise | Release: W01H01 Hello") +
                        ev("3", "pgdp2526 Aufgabe | Abgabefrist: Quiz 1") +
                        ev("4", "pgdp2526 Exam | Endterm") +
                        ev("5", "pgdp2526 Exam | Review Start: Endterm") +
                        ev("6", "pgdp2526 Tutorial | Tutor group 3") +
                        ev("7", "pgdp2526 Lecture | Woche 1"),
                ),
            )
        val tasks = out.getValue(Collections.TASK).mapValues { ModelJson.decodeFromJsonElement(TaskSource.serializer(), it.value) }
        assertEquals(setOf("artemis:urn:uuid:1", "artemis:urn:uuid:3"), tasks.keys)
        val hello = tasks.getValue("artemis:urn:uuid:1")
        assertEquals("W01H01 Hello", hello.title)
        assertEquals("pgdp2526", hello.courseName)
        assertEquals("https://artemis.tum.de/courses/512/exercises", hello.url)
        assertEquals("Quiz 1", tasks.getValue("artemis:urn:uuid:3").title)
        val events = out.getValue(Collections.EVENT).mapValues { ModelJson.decodeFromJsonElement(EventSource.serializer(), it.value) }
        assertEquals(setOf("artemis:urn:uuid:4", "artemis:urn:uuid:6"), events.keys, "lectures come from TUMonline")
        assertEquals(EventKind.EXAM, events.getValue("artemis:urn:uuid:4").kind)
        assertEquals(EventKind.TUTORIAL, events.getValue("artemis:urn:uuid:6").kind)
    }

    @Test
    fun artemisAcceptsOnlyCourseCalendarLinks() {
        val ar = ArtemisConnector(http)
        val a = "https://artemis.tum.de/api/calendar/courses/512/calendar-events-ics?token=abc&filterOptions=EXERCISES&language=ENGLISH"
        val b = "https://artemis.tum.de/api/calendar/courses/7/calendar-events-ics?token=abc"
        assertNull(ar.validate("$a\n\n $b "))
        assertEquals("$a\n$b", ar.normalize(" $a\n$b\n$a"))
        assertNotNull(ar.validate("https://artemis.tum.de/api/calendar/courses/x/calendar-events-ics?token=abc"))
        assertNotNull(ar.validate("https://evil.com/api/calendar/courses/7/calendar-events-ics"))
        assertNotNull(ar.validate(""))
        // A session cookie stored by an older version asks for the links instead of being used.
        assertFailsWith<NeedsReauth> { runBlocking { ar.sync("aGVhZGVy.cGF5bG9hZA.c2ln") } }
    }

    @Test
    fun artemisLinksBelongToTheirCourse() {
        val ar = ArtemisConnector(http)
        val a = "https://artemis.tum.de/api/calendar/courses/512/calendar-events-ics?token=abc"
        val b = "https://artemis.tum.de/api/calendar/courses/7/calendar-events-ics?token=def"
        // An old cookie secret is dropped; a link moves to the course it was set on last; a course keeps one link.
        val one = ar.withCourse("aGVhZGVy.cGF5bG9hZA.c2ln", "course:IN0015", b)
        val two = ar.withCourse(ar.withCourse(one, "course:IN0004", b), "course:IN0015", a)
        assertEquals("course:IN0004 $b\ncourse:IN0015 $a", two)
        assertNull(ar.validate(two))
        assertEquals(
            mapOf("course:IN0004" to "https://artemis.tum.de/courses/7", "course:IN0015" to "https://artemis.tum.de/courses/512"),
            ar.courses(two),
        )
        assertEquals("course:IN0015 $a", ar.withCourse(two, "course:IN0004", null))
        assertEquals("", ar.withCourse("course:IN0004 $b", "course:IN0004", null))
        val ev = "BEGIN:VEVENT\nUID:1\nSUMMARY:pgdp Exercise | Due: H1\nDTSTART:20261201T225900Z\nEND:VEVENT\n"
        val task =
            ar
                .map("512", Ical.parse(ev), "course:IN0015")
                .getValue(Collections.TASK)
                .values
                .single()
        assertEquals("course:IN0015", ModelJson.decodeFromJsonElement(TaskSource.serializer(), task).courseId)
    }

    @Test
    fun onlyAllowedHostsAreFetched() {
        assertNull(
            checkUrl("https://www.moodle.tum.de/calendar/export_execute.php?x=1", "www.moodle.tum.de", "/calendar/export_execute.php"),
        )
        assertNotNull(checkUrl("http://www.moodle.tum.de/calendar/export_execute.php", "www.moodle.tum.de", "/calendar/"))
        assertNotNull(checkUrl("https://169.254.169.254/calendar/export_execute.php", "www.moodle.tum.de", "/calendar/"))
        assertNotNull(checkUrl("https://www.moodle.tum.de.evil.com/calendar/", "www.moodle.tum.de", "/calendar/"))
    }

    @Test
    fun secretBoxRoundTripAndBinding() {
        val box = SecretBox("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
        val sealed = box.seal("token", "u1/MOODLE")
        assertEquals("token", box.open(sealed, "u1/MOODLE"))
        assertTrue(runCatching { box.open(sealed, "u2/MOODLE") }.isFailure)
    }

    @Test
    fun dotEnvSkipsCommentsAndJunkAndUnquotes() {
        val env = Config.parseDotEnv("# c\nA=1\nB = \"two words\"\nnot a setting: x\nC='3'\n\nD=")
        assertEquals(mapOf("A" to "1", "B" to "two words", "C" to "3", "D" to ""), env)
    }
}
