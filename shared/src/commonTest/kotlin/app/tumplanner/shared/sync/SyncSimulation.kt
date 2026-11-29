package app.tumplanner.shared.sync

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.random.Random

/** Network between one client and the server: drops requests, loses responses, duplicates pushes. */
private class FlakyApi(
    private val server: MemoryServer,
    private val rnd: Random,
    var online: Boolean = true,
    var faulty: Boolean = true,
) : SyncApi {
    override suspend fun push(request: PushRequest): PushResponse {
        fault()
        val res = server.push(request)
        if (faulty && rnd.nextInt(100) < DUP_PCT) server.push(request)
        if (faulty && rnd.nextInt(100) < LOST_RESPONSE_PCT) throw NetworkError("push response lost")
        return res
    }

    override suspend fun changes(
        since: Long,
        limit: Int,
    ): ChangesPage {
        fault()
        val page = server.changes(since, limit)
        if (faulty && rnd.nextInt(100) < LOST_RESPONSE_PCT) throw NetworkError("pull response lost")
        return page
    }

    private fun fault() {
        if (!online) throw NetworkError("offline")
        if (faulty && rnd.nextInt(100) < DROP_PCT) throw NetworkError("request dropped")
    }

    private companion object {
        const val DROP_PCT = 10
        const val DUP_PCT = 10
        const val LOST_RESPONSE_PCT = 10
    }
}

class NetworkError(
    msg: String,
) : Exception(msg)

private class SimClient(
    val id: Int,
    val skew: Long,
    val api: FlakyApi,
    val time: () -> Long,
) {
    val store = MemorySyncStore()
    private var mutationCounter = 0
    var engine = newEngine()
        private set

    private fun newEngine() = SyncEngine(store, api, "n$id", { time() + skew }, { "c$id-${mutationCounter++}" }, pageSize = 3)

    /** App killed and restarted: in-memory engine state is gone, the store survives. */
    fun restart() {
        engine = newEngine()
    }
}

/**
 * One deterministic random run. Clients with skewed clocks edit while offline, the network fails in every way
 * [FlakyApi] knows, connectors rewrite source data and apps restart mid-sync. After a reliable healing phase
 * the run checks convergence, no lost edit (against an order-independent oracle) and HLC causality.
 */
class SyncSimulation(
    seed: Int,
    trustArrivalOrder: Boolean = false,
) {
    private val rnd = Random(seed)
    private var now = START
    private val server = MemoryServer({ now }, trustArrivalOrder)
    private val clients =
        List(rnd.nextInt(MIN_CLIENTS, MAX_CLIENTS + 1)) {
            SimClient(it, rnd.nextLong(-SKEW, SKEW), FlakyApi(server, Random(rnd.nextInt()))) { now }
        }
    private val created = mutableListOf<Mutation>()
    private val violations = mutableListOf<String>()
    private var recordCounter = 0

    suspend fun run(): List<String> {
        repeat(rnd.nextInt(MIN_STEPS, MAX_STEPS)) {
            now += rnd.nextLong(1, MAX_TICK)
            val c = clients.random(rnd)
            when (rnd.nextInt(100)) {
                in 0..54 -> userOp(c)
                in 55..84 -> c.engine.sync()
                in 85..89 -> c.api.online = !c.api.online
                in 90..94 -> connectorOp()
                else -> c.restart()
            }
        }
        heal()
        check()
        return violations
    }

    private suspend fun userOp(c: SimClient) {
        val visible = c.store.records(COLLECTION).filter { !it.user.deleted }
        if (visible.isEmpty() || rnd.nextInt(100) < CREATE_PCT) {
            val id = "r${c.id}-${recordCounter++}"
            created += c.engine.edit(COLLECTION, id, Edit(set = mapOf("title" to JsonPrimitive("t$now"))))
            return
        }
        val r = visible.random(rnd)
        val before = r.user
        val m =
            when (rnd.nextInt(OPS)) {
                0 -> c.engine.edit(COLLECTION, r.id, Edit(set = mapOf("title" to JsonPrimitive("t$now"))))
                1 -> c.engine.edit(COLLECTION, r.id, Edit(set = mapOf("priority" to JsonPrimitive(rnd.nextInt(PRIORITIES)))))
                2 -> c.engine.edit(COLLECTION, r.id, Edit(set = mapOf("done" to JsonPrimitive(!isDone(before)))))
                3 -> c.engine.edit(COLLECTION, r.id, Edit(addTags = setOf(TAGS.random(rnd))))
                4 -> c.engine.edit(COLLECTION, r.id, Edit(removeTags = setOf(TAGS.random(rnd))))
                5 -> c.engine.delete(COLLECTION, r.id)
                else -> restoreSomething(c) ?: return
            }
        checkCausality(c, r.id, before, m.patch)
        created += m
    }

    private fun isDone(s: RecordState) =
        s.fields["done"]
            ?.value
            ?.jsonPrimitive
            ?.booleanOrNull == true

    private suspend fun restoreSomething(c: SimClient): Mutation? {
        val gone = c.store.records(COLLECTION).filter { it.user.deleted }
        if (gone.isEmpty()) return null
        return c.engine.delete(COLLECTION, gone.random(rnd).id, deleted = false)
    }

    private fun connectorOp() {
        val keys = server.records.keys.toList()
        if (keys.isEmpty()) return
        server.connectorWrite(keys.random(rnd), buildJsonObject { put("due", now) })
    }

    /** A new edit must be stamped later than every stamp the client has already seen for that field. */
    private fun checkCausality(
        c: SimClient,
        id: String,
        before: RecordState,
        patch: RecordState,
    ) {
        for ((field, reg) in patch.fields) {
            val old = before.fields[field] ?: continue
            if (reg.hlc <= old.hlc) violations += "causality: client ${c.id} record $id.$field ${reg.hlc} <= ${old.hlc}"
        }
    }

    private suspend fun heal() {
        clients.forEach {
            it.api.online = true
            it.api.faulty = false
        }
        repeat(2) {
            for (c in clients) {
                val res = c.engine.sync()
                if (res is SyncResult.Failed) violations += "client ${c.id} heal sync failed: ${res.error}"
            }
        }
    }

    private suspend fun check() {
        val oracle = mutableMapOf<RecordKey, RecordState>()
        created.filter { it.id !in server.rejected }.shuffled(rnd).forEach {
            oracle[it.key] = merge(oracle[it.key] ?: RecordState(), it.patch)
        }
        val actual = server.records.mapValues { it.value.user }
        if (actual != oracle) violations += "server != oracle (lost or misordered edit)"
        for (c in clients) {
            if (c.store.pendingCount() != 0) violations += "client ${c.id} outbox not drained"
            val view = c.store.records(COLLECTION).associateBy { it.key }
            if (view.mapValues { it.value.user } != actual) violations += "client ${c.id} user state diverged"
            if (view.mapValues { it.value.source } != server.records.mapValues { it.value.source }) {
                violations += "client ${c.id} source state diverged"
            }
        }
        if (server.applied.size + server.rejected.size != created.size) {
            violations += "applied ${server.applied.size} + rejected ${server.rejected.size} != created ${created.size}"
        }
    }

    private companion object {
        const val COLLECTION = "task"
        const val MIN_CLIENTS = 2
        const val MAX_CLIENTS = 4
        const val MIN_STEPS = 40
        const val MAX_STEPS = 160
        const val START = 1_000_000L
        const val MAX_TICK = 5L
        const val SKEW = 20_000L
        const val CREATE_PCT = 20
        const val OPS = 7
        const val PRIORITIES = 5
        val TAGS = listOf("a", "b", "c")
    }
}
