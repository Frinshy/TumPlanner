package app.tumplanner.shared.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Last-write-wins register. */
@Serializable
data class Reg(
    val value: JsonElement,
    val hlc: Hlc,
)

/**
 * The user-owned part of a record, as a state-based CRDT. A mutation is a patch of the same type, so
 * applying a mutation is [merge].
 * - [fields]: one LWW register per field, ordered by [Hlc].
 * - tags: observed-remove set. [tagAdds] maps a unique add id to the tag; [tagRemoves] holds removed add ids.
 *   Concurrent adds from two devices both survive.
 * - delete is the LWW field [DELETED]. Edits never touch it, so a delete beats a concurrent edit,
 *   and a later restore (`deleted = false`) brings the record back.
 */
@Serializable
data class RecordState(
    val fields: Map<String, Reg> = emptyMap(),
    val tagAdds: Map<String, String> = emptyMap(),
    val tagRemoves: Set<String> = emptySet(),
) {
    val deleted: Boolean
        get() = fields[DELETED]?.value?.jsonPrimitive?.booleanOrNull == true

    fun tags(): Set<String> = tagAdds.filterKeys { it !in tagRemoves }.values.toSet()

    /** Add ids currently carrying [tag]; remove these to remove the tag. */
    fun tagAddIds(tag: String): Set<String> = tagAdds.filter { it.key !in tagRemoves && it.value == tag }.keys

    fun isEmpty(): Boolean = fields.isEmpty() && tagAdds.isEmpty() && tagRemoves.isEmpty()

    fun stamps(): List<Hlc> = fields.values.map { it.hlc }

    companion object {
        const val DELETED = "deleted"

        fun deletion(
            hlc: Hlc,
            deleted: Boolean = true,
        ): RecordState = RecordState(fields = mapOf(DELETED to Reg(JsonPrimitive(deleted), hlc)))
    }
}

private fun latest(
    a: Reg?,
    b: Reg?,
): Reg? =
    when {
        a == null -> b
        b == null -> a
        a.hlc > b.hlc -> a
        b.hlc > a.hlc -> b
        // Same stamp means the same edit; break ties on the value so merge stays commutative anyway.
        a.value.toString() >= b.value.toString() -> a
        else -> b
    }

/** Commutative, associative and idempotent: delivery order and duplicates cannot change the result. */
fun merge(
    a: RecordState,
    b: RecordState,
): RecordState {
    if (b.isEmpty()) return a
    if (a.isEmpty()) return b
    val keys = a.fields.keys + b.fields.keys
    return RecordState(
        fields = keys.associateWith { requireNotNull(latest(a.fields[it], b.fields[it])) },
        tagAdds = a.tagAdds + b.tagAdds,
        tagRemoves = a.tagRemoves + b.tagRemoves,
    )
}
