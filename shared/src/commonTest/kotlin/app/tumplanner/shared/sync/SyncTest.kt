package app.tumplanner.shared.sync

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SyncTest {
    @Test
    fun clientsAndServerConvergeUnderFaults() =
        runTest {
            val failures = (1..RUNS).mapNotNull { seed -> SyncSimulation(seed).run().takeIf { it.isNotEmpty() }?.let { seed to it } }
            assertEquals(emptyList(), failures.take(3), "${failures.size} of $RUNS runs failed")
        }

    @Test
    fun harnessCatchesArrivalOrderBug() =
        runTest {
            val failed = (1..CONTROL_RUNS).count { SyncSimulation(it, trustArrivalOrder = true).run().isNotEmpty() }
            assertTrue(failed > 0, "negative control never failed: the harness cannot detect lost or misordered edits")
        }

    @Test
    fun mergeIsCommutativeOnTies() {
        val h = Hlc(1, 0, "a")
        val x = RecordState(mapOf("f" to Reg(JsonPrimitive("x"), h)))
        val y = RecordState(mapOf("f" to Reg(JsonPrimitive("y"), h)))
        assertEquals(merge(x, y), merge(y, x))
    }

    @Test
    fun deleteBeatsConcurrentEditAndRestoreWorks() {
        val edit = RecordState(mapOf("title" to Reg(JsonPrimitive("new"), Hlc(5, 0, "a"))))
        val del = RecordState.deletion(Hlc(3, 0, "b"))
        assertTrue(merge(edit, del).deleted)
        assertTrue(!merge(merge(edit, del), RecordState.deletion(Hlc(6, 0, "b"), deleted = false)).deleted)
    }

    @Test
    fun jsonNullFieldSurvivesTheWire() {
        val m = Mutation("m", "task", "r", RecordState(mapOf("courseId" to Reg(kotlinx.serialization.json.JsonNull, Hlc(1, 0, "a")))))
        val json = app.tumplanner.shared.model.ModelJson
        val back = json.decodeFromString(Mutation.serializer(), json.encodeToString(Mutation.serializer(), m))
        assertEquals(m, back)
    }

    @Test
    fun farFutureClockIsRejected() {
        val m = Mutation("m", "task", "r", RecordState.deletion(Hlc(SyncLimits.MAX_FUTURE_MS + 10, 0, "a")))
        assertEquals("clock too far ahead", SyncLimits.problem(m, serverNow = 0))
    }

    private companion object {
        const val RUNS = 3_000
        const val CONTROL_RUNS = 500
    }
}
