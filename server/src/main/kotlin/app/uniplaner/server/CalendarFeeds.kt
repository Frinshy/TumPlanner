package app.uniplaner.server

import app.uniplaner.shared.model.Collections
import app.uniplaner.shared.model.CourseView
import app.uniplaner.shared.model.EventKind
import app.uniplaner.shared.model.EventView
import app.uniplaner.shared.model.OVERDUE_WINDOW_MS
import app.uniplaner.shared.model.Prefs
import app.uniplaner.shared.model.TaskView
import app.uniplaner.shared.model.navigaTumUrl
import app.uniplaner.shared.model.rooms
import app.uniplaner.shared.model.toCourseView
import app.uniplaner.shared.model.toEventView
import app.uniplaner.shared.model.toTaskView
import app.uniplaner.shared.sync.SyncRecord
import java.security.SecureRandom
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.UUID
import javax.sql.DataSource

/** The secret tokens of the users' calendar subscriptions. */
class CalendarFeeds(
    private val db: DataSource,
    private val random: SecureRandom = SecureRandom(),
) {
    fun token(user: UUID): String? =
        db.tx { c ->
            c.prepareStatement("SELECT token FROM app.calendar_feed WHERE user_id = ?").use { st ->
                st.setObject(1, user)
                st.executeQuery().use { rs -> if (rs.next()) rs.getString(1) else null }
            }
        }

    /** A fresh token for [user]; the old one stops working. */
    fun renew(user: UUID): String {
        val bytes = ByteArray(TOKEN_BYTES).also(random::nextBytes)
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        db.tx { c ->
            c
                .prepareStatement(
                    """
                    INSERT INTO app.calendar_feed (user_id, token) VALUES (?, ?)
                    ON CONFLICT (user_id) DO UPDATE SET token = EXCLUDED.token, created_at = now()
                    """.trimIndent(),
                ).use {
                    it.setObject(1, user)
                    it.setString(2, token)
                    it.executeUpdate()
                }
        }
        return token
    }

    fun delete(user: UUID) {
        db.tx { c ->
            c.prepareStatement("DELETE FROM app.calendar_feed WHERE user_id = ?").use {
                it.setObject(1, user)
                it.executeUpdate()
            }
        }
    }

    fun userOf(token: String): UUID? =
        db.tx { c ->
            c.prepareStatement("SELECT user_id FROM app.calendar_feed WHERE token = ?").use { st ->
                st.setString(1, token)
                st.executeQuery().use { rs -> if (rs.next()) rs.getObject(1, UUID::class.java) else null }
            }
        }

    companion object {
        const val TOKEN_BYTES = 24

        /** What a feed needs to be built. */
        val COLLECTIONS = setOf(Collections.EVENT, Collections.TASK, Collections.COURSE, Collections.PREF)
    }
}

/**
 * The user's calendar as iCalendar (RFC 5545): sessions, exams and own events the user did not hide, and open
 * deadlines as short events ending at their due time. From [WINDOW_BACK_DAYS] ago to [WINDOW_AHEAD_DAYS] ahead.
 * A session's description links its rooms on NavigaTUM and lists the course's open tasks.
 */
object Ics {
    fun build(
        records: List<SyncRecord>,
        now: Long,
    ): String {
        val courses = records.filter { it.collection == Collections.COURSE }.mapNotNull { it.toCourseView() }.associateBy { it.id }
        val window = now - WINDOW_BACK_DAYS * DAY_MS until now + WINDOW_AHEAD_DAYS * DAY_MS
        val out = StringBuilder()
        out.line("BEGIN:VCALENDAR")
        out.line("VERSION:2.0")
        out.line("PRODID:-//UniPlaner//Calendar feed//EN")
        out.line("CALSCALE:GREGORIAN")
        out.line("X-WR-CALNAME:UniPlaner")
        out.line("REFRESH-INTERVAL;VALUE=DURATION:PT1H")
        val stamp = utc(now)
        val tasks = records.filter { it.collection == Collections.TASK }.mapNotNull { it.toTaskView() }
        // Open tasks per course, soonest first; ones overdue for weeks are left out, as in the app's summaries.
        val todo =
            tasks
                .filter { t -> !t.done && t.courseId != null && t.due.let { it == null || it >= now - OVERDUE_WINDOW_MS } }
                .sortedWith(compareBy(nullsLast()) { it.due })
                .groupBy { it.courseId }
        visibleEvents(records, courses, window)
            .forEach { out.event(it, it.courseId?.let(courses::get), todo[it.courseId].orEmpty(), stamp) }
        tasks
            .filter { t -> !t.done && t.due.let { it != null && it in window } }
            .sortedBy { it.due }
            .forEach { out.deadline(it, it.courseId?.let(courses::get)?.title ?: it.courseName, stamp) }
        out.line("END:VCALENDAR")
        return out.toString()
    }

    /** Events in [window] that neither the event, its series (hidden in the calendar prefs) nor its course hides, earliest first. */
    private fun visibleEvents(
        records: List<SyncRecord>,
        courses: Map<String, CourseView>,
        window: LongRange,
    ): List<EventView> {
        val hidden =
            records
                .firstOrNull { it.collection == Collections.PREF && it.id == Prefs.CALENDAR }
                ?.user
                ?.tags()
                .orEmpty()
                .filter { it.startsWith(Prefs.SERIES) }
                .map { it.removePrefix(Prefs.SERIES) }
                .toSet()
        return records
            .filter { it.collection == Collections.EVENT }
            .mapNotNull { it.toEventView() }
            .filter { e ->
                !e.hidden &&
                    e.series !in hidden &&
                    e.courseId?.let(courses::get)?.hidden != true &&
                    e.source.end > window.first &&
                    e.source.start < window.last
            }.sortedBy { it.source.start }
    }

    private fun StringBuilder.event(
        e: EventView,
        course: CourseView?,
        todo: List<TaskView>,
        stamp: String,
    ) {
        val s = e.source
        line("BEGIN:VEVENT")
        line("UID:${uid(e.id)}")
        line("DTSTAMP:$stamp")
        if (s.allDay) {
            line("DTSTART;VALUE=DATE:${date(s.start)}")
            line("DTEND;VALUE=DATE:${date(maxOf(s.end, s.start + DAY_MS))}")
        } else {
            line("DTSTART:${utc(s.start)}")
            line("DTEND:${utc(maxOf(s.end, s.start))}")
        }
        val prefix = if (s.kind == EventKind.EXAM) "Exam: " else ""
        line("SUMMARY:${text(prefix + s.title)}")
        s.location?.takeIf { it.isNotBlank() }?.let { line("LOCATION:${text(it)}") }
        val rooms =
            s
                .rooms()
                .mapNotNull { (name, code) -> code?.let { if (name == it) navigaTumUrl(it) else "$name: ${navigaTumUrl(it)}" } }
                .takeIf { it.isNotEmpty() }
                ?.joinToString("\n", prefix = "Rooms:\n")
        val tasks =
            todo
                .takeIf { it.isNotEmpty() }
                ?.let { list ->
                    val shown =
                        list.take(MAX_TASKS).joinToString("\n") { t ->
                            "• ${t.title}" + (t.due?.let { " (due ${dueText(it)})" } ?: "")
                        }
                    val more = if (list.size > MAX_TASKS) "\n+${list.size - MAX_TASKS} more" else ""
                    "Open tasks:\n$shown$more"
                }
        listOfNotNull(
            listOfNotNull(course?.title, s.description?.takeIf { it.isNotBlank() }).joinToString("\n").takeIf { it.isNotEmpty() },
            rooms,
            tasks,
        ).joinToString("\n\n")
            .takeIf { it.isNotEmpty() }
            ?.let { line("DESCRIPTION:${text(it)}") }
        s.url?.let { line("URL:${text(it)}") }
        line("END:VEVENT")
    }

    /** An open deadline as a short block that ends when it is due; transparent, so it does not mark the time busy. */
    private fun StringBuilder.deadline(
        t: TaskView,
        course: String?,
        stamp: String,
    ) {
        val due = t.due ?: return
        line("BEGIN:VEVENT")
        line("UID:${uid("due-" + t.id)}")
        line("DTSTAMP:$stamp")
        line("DTSTART:${utc(due - DEADLINE_BLOCK_MS)}")
        line("DTEND:${utc(due)}")
        line("SUMMARY:${text("Due: " + t.title)}")
        course?.let { line("DESCRIPTION:${text(it)}") }
        t.url?.let { line("URL:${text(it)}") }
        line("TRANSP:TRANSPARENT")
        line("END:VEVENT")
    }

    /** Escapes a TEXT value: backslash, semicolon, comma, newline. */
    fun text(s: String): String =
        s
            .replace("\\", "\\\\")
            .replace(";", "\\;")
            .replace(",", "\\,")
            .replace("\r\n", "\\n")
            .replace("\n", "\\n")

    /** Appends [content] folded at 75 octets (continuation lines start with a space) and ended with CRLF. */
    private fun StringBuilder.line(content: String) {
        var rest = content
        var first = true
        while (true) {
            val limit = if (first) LINE_OCTETS else LINE_OCTETS - 1
            val cut = cutAt(rest, limit)
            if (!first) append(' ')
            append(rest, 0, cut).append("\r\n")
            if (cut >= rest.length) return
            rest = rest.substring(cut)
            first = false
        }
    }

    /** The most characters of [s] that fit in [octets] UTF-8 bytes, without splitting a surrogate pair. */
    private fun cutAt(
        s: String,
        octets: Int,
    ): Int {
        var bytes = 0
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            val n = String(Character.toChars(cp)).toByteArray(Charsets.UTF_8).size
            if (bytes + n > octets) break
            bytes += n
            i += Character.charCount(cp)
        }
        return i
    }

    private fun uid(id: String) = "${id.replace(Regex("[^A-Za-z0-9:._-]"), "_")}@uniplaner"

    private fun utc(ms: Long) = UTC.format(Instant.ofEpochMilli(ms))

    private fun date(ms: Long) = DATE.format(Instant.ofEpochMilli(ms))

    private fun dueText(ms: Long) = DUE.format(Instant.ofEpochMilli(ms))

    private val UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)

    // All-day events are stored as local midnights; Europe/Berlin is the only zone TUM students need here.
    private val DATE = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(java.time.ZoneId.of("Europe/Berlin"))
    private val DUE =
        DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", java.util.Locale.ENGLISH).withZone(java.time.ZoneId.of("Europe/Berlin"))

    /** Open tasks listed in a session's description; the rest are counted. */
    private const val MAX_TASKS = 5
    private const val LINE_OCTETS = 75
    private const val DAY_MS = 86_400_000L
    private const val DEADLINE_BLOCK_MS = 15 * 60_000L
    const val WINDOW_BACK_DAYS = 30L
    const val WINDOW_AHEAD_DAYS = 240L
}
