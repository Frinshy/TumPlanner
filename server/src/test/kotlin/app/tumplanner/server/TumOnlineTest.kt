package app.tumplanner.server

import app.tumplanner.server.connectors.NeedsReauth
import app.tumplanner.server.connectors.Pending
import app.tumplanner.server.connectors.TumOnlineConnector
import app.tumplanner.shared.model.Collections
import app.tumplanner.shared.model.CourseSource
import app.tumplanner.shared.model.EventKind
import app.tumplanner.shared.model.EventSource
import app.tumplanner.shared.model.ModelJson
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TumOnlineTest {
    private fun event(
        nr: Int,
        title: String,
        start: String,
        room: String,
        description: String = "fix; Abhaltung; ",
        lv: Int = 950975968,
    ) = """
        <event><nr>$nr</nr><status>FT</status><url>https://campus.tum.de/tumonline/lv.detail?cLvNr=$lv</url>
        <title>$title</title><description>$description</description>
        <dtstart>$start</dtstart><dtend>${start.take(DATE_LEN)}19:00:00</dtend>
        <location>$room</location></event>
        """

    private fun connector(reply: (String) -> String) =
        TumOnlineConnector(HttpClient(MockEngine { req -> respond(reply(req.url.toString())) }))

    @Test
    fun mergesRoomCopiesPrefersRealRoomAndReadsTitles() {
        val xml =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?><events>" +
                event(
                    2,
                    "Einführung in die Informatik und das Programmieren (CIT123001) VO",
                    "2026-10-26 17:00:00",
                    "101, Hörsaal 1, \"Interims I\" (5620.01.101)",
                    "fix; Abhaltung; Videoübertragung aus MW 0001",
                ) +
                event(
                    1,
                    "Einführung in die Informatik und das Programmieren (CIT123001) VO",
                    "2026-10-26 17:00:00",
                    "MW 0001, Hörsaal (5510.EG.001)",
                ) +
                event(
                    3,
                    "Diskrete Strukturen FA",
                    "2027-02-15 17:00:00",
                    "0980, Audimax (0509.EG.980)",
                    "fix; Prüfungstermin; ",
                    lv = 950952520,
                ) +
                event(
                    4,
                    "Diskrete Strukturen FA",
                    "2027-02-15 17:00:00",
                    "1200, Carl-von-Linde-Hörsaal (0502.01.200)",
                    "fix; Prüfungstermin; ",
                    lv = 950952520,
                ) +
                "</events>"
        val all = connector { "" }.map(TumOnlineConnector.parseXml(xml)).collections
        val out = all.getValue(Collections.EVENT)
        assertEquals(2, out.size)
        val course =
            ModelJson.decodeFromJsonElement(
                CourseSource.serializer(),
                all.getValue(Collections.COURSE).getValue("course:CIT123001"),
            )
        assertEquals("Einführung in die Informatik und das Programmieren", course.title)
        assertEquals(1, all.getValue(Collections.COURSE).size, "exams carry no module code, so they add no course")
        val lecture =
            out.values
                .map {
                    ModelJson.decodeFromJsonElement(
                        EventSource.serializer(),
                        it,
                    )
                }.single { it.kind == EventKind.LECTURE }
        assertEquals("Einführung in die Informatik und das Programmieren", lecture.title)
        assertEquals("CIT123001", lecture.courseCode)
        assertEquals(listOf("5510.EG.001", "5620.01.101"), lecture.roomCodes, "the real room first, the video room second")
        assertEquals("Videoübertragung aus MW 0001", lecture.description)
        val exam = out.values.map { ModelJson.decodeFromJsonElement(EventSource.serializer(), it) }.single { it.kind == EventKind.EXAM }
        assertEquals(2, exam.roomCodes.size)
        assertTrue(out.keys.all { it.startsWith("tumonline:95") })
    }

    @Test
    fun titleParsing() {
        val ue = TumOnlineConnector.parseTitle("Übungen zu Diskrete Strukturen (IN0015) - 5 (Fr) UE")
        assertEquals(EventKind.TUTORIAL, ue.kind)
        assertEquals("Übungen zu Diskrete Strukturen", ue.title)
        assertEquals("Diskrete Strukturen", ue.courseName)
        assertEquals("IN0015", ue.code)
        val groups = TumOnlineConnector.parseTitle("Übungen zu Einführung in die Rechnerarchitektur - Gruppen Mo, Di, Mi (IN0004) UE")
        assertEquals("Einführung in die Rechnerarchitektur", groups.courseName)
        assertEquals("IN0004", groups.code)
        val exam = TumOnlineConnector.parseTitle("Klausur - Einführung in die Informatik und das Programmieren FA", exam = true)
        assertEquals(EventKind.EXAM, exam.kind)
        assertEquals("Einführung in die Informatik und das Programmieren", exam.courseName)
        assertNull(exam.code)
    }

    @Test
    fun errorsMapToConnectorStates(): Unit =
        runBlocking {
            val token = FAKE_TOKEN

            fun err(msg: String) = "<?xml version=\"1.0\"?><error><message>$msg</message></error>"
            assertFailsWith<Pending> { connector { err("Token ist nicht bestätigt!") }.sync(token) }
            assertFailsWith<NeedsReauth> { connector { err("Token ist ungültig!") }.sync(token) }
            assertFailsWith<NeedsReauth> { connector { err("Keine Rechte für Funktion kalender") }.sync(token) }
            assertFailsWith<IllegalStateException> { connector { err("Kalenderabruf temporär nicht möglich!") }.sync(token) }
            assertFailsWith<Exception> {
                connector { "<!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><events>&e;</events>" }.sync(
                    token,
                )
            }
        }

    @Test
    fun requestsTokenAndValidatesSecrets(): Unit =
        runBlocking {
            var url = ""
            val c =
                connector {
                    url = it
                    "<?xml version=\"1.0\"?><token>$FAKE_TOKEN</token>"
                }
            assertEquals(FAKE_TOKEN, c.requestToken("ab12cde", "TumPlanner"))
            assertTrue("wbservicesbasic.requestToken" in url && "pUsername=ab12cde" in url)
            assertNull(c.validate(FAKE_TOKEN))
            assertNull(c.validate("https://campus.tum.de/tumonline/ical?x"))
            assertTrue(c.validate("hello") != null)
            assertTrue(c.validate("https://evil.example/tumonline") != null)
        }

    /** Runs on the real export from the Phase 0 spike when it exists locally (gitignored, personal data). */
    @Test
    fun realCalendarFixtureIfPresent() {
        val f =
            generateSequence(Path.of("").toAbsolutePath()) { it.parent }
                .map { it.resolve("fixtures-raw/tumonline/kalender.xml") }
                .firstOrNull { Files.isRegularFile(it) } ?: return
        val raw = TumOnlineConnector.parseXml(Files.readString(f))
        val out = connector { "" }.map(raw).collections.getValue(Collections.EVENT)
        val events = out.values.map { ModelJson.decodeFromJsonElement(EventSource.serializer(), it) }
        println(
            "real fixture: ${events.size} events from ${raw.getElementsByTagName("event").length} rows; " +
                events.groupingBy { it.kind }.eachCount(),
        )
        events.groupBy { it.courseName }.forEach { (name, list) ->
            println("  $name ${list.mapNotNull { it.courseCode }.distinct()} ${list.size}")
        }
        assertTrue(events.isNotEmpty())
        assertTrue(events.none { it.kind == EventKind.OTHER }, "every real event should get a kind")
    }

    private companion object {
        const val DATE_LEN = 11

        /** Obviously fake, built at runtime so secret scanners don't mistake it for a real token. */
        val FAKE_TOKEN = "AB".repeat(16)
    }
}
