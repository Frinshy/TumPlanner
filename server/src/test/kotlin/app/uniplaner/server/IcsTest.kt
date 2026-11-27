package app.uniplaner.server

import app.uniplaner.shared.model.Collections
import app.uniplaner.shared.model.EventKind
import app.uniplaner.shared.model.EventSource
import app.uniplaner.shared.model.ModelJson
import app.uniplaner.shared.model.Prefs
import app.uniplaner.shared.model.Source
import app.uniplaner.shared.model.TaskSource
import app.uniplaner.shared.model.UserFields
import app.uniplaner.shared.sync.Hlc
import app.uniplaner.shared.sync.RecordState
import app.uniplaner.shared.sync.Reg
import app.uniplaner.shared.sync.SyncRecord
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IcsTest {
    private val now = 1_800_000_000_000L
    private val h = 3_600_000L

    private fun event(
        id: String,
        title: String,
        start: Long,
        kind: EventKind = EventKind.LECTURE,
        user: RecordState = RecordState(),
    ) = SyncRecord(
        Collections.EVENT,
        id,
        ModelJson
            .encodeToJsonElement(
                EventSource.serializer(),
                EventSource(Source.TUMONLINE, title, start, start + 2 * h, kind = kind, location = "MI HS 1, Garching"),
            ).jsonObject,
        user,
        1,
    )

    private fun reg(v: Any) =
        Reg(
            when (v) {
                is Boolean -> JsonPrimitive(v)
                is Number -> JsonPrimitive(v)
                else -> JsonPrimitive(v.toString())
            },
            Hlc(1, 0, "n"),
        )

    @Test
    fun visibleEventsAndOpenDeadlines() {
        val records =
            listOf(
                event("e1", "Diskrete Strukturen", now + h),
                event("e2", "Hidden one", now + 2 * h, user = RecordState(mapOf(UserFields.HIDDEN to reg(true)))),
                event("e3", "Series off", now + 3 * h, kind = EventKind.TUTORIAL),
                event("x1", "Klausur", now + 48 * h, kind = EventKind.EXAM),
                event("old", "Long ago", now - 90 * 24 * h),
                SyncRecord(
                    Collections.PREF,
                    Prefs.CALENDAR,
                    null,
                    RecordState(tagAdds = mapOf("a" to Prefs.SERIES + "TUMONLINE|Series off|TUTORIAL")),
                    1,
                ),
                SyncRecord(
                    Collections.TASK,
                    "t1",
                    ModelJson.encodeToJsonElement(TaskSource.serializer(), TaskSource(Source.MOODLE, "Blatt 4", now + 24 * h)).jsonObject,
                    RecordState(),
                    1,
                ),
                SyncRecord(
                    Collections.TASK,
                    "t2",
                    ModelJson.encodeToJsonElement(TaskSource.serializer(), TaskSource(Source.MOODLE, "Done one", now + 24 * h)).jsonObject,
                    RecordState(mapOf(UserFields.DONE to reg(true))),
                    1,
                ),
            )
        val ics = Ics.build(records, now)
        assertTrue(ics.startsWith("BEGIN:VCALENDAR\r\n"))
        assertTrue(ics.endsWith("END:VCALENDAR\r\n"))
        assertTrue("SUMMARY:Diskrete Strukturen" in ics)
        assertTrue("LOCATION:MI HS 1\\, Garching" in ics, "commas escaped")
        assertTrue("SUMMARY:Exam: Klausur" in ics)
        assertTrue("SUMMARY:Due: Blatt 4" in ics)
        assertFalse("Hidden one" in ics)
        assertFalse("Series off" in ics)
        assertFalse("Long ago" in ics)
        assertFalse("Done one" in ics)
        assertEquals(3, Regex("BEGIN:VEVENT").findAll(ics).count())
    }

    @Test
    fun descriptionLinksRoomsAndListsOpenTasks() {
        fun task(
            id: String,
            title: String,
            due: Long?,
            course: String?,
            user: RecordState = RecordState(),
        ) = SyncRecord(
            Collections.TASK,
            id,
            ModelJson.encodeToJsonElement(TaskSource.serializer(), TaskSource(Source.MOODLE, title, due, courseId = course)).jsonObject,
            user,
            1,
        )
        val records =
            listOf(
                SyncRecord(
                    Collections.EVENT,
                    "e1",
                    ModelJson
                        .encodeToJsonElement(
                            EventSource.serializer(),
                            EventSource(
                                Source.TUMONLINE,
                                "Analysis",
                                now + h,
                                now + 3 * h,
                                location = "MW 0001, Hörsaal (5510.EG.001)",
                                courseId = "c1",
                            ),
                        ).jsonObject,
                    RecordState(),
                    1,
                ),
                task("t1", "Blatt 5", now + 48 * h, "c1"),
                task("t2", "Read chapter 3", null, "c1"),
                task("t3", "Other course", now + 24 * h, "c2"),
                task("t4", "Done", now + 24 * h, "c1", RecordState(mapOf(UserFields.DONE to reg(true)))),
                task("t5", "Ancient", now - 30 * 24 * h, "c1"),
            )
        // Unfold and unescape the description to check its text.
        val ics = Ics.build(records, now).replace("\r\n ", "")
        val desc =
            ics
                .lines()
                .first { it.startsWith("DESCRIPTION:") && "Analysis" !in it && "Rooms" in it }
                .removePrefix("DESCRIPTION:")
                .replace("\\n", "\n")
                .replace("\\,", ",")
        assertTrue("MW 0001, Hörsaal: https://nav.tum.de/room/5510.EG.001" in desc, desc)
        assertTrue("Open tasks:\n• Blatt 5 (due " in desc, desc)
        assertTrue(desc.indexOf("Blatt 5") < desc.indexOf("• Read chapter 3"), "dated tasks first")
        assertFalse("Other course" in desc)
        assertFalse("Done" in desc)
        assertFalse("Ancient" in desc)
    }

    @Test
    fun longLinesFoldAt75Octets() {
        val ics = Ics.build(listOf(event("e", "Ä".repeat(80), now)), now)
        ics.split("\r\n").forEach { assertTrue(it.toByteArray().size <= 75, "too long: $it") }
        assertTrue(ics.contains("\r\n Ä"))
    }

    @Test
    fun textEscaping() {
        assertEquals("""a\;b\,c\\d\ne""", Ics.text("a;b,c\\d\ne"))
    }
}
