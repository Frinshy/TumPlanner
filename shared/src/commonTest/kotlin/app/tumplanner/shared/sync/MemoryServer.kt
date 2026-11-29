package app.tumplanner.shared.sync

import kotlinx.serialization.json.JsonObject

/** Reference server with the same rules as the Postgres one: idempotent by mutation id, one seq per change. */
class MemoryServer(
    private val now: () -> Long,
    private val trustArrivalOrder: Boolean = false,
    private val textFields: Set<String> = emptySet(),
) {
    val records = mutableMapOf<RecordKey, SyncRecord>()
    val applied = mutableSetOf<String>()
    val rejected = mutableSetOf<String>()
    var seq = 0L
        private set

    fun push(req: PushRequest): PushResponse {
        val acked = mutableListOf<String>()
        val rej = mutableListOf<Rejection>()
        for (m in req.mutations) {
            if (m.id in applied) {
                acked += m.id
                continue
            }
            val problem = SyncLimits.problem(m, now())
            if (problem != null) {
                rejected += m.id
                rej += Rejection(m.id, problem)
                continue
            }
            applied += m.id
            acked += m.id
            val old = records[m.key] ?: SyncRecord(m.collection, m.recordId)
            val patch = Conflicts.patch(old.user, m, textFields)
            val user = if (trustArrivalOrder) arrivalMerge(old.user, patch) else merge(old.user, patch)
            if (user != old.user) records[m.key] = old.copy(user = user, seq = ++seq)
        }
        return PushResponse(acked, rej)
    }

    /** What a connector does: replace the source part, never touch user fields. */
    fun connectorWrite(
        key: RecordKey,
        source: JsonObject,
    ) {
        val old = records[key] ?: SyncRecord(key.collection, key.id)
        if (old.source != source) records[key] = old.copy(source = source, seq = ++seq)
    }

    fun changes(
        since: Long,
        limit: Int,
    ): ChangesPage {
        if (since > seq) return changes(0, limit).copy(reset = true)
        val rows = records.values.filter { it.seq > since }.sortedBy { it.seq }
        val page = rows.take(limit)
        return ChangesPage(page, page.lastOrNull()?.seq ?: since, rows.size > limit)
    }

    /** Deliberately wrong: the patch that arrives last wins, whatever its stamp. Negative control. */
    private fun arrivalMerge(
        old: RecordState,
        patch: RecordState,
    ): RecordState = merge(old, patch).copy(fields = old.fields + patch.fields)
}
