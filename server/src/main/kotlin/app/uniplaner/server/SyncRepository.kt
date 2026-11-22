package app.uniplaner.server

import app.uniplaner.shared.model.ModelJson
import app.uniplaner.shared.sync.ChangesPage
import app.uniplaner.shared.sync.Mutation
import app.uniplaner.shared.sync.PushResponse
import app.uniplaner.shared.sync.RecordKey
import app.uniplaner.shared.sync.RecordState
import app.uniplaner.shared.sync.Rejection
import app.uniplaner.shared.sync.SyncLimits
import app.uniplaner.shared.sync.SyncRecord
import app.uniplaner.shared.sync.merge
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.sql.Connection
import java.util.UUID
import javax.sql.DataSource

/**
 * Postgres side of sync. Same rules as the reference server in the shared tests:
 * idempotent by mutation id, and every change gets the user's next `seq`.
 * Each write locks the user's `app_user` row first, so one user's writes are serial and pulls never skip a seq.
 */
class SyncRepository(
    private val db: DataSource,
    private val now: () -> Long = System::currentTimeMillis,
) {
    fun ensureUser(
        id: UUID,
        email: String,
    ) {
        db.tx { c ->
            c
                .prepareStatement(
                    "INSERT INTO app.app_user (id, email) VALUES (?, ?) ON CONFLICT (id) DO UPDATE SET email = EXCLUDED.email",
                ).use {
                    it.setObject(1, id)
                    it.setString(2, email)
                    it.executeUpdate()
                }
        }
    }

    fun push(
        user: UUID,
        mutations: List<Mutation>,
    ): PushResponse =
        db.tx { c ->
            var seq = lockUser(c, user)
            val acked = mutableListOf<String>()
            val rejected = mutableListOf<Rejection>()
            for (m in mutations) {
                val problem = SyncLimits.problem(m, now())
                when {
                    problem != null -> rejected += Rejection(m.id, problem)
                    !markApplied(c, user, m.id) -> acked += m.id
                    else -> {
                        acked += m.id
                        val old = load(c, user, m.key)
                        val before = old?.user ?: RecordState()
                        val merged = merge(before, m.patch)
                        if (merged != before) {
                            seq++
                            upsert(c, user, (old ?: SyncRecord(m.collection, m.recordId)).copy(user = merged, seq = seq))
                        }
                    }
                }
            }
            saveSeq(c, user, seq)
            PushResponse(acked, rejected)
        }

    /**
     * Connector write: replaces the source part of each record in [records]; user fields stay as they are.
     * Records of [collection] from this connector ([scope] matches `source.origin`) that are missing from
     * [records] are archived (`archived: true`), never deleted.
     */
    fun replaceSource(
        user: UUID,
        collection: String,
        scope: String,
        records: Map<String, JsonObject>,
    ): Int =
        db.tx { c ->
            var seq = lockUser(c, user)
            val existing = sourcesOf(c, user, collection, scope)
            val active = existing.count { it.value["archived"] != JsonPrimitive(true) }
            // A sync that suddenly returns nothing is far more likely a broken source than a real wipe.
            check(records.isNotEmpty() || active < EMPTY_GUARD) { "source returned no $collection records; keeping $active existing" }
            val archived =
                existing.filterKeys { it !in records }.filterValues { it["archived"] != JsonPrimitive(true) }.mapValues {
                    JsonObject(it.value + ("archived" to JsonPrimitive(true)))
                }
            var changed = 0
            for ((id, source) in records + archived) {
                if (existing[id] == source) continue
                val old = load(c, user, RecordKey(collection, id)) ?: SyncRecord(collection, id)
                seq++
                changed++
                upsert(c, user, old.copy(source = source, seq = seq))
            }
            saveSeq(c, user, seq)
            changed
        }

    /** Connector write of a single record's source part (e.g. connector status). */
    fun putSource(
        user: UUID,
        collection: String,
        id: String,
        source: JsonObject,
    ) {
        db.tx { c ->
            var seq = lockUser(c, user)
            val old = load(c, user, RecordKey(collection, id)) ?: SyncRecord(collection, id)
            if (old.source != source) {
                seq++
                upsert(c, user, old.copy(source = source, seq = seq))
                saveSeq(c, user, seq)
            }
        }
    }

    fun changes(
        user: UUID,
        since: Long,
        limit: Int,
    ): ChangesPage =
        db.tx { c ->
            val current = currentSeq(c, user)
            if (since > current) return@tx page(c, user, 0, limit).copy(reset = true)
            page(c, user, since, limit)
        }

    private fun page(
        c: Connection,
        user: UUID,
        since: Long,
        limit: Int,
    ): ChangesPage {
        val rows =
            c
                .prepareStatement(
                    "SELECT collection, id, source, user_state, seq FROM app.record WHERE user_id = ? AND seq > ? ORDER BY seq LIMIT ?",
                ).use { st ->
                    st.setObject(1, user)
                    st.setLong(2, since)
                    st.setInt(3, limit + 1)
                    st.executeQuery().use { rs -> buildList { while (rs.next()) add(rs.toRecord()) } }
                }
        val page = rows.take(limit)
        return ChangesPage(page, page.lastOrNull()?.seq ?: since, rows.size > limit)
    }

    private fun lockUser(
        c: Connection,
        user: UUID,
    ): Long =
        c.prepareStatement("SELECT seq FROM app.app_user WHERE id = ? FOR UPDATE").use { st ->
            st.setObject(1, user)
            st.executeQuery().use { rs -> if (rs.next()) rs.getLong(1) else error("unknown user $user") }
        }

    private fun currentSeq(
        c: Connection,
        user: UUID,
    ): Long =
        c.prepareStatement("SELECT seq FROM app.app_user WHERE id = ?").use { st ->
            st.setObject(1, user)
            st.executeQuery().use { rs -> if (rs.next()) rs.getLong(1) else 0 }
        }

    private fun saveSeq(
        c: Connection,
        user: UUID,
        seq: Long,
    ) {
        c.prepareStatement("UPDATE app.app_user SET seq = ? WHERE id = ?").use {
            it.setLong(1, seq)
            it.setObject(2, user)
            it.executeUpdate()
        }
    }

    /** True if [id] was new. */
    private fun markApplied(
        c: Connection,
        user: UUID,
        id: String,
    ): Boolean =
        c.prepareStatement("INSERT INTO app.applied_mutation (user_id, id) VALUES (?, ?) ON CONFLICT DO NOTHING").use {
            it.setObject(1, user)
            it.setString(2, id)
            it.executeUpdate() == 1
        }

    private fun load(
        c: Connection,
        user: UUID,
        key: RecordKey,
    ): SyncRecord? =
        c
            .prepareStatement(
                "SELECT collection, id, source, user_state, seq FROM app.record WHERE user_id = ? AND collection = ? AND id = ?",
            ).use { st ->
                st.setObject(1, user)
                st.setString(2, key.collection)
                st.setString(3, key.id)
                st.executeQuery().use { rs -> if (rs.next()) rs.toRecord() else null }
            }

    private fun sourcesOf(
        c: Connection,
        user: UUID,
        collection: String,
        scope: String,
    ): Map<String, JsonObject> =
        c.prepareStatement("SELECT id, source FROM app.record WHERE user_id = ? AND collection = ? AND source->>'origin' = ?").use { st ->
            st.setObject(1, user)
            st.setString(2, collection)
            st.setString(3, scope)
            st.executeQuery().use { rs ->
                buildMap { while (rs.next()) put(rs.getString(1), ModelJson.decodeFromString(JsonObject.serializer(), rs.getString(2))) }
            }
        }

    private fun upsert(
        c: Connection,
        user: UUID,
        r: SyncRecord,
    ) {
        c
            .prepareStatement(
                """
                INSERT INTO app.record (user_id, collection, id, source, user_state, seq, updated_at)
                VALUES (?, ?, ?, ?::jsonb, ?::jsonb, ?, now())
                ON CONFLICT (user_id, collection, id) DO UPDATE
                SET source = EXCLUDED.source, user_state = EXCLUDED.user_state, seq = EXCLUDED.seq, updated_at = now()
                """.trimIndent(),
            ).use {
                it.setObject(1, user)
                it.setString(2, r.collection)
                it.setString(3, r.id)
                it.setString(4, r.source?.let { s -> ModelJson.encodeToString(JsonObject.serializer(), s) })
                it.setString(5, ModelJson.encodeToString(RecordState.serializer(), r.user))
                it.setLong(6, r.seq)
                it.executeUpdate()
            }
    }

    private fun java.sql.ResultSet.toRecord() =
        SyncRecord(
            collection = getString(1),
            id = getString(2),
            source = getString(3)?.let { ModelJson.decodeFromString(JsonObject.serializer(), it) },
            user = ModelJson.decodeFromString(RecordState.serializer(), getString(4)),
            seq = getLong(5),
        )

    private companion object {
        const val EMPTY_GUARD = 3
    }
}
