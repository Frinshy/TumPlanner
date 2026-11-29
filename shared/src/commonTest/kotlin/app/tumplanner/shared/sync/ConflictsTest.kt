package app.tumplanner.shared.sync

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ConflictsTest {
    private val key = RecordKey("task", "t1")

    private class Device(
        name: String,
        server: MemoryServer,
        var time: Long,
    ) {
        private var n = 0
        val store = MemorySyncStore()
        val engine =
            SyncEngine(
                store,
                object : SyncApi {
                    override suspend fun push(request: PushRequest) = server.push(request)

                    override suspend fun changes(
                        since: Long,
                        limit: Int,
                    ) = server.changes(since, limit)
                },
                name,
                { time },
                { "$name-${n++}" },
            )

        suspend fun notes(text: String) = engine.edit("task", "t1", Edit(set = mapOf(NOTES to JsonPrimitive(text))))
    }

    private suspend fun Device.view() = store.record(key)!!.user

    private fun RecordState.notes() = fields[NOTES]?.value?.jsonPrimitive?.contentOrNull

    @Test
    fun concurrentNotesKeepTheOlderTextAsCopy() =
        runTest {
            val server = MemoryServer({ 10_000 }, textFields = setOf(NOTES))
            val a = Device("a", server, 1_000)
            val b = Device("b", server, 1_000)
            a.notes("base")
            a.engine.sync()
            b.engine.sync()
            // Both edit offline from the same base.
            a.time = 2_000
            a.notes("from a")
            b.time = 3_000
            b.notes("from b")
            a.engine.sync()
            b.engine.sync()
            a.engine.sync()
            for (d in listOf(a, b)) {
                assertEquals("from b", d.view().notes())
                assertEquals(listOf("from a"), Conflicts.copies(d.view(), NOTES).map { it.text })
            }
        }

    @Test
    fun sequentialEditsMakeNoCopy() =
        runTest {
            val server = MemoryServer({ 10_000 }, textFields = setOf(NOTES))
            val a = Device("a", server, 1_000)
            val b = Device("b", server, 1_000)
            a.notes("one")
            a.engine.sync()
            b.engine.sync()
            b.time = 2_000
            b.notes("two")
            // Offline follow-up edits on one device build on each other.
            b.time = 3_000
            b.notes("three")
            b.engine.sync()
            a.engine.sync()
            assertEquals("three", a.view().notes())
            assertTrue(Conflicts.copies(a.view(), NOTES).isEmpty())
        }

    @Test
    fun followUpEditOfALosingDeviceSupersedesItsOwnCopy() {
        val cur = Reg(JsonPrimitive("server"), Hlc(5, 0, "a"))
        val before = RecordState(mapOf(NOTES to cur))
        // b wrote at 3 against an older base, so its text became a copy.
        val first =
            Mutation(
                "m1",
                "task",
                "t1",
                RecordState(mapOf(NOTES to Reg(JsonPrimitive("b1"), Hlc(3, 0, "b")))),
                mapOf(
                    NOTES to Hlc(1, 0, "a"),
                ),
            )
        val afterFirst = merge(before, Conflicts.patch(before, first, setOf(NOTES)))
        assertEquals(listOf("b1"), Conflicts.copies(afterFirst, NOTES).map { it.text })
        // b edits again on top of its own b1 (still its local view), after seeing nothing else.
        val second =
            Mutation(
                "m2",
                "task",
                "t1",
                RecordState(mapOf(NOTES to Reg(JsonPrimitive("b2"), Hlc(7, 0, "b")))),
                mapOf(
                    NOTES to Hlc(3, 0, "b"),
                ),
            )
        val afterSecond = merge(afterFirst, Conflicts.patch(afterFirst, second, setOf(NOTES)))
        assertEquals("b2", afterSecond.notes())
        assertEquals(listOf("server"), Conflicts.copies(afterSecond, NOTES).map { it.text })
    }

    @Test
    fun resolvedCopyStaysResolved() {
        val copy = Conflicts.field(NOTES, Hlc(3, 0, "b"))
        val state = RecordState(mapOf(NOTES to Reg(JsonPrimitive("x"), Hlc(5, 0, "a")), copy to Reg(JsonPrimitive("b1"), Hlc(3, 0, "b"))))
        val resolved = merge(state, RecordState(mapOf(copy to Reg(JsonNull, Hlc(9, 0, "a")))))
        assertTrue(Conflicts.copies(resolved, NOTES).isEmpty())
        assertTrue(SyncLimits.problem(Mutation("m", "task", "t1", RecordState(mapOf(copy to Reg(JsonNull, Hlc(9, 0, "a"))))), 10) == null)
    }

    private companion object {
        const val NOTES = "notes"
    }
}
