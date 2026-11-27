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
