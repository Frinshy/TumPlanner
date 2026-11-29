package app.tumplanner.shared.model

import app.tumplanner.shared.sync.Hlc
import app.tumplanner.shared.sync.RecordState
import app.tumplanner.shared.sync.Reg
import app.tumplanner.shared.sync.SyncRecord
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BackupTest {
    private fun reg(v: JsonPrimitive) = Reg(v, Hlc(1, 0, "n"))

    @Test
    fun roundTripKeepsUserPartsOnly() {
        val records =
            listOf(
                SyncRecord(
                    Collections.TASK,
                    "user:1",
                    null,
                    RecordState(
                        mapOf(UserFields.TITLE to reg(JsonPrimitive("Lernen"))),
                        mapOf(
                            "a" to "x",
                        ),
                    ),
                    1,
                ),
                SyncRecord(
                    Collections.TASK,
                    "moodle:2",
                    JsonObject(emptyMap()),
                    RecordState(
                        mapOf(
                            UserFields.DONE to reg(JsonPrimitive(true)),
                        ),
                    ),
                    1,
                ),
                SyncRecord(Collections.TASK, "moodle:3", JsonObject(emptyMap()), RecordState(), 1),
                SyncRecord(Collections.TASK, "gone", null, RecordState(mapOf(RecordState.DELETED to reg(JsonPrimitive(true)))), 1),
                SyncRecord(Collections.CONNECTOR, "c", JsonObject(emptyMap()), RecordState(mapOf("x" to reg(JsonPrimitive(1)))), 1),
            )
        val file = Backup.decode(Backup.encode(records, 42))
        assertEquals(42, file.exportedAt)
        assertEquals(listOf("moodle:2", "user:1"), file.records.map { it.id })
        assertEquals(JsonPrimitive(true), file.records[0].fields[UserFields.DONE])
        assertEquals(listOf("x"), file.records[1].tags)
    }

    @Test
    fun rejectsOtherFilesAndNewerVersions() {
        assertFailsWith<IllegalArgumentException> { Backup.decode("{\"hello\":1}") }
        assertFailsWith<IllegalArgumentException> { Backup.decode("not json") }
        assertFailsWith<IllegalArgumentException> { Backup.decode("{\"version\":99,\"exportedAt\":0,\"records\":[]}") }
    }
}
