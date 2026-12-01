package app.tumplanner.shared.model

import app.tumplanner.shared.sync.Hlc
import app.tumplanner.shared.sync.RecordState
import app.tumplanner.shared.sync.Reg
import app.tumplanner.shared.sync.SyncRecord
import app.tumplanner.shared.sync.merge
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class NoticesTest {
    private val day = 24 * 3_600_000L
    private val now = 1_000 * day

    /** What one device writes when it sends the notification about [key]. */
    private fun sent(
        device: String,
        shown: Boolean,
        wall: Long,
        read: Boolean? = null,
    ): RecordState {
        val hlc = Hlc(wall, 0, device)
        val fields =
            Notices.fields(now, "Sheet 7", "Due in 2 hours", "task:t", "DEADLINE") +
                listOfNotNull(read?.let { Notices.READ to JsonPrimitive(it) })
        val tags = listOfNotNull(Notices.SENT + device, (Notices.SHOWN + device).takeIf { shown })
        return RecordState(fields.mapValues { Reg(it.value, hlc) }, tags.withIndex().associate { "$device.${it.index}" to it.value })
    }

    @Test
    fun twoDevicesSendingTheSameNotificationMakeOneEntry() {
        val phone = sent("Pixel 8", shown = true, wall = 1)
        val laptop = sent("Linux", shown = false, wall = 2)
        val n = SyncRecord(Collections.NOTICE, Notices.id("due:t:5:120"), user = merge(phone, laptop)).toNoticeView()!!
        assertEquals(setOf("Pixel 8", "Linux"), n.sentOn)
        assertEquals(setOf("Pixel 8"), n.shownOn, "shown on one device survives the other's 'not shown'")
        assertEquals("Sheet 7", n.title)
        assertEquals("task:t", n.link)
    }

    @Test
    fun readOnOneDeviceIsReadEverywhereAndADeviceSendingLaterDoesNotUnreadIt() {
        val read = merge(sent("Pixel 8", true, 1), RecordState(mapOf(Notices.READ to Reg(JsonPrimitive(true), Hlc(2, 0, "Pixel 8")))))
        val later = merge(read, sent("Linux", true, wall = 3))
        assertEquals(true, SyncRecord(Collections.NOTICE, "notice:x", user = later).toNoticeView()!!.read)
    }

    @Test
    fun aClearedEntryStaysClearedWhenAnotherDeviceSendsItLater() {
        val cleared = merge(sent("Pixel 8", true, 1), RecordState.deletion(Hlc(2, 0, "Pixel 8")))
        assertNull(SyncRecord(Collections.NOTICE, "notice:x", user = merge(cleared, sent("Linux", true, 3))).toNoticeView())
    }

    @Test
    fun oldAndSurplusEntriesExpire() {
        fun n(
            id: String,
            at: Long,
        ) = NoticeView(id, at, id, "", null, "NEWS", emptySet(), emptySet(), false)
        val list = listOf(n("new", now), n("month", now - 29 * day), n("old", now - 31 * day))
        assertEquals(listOf("old"), Notices.expired(list, now))
        val many = (0 until Notices.MAX + 3).map { n("n$it", now - it * 1000L) }
        assertEquals(listOf("n${Notices.MAX}", "n${Notices.MAX + 1}", "n${Notices.MAX + 2}"), Notices.expired(many, now))
    }

    @Test
    fun newsKeysAgreeAcrossDevicesWhateverTheOrder() {
        assertEquals("recordings:l1", Notices.newsKey("recordings", listOf("l1")))
        assertEquals(Notices.newsKey("recordings", listOf("a", "b", "c")), Notices.newsKey("recordings", listOf("c", "a", "b")))
        assertNotEquals(Notices.newsKey("recordings", listOf("a", "b")), Notices.newsKey("recordings", listOf("a", "c")))
    }
}
