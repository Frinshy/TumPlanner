package app.uniplaner.shared.client

import app.uniplaner.shared.model.ModelJson
import app.uniplaner.shared.sync.ChangesPage
import app.uniplaner.shared.sync.Hlc
import app.uniplaner.shared.sync.MemorySyncStore
import app.uniplaner.shared.sync.Mutation
import app.uniplaner.shared.sync.RecordKey
import app.uniplaner.shared.sync.SyncRecord
import app.uniplaner.shared.sync.SyncStore

/**
 * [MemorySyncStore] saved to one blob after every change. A student's data is a few thousand records,
 * so rewriting one JSON file is cheap, and [BlobStore.write] being atomic makes every change atomic too.
 * Swap for SQLDelight if the data ever outgrows this.
 */
class PersistentSyncStore private constructor(
    private val mem: MemorySyncStore,
    private val blobs: BlobStore,
) : SyncStore by mem {
    override suspend fun saveClock(hlc: Hlc) {
        mem.saveClock(hlc)
        flush()
    }

    override suspend fun enqueue(m: Mutation) {
        mem.enqueue(m)
        flush()
    }

    override suspend fun remove(ids: Collection<String>) {
        mem.remove(ids)
        flush()
    }

    override suspend fun apply(page: ChangesPage) {
        mem.apply(page)
        flush()
    }

    override suspend fun records(collection: String): List<SyncRecord> = mem.records(collection)

    override suspend fun record(key: RecordKey): SyncRecord? = mem.record(key)

    /** Drops everything, e.g. on sign-out. */
    suspend fun clear() {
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
