package app.tumplanner.shared.model

import app.tumplanner.shared.sync.SyncRecord
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/**
 * A notification TumPlanner sent, from [Collections.NOTICE]. Every device sends its own notifications, but they come
 * from the same synced data, so each record's id is made from the event it is about ([Notices.id]): two devices
 * sending the same one write the same record, and sync merges them into one entry. Which devices sent it and which
 * could show it are tags, so they add up instead of overwriting each other.
 */
data class NoticeView(
    val id: String,
    /** When it was due to appear, epoch ms. */
    val at: Long,
    val title: String,
    val text: String,
    /** What a tap opens (the app's links); null for nothing in particular. */
    val link: String?,
    /** The kind of notification ("DEADLINE", "NEWS", "ACCOUNT"). */
    val kind: String,
    /** The devices that sent it, by name. */
    val sentOn: Set<String>,
    /** The devices that could show it; empty when none could (blocked, or no notifications there). */
    val shownOn: Set<String>,
    val read: Boolean,
)

fun SyncRecord.toNoticeView(): NoticeView? {
    if (user.deleted) return null
    val at = userLong(Notices.AT) ?: return null
    val title = userString(Notices.TITLE) ?: return null
    val tags = user.tags()
    return NoticeView(
        id = id,
        at = at,
        title = title,
        text = userString(Notices.TEXT).orEmpty(),
        link = userString(Notices.LINK)?.takeIf { it.isNotEmpty() },
        kind = userString(Notices.KIND).orEmpty(),
        sentOn = tags.filter { it.startsWith(Notices.SENT) }.map { it.removePrefix(Notices.SENT) }.toSet(),
        shownOn = tags.filter { it.startsWith(Notices.SHOWN) }.map { it.removePrefix(Notices.SHOWN) }.toSet(),
        read = userBool(Notices.READ) == true,
    )
}

/** The notification list: how entries are named, stored and dropped. */
object Notices {
    const val AT = "at"
    const val TITLE = "title"
    const val TEXT = "text"
    const val LINK = "link"
    const val KIND = "kind"
    const val READ = "read"

    /** Tags `sent:<device>` and `shown:<device>`. */
    const val SENT = "sent:"
    const val SHOWN = "shown:"

    /** Entries older than this go, on every device. */
    const val KEEP_DAYS = 30

    /** And never more than this many, newest kept. */
    const val MAX = 200

    private const val DAY_MS = 24 * 3_600_000L

    /** The record id of the notification about [key]: the same on every device that sends it. */
    fun id(key: String): String = "notice:$key"

    /** The user fields of a new entry. */
    fun fields(
        at: Long,
        title: String,
        text: String,
        link: String?,
        kind: String,
    ): Map<String, JsonElement> =
        mapOf(
            AT to JsonPrimitive(at),
            TITLE to JsonPrimitive(title),
            TEXT to JsonPrimitive(text),
            LINK to JsonPrimitive(link.orEmpty()),
            KIND to JsonPrimitive(kind),
        )

    /** Ids of entries past [KEEP_DAYS] or beyond the newest [MAX]. */
    fun expired(
        notices: List<NoticeView>,
        now: Long,
    ): List<String> {
        val newest = notices.sortedByDescending { it.at }
        val old = newest.filter { it.at < now - KEEP_DAYS * DAY_MS }
        return (newest.drop(MAX) + old).map { it.id }.distinct()
    }

    /**
     * A key for news about [ids] (recordings, exercises): the item itself when there is one, else the set. Devices
     * that saw the same new items agree on it.
     */
    fun newsKey(
        kind: String,
        ids: Collection<String>,
    ): String =
        ids.singleOrNull()?.let { "$kind:$it" }
            ?: "$kind:${ids.sorted().joinToString(",").let { s ->
                s.fold(FNV_OFFSET) { h, c -> (h xor c.code.toLong()) * FNV_PRIME }
            }.toULong().toString(RADIX)}"

    // FNV-1a: the same hash on every platform, unlike String.hashCode on some.
    private const val FNV_OFFSET = -3750763034362895579L
    private const val FNV_PRIME = 1099511628211L
    private const val RADIX = 36
}
