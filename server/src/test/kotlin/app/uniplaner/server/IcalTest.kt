package app.uniplaner.server

import app.uniplaner.server.connectors.Ical
import app.uniplaner.server.connectors.MoodleIcalConnector
import app.uniplaner.server.connectors.TumOnlineIcalConnector
import app.uniplaner.server.connectors.checkUrl
import app.uniplaner.shared.model.Collections
import app.uniplaner.shared.model.EventKind
import app.uniplaner.shared.model.EventSource
import app.uniplaner.shared.model.ModelJson
import app.uniplaner.shared.model.TaskSource
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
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
