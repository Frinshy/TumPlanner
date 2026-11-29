package app.tumplanner.shared.model

import app.tumplanner.shared.sync.RecordState
import app.tumplanner.shared.sync.SyncRecord
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * Everything the user owns, as one JSON file: the user part of each record (own tasks and events, marks, notes,
 * grades, study time, settings), without what connectors bring, which they bring again. Importing merges it back
 * in as edits, so it syncs like any change and never deletes anything.
 */
object Backup {
    const val VERSION = 1

    /** The collections a backup covers; connector states are left out, the server owns them. */
    val COLLECTIONS =
        listOf(
            Collections.COURSE,
            Collections.EVENT,
            Collections.LECTURE,
            Collections.TASK,
            Collections.BOOKMARK,
            Collections.GRADE,
            Collections.STUDY,
            Collections.ACTIVITY,
            Collections.PREF,
        )

    @Serializable
    data class File(
        val version: Int = VERSION,
        val exportedAt: Long,
        val records: List<Entry>,
    )

    @Serializable
    data class Entry(
        val collection: String,
        val id: String,
        val fields: Map<String, JsonElement> = emptyMap(),
        val tags: List<String> = emptyList(),
    )

    /** Deleted records and records the user never touched are left out. */
    fun encode(
        records: List<SyncRecord>,
        now: Long,
    ): String {
        val entries =
            records
                .filter { it.collection in COLLECTIONS && !it.user.deleted }
                .map { r ->
                    Entry(
                        r.collection,
                        r.id,
                        r.user.fields
                            .filterKeys { it != RecordState.DELETED }
                            .mapValues { it.value.value },
                        r.user.tags().sorted(),
                    )
                }.filter { it.fields.isNotEmpty() || it.tags.isNotEmpty() }
                .sortedWith(compareBy({ it.collection }, { it.id }))
        return ModelJson.encodeToString(File.serializer(), File(VERSION, now, entries))
    }

    /** Throws [IllegalArgumentException] when [text] is not a backup this version can read. */
    fun decode(text: String): File {
        val file =
            runCatching { ModelJson.decodeFromString(File.serializer(), text) }
                .getOrElse { throw IllegalArgumentException("This is not a TumPlanner backup", it) }
        require(file.version <= VERSION) { "This backup comes from a newer TumPlanner; update the app first" }
        return file.copy(records = file.records.filter { it.collection in COLLECTIONS })
    }
}
