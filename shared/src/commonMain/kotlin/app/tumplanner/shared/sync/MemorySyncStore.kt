package app.tumplanner.shared.sync

/**
 * [SyncStore] kept in memory. Used by tests and by the web client until it gets local persistence.
 * [snapshot] and [restore] let a caller persist it as one blob.
 */
class MemorySyncStore : SyncStore {
    private val confirmed = mutableMapOf<RecordKey, SyncRecord>()
    private val outbox = ArrayDeque<Mutation>()
    private var cursor = 0L
    private var clock: Hlc? = null

    override suspend fun cursor(): Long = cursor

    override suspend fun clock(): Hlc? = clock

    override suspend fun saveClock(hlc: Hlc) {
        clock = hlc
    }

    override suspend fun enqueue(m: Mutation) {
        outbox.addLast(m)
    }

    override suspend fun pending(limit: Int): List<Mutation> = outbox.take(limit)

    override suspend fun pendingCount(): Int = outbox.size

    override suspend fun remove(ids: Collection<String>) {
        val set = ids.toSet()
        outbox.removeAll { it.id in set }
    }

    override suspend fun apply(page: ChangesPage) {
        if (page.reset) {
            confirmed.clear()
            cursor = 0
        }
        for (r in page.records) {
            val old = confirmed[r.key]
            confirmed[r.key] = if (old == null) r else r.copy(user = merge(old.user, r.user))
        }
        cursor = if (page.reset) page.cursor else maxOf(cursor, page.cursor)
    }

    override suspend fun records(collection: String): List<SyncRecord> {
        val keys = confirmed.keys.filter { it.collection == collection } + outbox.filter { it.collection == collection }.map { it.key }
        return keys.distinct().mapNotNull { view(it) }
    }

    override suspend fun record(key: RecordKey): SyncRecord? = view(key)

    private fun view(key: RecordKey): SyncRecord? {
        val base = confirmed[key]
        val pending = outbox.filter { it.key == key }
        if (base == null && pending.isEmpty()) return null
        val user = pending.fold(base?.user ?: RecordState()) { acc, m -> merge(acc, m.patch) }
        return (base ?: SyncRecord(key.collection, key.id)).copy(user = user)
    }

    fun snapshot(): Snapshot = Snapshot(confirmed.values.toList(), outbox.toList(), cursor, clock)

    fun restore(s: Snapshot) {
        confirmed.clear()
        s.records.forEach { confirmed[it.key] = it }
        outbox.clear()
        outbox.addAll(s.outbox)
        cursor = s.cursor
        clock = s.clock
    }

    @kotlinx.serialization.Serializable
    data class Snapshot(
        val records: List<SyncRecord>,
        val outbox: List<Mutation>,
        val cursor: Long,
        val clock: Hlc?,
    )
}
