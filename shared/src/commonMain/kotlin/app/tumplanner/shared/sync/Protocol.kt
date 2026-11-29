package app.tumplanner.shared.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * One synced record.
 * - [source]: connector-owned data (title, due date, score...). Only connectors write it; it is replaced as a whole.
 * - [user]: user-owned fields (priority, notes, done, tags...). Only user mutations write it; sync never touches it.
 * - [seq]: server change sequence, per user. Strictly increasing; the client's pull cursor.
 */
@Serializable
data class SyncRecord(
    val collection: String,
    val id: String,
    val source: JsonObject? = null,
    val user: RecordState = RecordState(),
    val seq: Long = 0,
) {
    val key: RecordKey get() = RecordKey(collection, id)
}

@Serializable
data class RecordKey(
    val collection: String,
    val id: String,
)

/**
 * A user edit. [id] is unique per mutation and makes pushes idempotent.
 * [bases]: per set field, the stamp of the value the editor saw. Lets the server spot concurrent text edits ([Conflicts]).
 */
@Serializable
data class Mutation(
    val id: String,
    val collection: String,
    val recordId: String,
    val patch: RecordState,
    val bases: Map<String, Hlc> = emptyMap(),
) {
    val key: RecordKey get() = RecordKey(collection, recordId)
}

@Serializable
data class PushRequest(
    val mutations: List<Mutation>,
)

@Serializable
data class Rejection(
    val id: String,
    val reason: String,
)

/** [acked] were applied now or earlier. [rejected] will never apply; the client drops them. */
@Serializable
data class PushResponse(
    val acked: List<String>,
    val rejected: List<Rejection> = emptyList(),
)

/**
 * Records changed after the requested cursor, ordered by [SyncRecord.seq].
 * [reset] tells the client to drop its local records first (cursor too old or schema changed); the outbox stays.
 */
@Serializable
data class ChangesPage(
    val records: List<SyncRecord>,
    val cursor: Long,
    val hasMore: Boolean,
    val reset: Boolean = false,
    val schema: Int = SCHEMA_VERSION,
)

/** Bump when the meaning of stored records changes; clients then do a full re-pull. */
const val SCHEMA_VERSION = 1

object SyncLimits {
    const val MAX_BATCH = 100
    const val MAX_FIELDS = 32
    const val MAX_VALUE_CHARS = 64_000
    const val MAX_TAGS = 64

    /** A stamp this far ahead of the server clock is rejected (broken device clock). */
    const val MAX_FUTURE_MS = 24L * 60 * 60 * 1000
    private val FIELD = Regex("[a-zA-Z][a-zA-Z0-9_]{0,63}")
    private val COLLECTION = Regex("[a-z][a-z_]{0,31}")
    private const val MAX_ID = 128

    /** Returns why [m] is invalid, or null if it may be applied. */
    fun problem(
        m: Mutation,
        serverNow: Long,
    ): String? =
        when {
            !COLLECTION.matches(m.collection) -> "bad collection"
            m.recordId.isEmpty() || m.recordId.length > MAX_ID -> "bad record id"
            m.id.isEmpty() || m.id.length > MAX_ID -> "bad mutation id"
            m.patch.fields.size > MAX_FIELDS || m.bases.size > MAX_FIELDS -> "too many fields"
            m.patch.fields.keys
                .any { !FIELD.matches(it) } -> "bad field name"
            m.patch.fields.values
                .any { it.value.toString().length > MAX_VALUE_CHARS } -> "value too large"
            m.patch.tagAdds.size + m.patch.tagRemoves.size > MAX_TAGS -> "too many tags"
            m.patch.stamps().any { it.wall > serverNow + MAX_FUTURE_MS } -> "clock too far ahead"
            else -> null
        }
}
