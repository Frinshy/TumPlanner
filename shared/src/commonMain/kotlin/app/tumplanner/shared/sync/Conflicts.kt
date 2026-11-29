package app.tumplanner.shared.sync

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Conflict copies for long text fields such as notes. Plain last-write-wins would silently drop one of two
 * concurrent edits; for a paragraph of notes that loses real work.
 *
 * Each mutation carries, per field, the stamp of the value the editor saw ([Mutation.bases]). The server applies
 * mutations one at a time, so it can tell a follow-up edit (base = current stamp) from a concurrent one
 * (base = anything else). For a concurrent edit the merge still picks the newer text, and the older text is
 * kept in an extra field `<name>_conflict_<stamp>`. The user then keeps one, both, or discards the copy;
 * resolving sets the copy to JSON null. Copy fields have unique names, so they merge like any other field.
 */
object Conflicts {
    /** Base for "the editor saw no value yet". */
    val NONE = Hlc(0, 0, "")

    private const val MARK = "_conflict_"
    private const val MAX_NODE = 16

    fun field(
        name: String,
        hlc: Hlc,
    ): String = "$name$MARK${hlc.wall}_${hlc.counter}_${hlc.node.filter { it.isLetterOrDigit() }.take(MAX_NODE)}"

    /** Open conflict copies of [name], oldest first. */
    fun copies(
        state: RecordState,
        name: String,
    ): List<Copy> =
        state.fields
            .filter { (k, v) -> k.startsWith(name + MARK) && v.value.text() != null }
            .map { (k, v) -> Copy(k, v.value.text().orEmpty(), v.hlc) }
            .sortedBy { it.hlc }

    data class Copy(
        val field: String,
        val text: String,
        val hlc: Hlc,
    )

    /**
     * Server side: [m]'s patch plus any conflict copies it causes against [before].
     * Pure and deterministic, so retries and duplicates stay harmless.
     */
    fun patch(
        before: RecordState,
        m: Mutation,
        textFields: Set<String>,
    ): RecordState {
        val extra = mutableMapOf<String, Reg>()
        for ((name, incoming) in m.patch.fields) {
            if (name !in textFields) continue
            val base = m.bases[name]
            // The editor built on an older copy of its own text: that copy is superseded now.
            base?.let { field(name, it) }?.takeIf { before.fields[it]?.value?.text() != null }?.let {
                extra[it] = Reg(JsonNull, incoming.hlc)
            }
            val current = before.fields[name] ?: continue
            val concurrent =
                current.hlc != base &&
                    current.hlc != incoming.hlc &&
                    current.value.text() != incoming.value.text()
            if (!concurrent) continue
            val loser = if (incoming.hlc > current.hlc) current else incoming
            if (loser.value.text().isNullOrBlank()) continue
            extra[field(name, loser.hlc)] = loser
        }
        return if (extra.isEmpty()) m.patch else m.patch.copy(fields = m.patch.fields + extra)
    }

    private fun JsonElement.text(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
}
