package app.tumplanner.shared.model

import app.tumplanner.shared.sync.SyncRecord

/** A moment in a recording with the user's note. Each is its own record, so bookmarks from two devices both stay. */
data class BookmarkView(
    val id: String,
    val lectureId: String,
    val atSec: Int,
    val note: String,
)

fun SyncRecord.toBookmarkView(): BookmarkView? {
    if (user.deleted) return null
    val lecture = userString(UserFields.LECTURE)?.takeIf { it.isNotBlank() } ?: return null
    val at = userInt(UserFields.AT_SEC) ?: return null
    return BookmarkView(id, lecture, at, userString(UserFields.NOTES).orEmpty())
}
