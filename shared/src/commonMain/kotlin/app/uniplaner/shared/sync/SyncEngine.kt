package app.uniplaner.shared.sync

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonElement

/** Local persistence for the client side of sync. Implementations must make each call atomic. */
interface SyncStore {
    suspend fun cursor(): Long

    suspend fun clock(): Hlc?

    suspend fun saveClock(hlc: Hlc)

    /** Saves [m] in the outbox. The change must be visible in [records] right away. */
    suspend fun enqueue(m: Mutation)

    /** Oldest first. */
    suspend fun pending(limit: Int): List<Mutation>

    suspend fun pendingCount(): Int

    suspend fun remove(ids: Collection<String>)

    /** Merges the page into the confirmed records and advances the cursor, in one transaction. */
    suspend fun apply(page: ChangesPage)

    /** Confirmed server state with pending outbox patches merged on top: what the UI shows. */
    suspend fun records(collection: String): List<SyncRecord>

    suspend fun record(key: RecordKey): SyncRecord?
}

/** Network side. Throws on any transport or HTTP failure; the engine retries on the next sync. */
interface SyncApi {
    suspend fun push(request: PushRequest): PushResponse

    suspend fun changes(
        since: Long,
        limit: Int,
    ): ChangesPage
}

/** A user edit before it is stamped. */
data class Edit(
    val set: Map<String, JsonElement> = emptyMap(),
    val addTags: Set<String> = emptySet(),
    val removeTags: Set<String> = emptySet(),
    /** Stamps the editor started from, when it differs from the current one (text edited while a sync came in). */
    val bases: Map<String, Hlc> = emptyMap(),
)

sealed interface SyncResult {
    data class Ok(
        val pushed: Int,
        val pulled: Int,
    ) : SyncResult

    data class Failed(
        val error: Throwable,
    ) : SyncResult
}

/**
 * Client sync cycle: push the outbox in order, then pull changes until caught up.
 * Every step is safe to interrupt: mutations stay in the outbox until acked, and a page is applied atomically.
 */
class SyncEngine(
    private val store: SyncStore,
    private val api: SyncApi,
    private val node: String,
    private val now: () -> Long,
    private val newId: () -> String,
    private val pageSize: Int = DEFAULT_PAGE,
) {
    private val lock = Mutex()
    private var clock: HlcClock? = null

    private suspend fun clock(): HlcClock = clock ?: HlcClock(node, now, store.clock()).also { clock = it }

    suspend fun edit(
        collection: String,
        recordId: String,
        edit: Edit,
    ): Mutation =
        lock.withLock {
            val c = clock()
            val hlc = c.tick()
            val current = store.record(RecordKey(collection, recordId))?.user ?: RecordState()
            val mutationId = newId()
            val removes = edit.removeTags.flatMap { current.tagAddIds(it) }.toSet()
            val adds =
                edit.addTags
                    .filter { it !in current.tags() }
                    .withIndex()
                    .associate { "$mutationId.${it.index}" to it.value }
            val patch =
                RecordState(
                    fields = edit.set.mapValues { Reg(it.value, hlc) },
                    tagAdds = adds,
                    tagRemoves = removes,
                )
            val bases =
                edit.set.keys
                    .mapNotNull { k -> current.fields[k]?.let { k to it.hlc } }
                    .toMap() + edit.bases
            val m = Mutation(mutationId, collection, recordId, patch, bases)
            store.enqueue(m)
            store.saveClock(c.last)
            m
        }

    suspend fun delete(
        collection: String,
        recordId: String,
        deleted: Boolean = true,
    ): Mutation =
        lock.withLock {
            val c = clock()
            val m = Mutation(newId(), collection, recordId, RecordState.deletion(c.tick(), deleted))
            store.enqueue(m)
            store.saveClock(c.last)
            m
        }

    suspend fun sync(): SyncResult =
        lock.withLock {
            try {
                SyncResult.Ok(pushAll(), pullAll())
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (
                // Throwable: Ktor's JS/Wasm engine reports network failures as kotlin.Error, not Exception.
                @Suppress("TooGenericExceptionCaught") e: Throwable,
            ) {
                SyncResult.Failed(e)
            }
        }

    private suspend fun pushAll(): Int {
        var pushed = 0
        while (true) {
            val batch = store.pending(SyncLimits.MAX_BATCH)
            if (batch.isEmpty()) return pushed
            val res = api.push(PushRequest(batch))
            val done = res.acked + res.rejected.map { it.id }
            // A server that answers but acks nothing would loop forever; treat it as a failure.
            check(done.any { id -> batch.any { it.id == id } }) { "push made no progress" }
            store.remove(done)
            pushed += res.acked.size
        }
    }

    private suspend fun pullAll(): Int {
        var pulled = 0
        val c = clock()
        do {
            val page = api.changes(store.cursor(), pageSize)
            page.records.forEach { r -> r.user.stamps().forEach(c::observe) }
            store.apply(page)
            store.saveClock(c.last)
            pulled += page.records.size
        } while (page.hasMore)
        return pulled
    }

    private companion object {
        const val DEFAULT_PAGE = 500
    }
}
