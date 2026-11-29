package app.tumplanner.shared.client

import app.tumplanner.shared.model.ModelJson
import app.tumplanner.shared.sync.ChangesPage
import app.tumplanner.shared.sync.Hlc
import app.tumplanner.shared.sync.MemorySyncStore
import app.tumplanner.shared.sync.Mutation
import app.tumplanner.shared.sync.RecordKey
import app.tumplanner.shared.sync.SyncRecord
import app.tumplanner.shared.sync.SyncStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * [MemorySyncStore] saved to one blob after every change. A student's data is a few thousand records,
 * so rewriting one JSON file is cheap, and [BlobStore.write] being atomic makes every change atomic too.
 * Swap for SQLDelight if the data ever outgrows this.
 */
class PersistentSyncStore private constructor(
    private val mem: MemorySyncStore,
    private val blobs: BlobStore,
) : SyncStore {
    /** [MemorySyncStore] is not thread-safe, and the UI reads while sync and edits write: one call at a time. */
    private val lock = Mutex()

    override suspend fun cursor(): Long = lock.withLock { mem.cursor() }

    override suspend fun clock(): Hlc? = lock.withLock { mem.clock() }

    override suspend fun pending(limit: Int): List<Mutation> = lock.withLock { mem.pending(limit) }

    override suspend fun pendingCount(): Int = lock.withLock { mem.pendingCount() }

    override suspend fun saveClock(hlc: Hlc) =
        lock.withLock {
            mem.saveClock(hlc)
            flush()
        }

    override suspend fun enqueue(m: Mutation) =
        lock.withLock {
            mem.enqueue(m)
            flush()
        }

    override suspend fun remove(ids: Collection<String>) =
        lock.withLock {
            mem.remove(ids)
            flush()
        }

    override suspend fun apply(page: ChangesPage) =
        lock.withLock {
            mem.apply(page)
            flush()
        }

    override suspend fun records(collection: String): List<SyncRecord> = lock.withLock { mem.records(collection) }

    override suspend fun record(key: RecordKey): SyncRecord? = lock.withLock { mem.record(key) }

    /** Drops everything, e.g. on sign-out. */
    suspend fun clear() =
        lock.withLock {
            mem.restore(MemorySyncStore.Snapshot(emptyList(), emptyList(), 0, null))
            blobs.write(BLOB, null)
        }

    private suspend fun flush() {
        blobs.write(BLOB, ModelJson.encodeToString(MemorySyncStore.Snapshot.serializer(), mem.snapshot()))
    }

    companion object {
        private const val BLOB = "sync.json"

        /** Loads the saved state. A corrupt blob is dropped: the server has everything except unsent edits. */
        suspend fun open(blobs: BlobStore): PersistentSyncStore {
            val mem = MemorySyncStore()
            blobs.read(BLOB)?.let { text ->
                runCatching { ModelJson.decodeFromString(MemorySyncStore.Snapshot.serializer(), text) }.getOrNull()?.let(mem::restore)
            }
            return PersistentSyncStore(mem, blobs)
        }
    }
}
