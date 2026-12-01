package app.tumplanner.data

import app.tumplanner.shared.model.CourseView
import app.tumplanner.shared.model.EventKind
import app.tumplanner.shared.model.EventView
import app.tumplanner.shared.model.LectureView
import app.tumplanner.shared.model.TaskView
import app.tumplanner.shared.model.WidgetPrefs
import app.tumplanner.shared.model.dueWithin
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * What the home-screen widgets show, written by the app after every refresh so they never need the app (or the
 * network) running: the sessions of the next days, the nearest open deadlines, the coming exams and the recordings
 * still to watch. The widgets pick "now" and "next" themselves when they draw, so a feed written in the morning is
 * still right in the afternoon. Every item carries its id, so a tap can open it in the app ([Links]).
 */
object WidgetFeed {
    /** Blob the feed is stored in, next to the app's other files. */
    const val BLOB = "widget.json"

    data class Session(
        val title: String,
        val start: Long,
        val end: Long,
        val place: String?,
        val course: String?,
        val id: String? = null,
        val kind: EventKind = EventKind.OTHER,
    )

    data class Deadline(
        val title: String,
        val due: Long,
        val course: String?,
        val id: String? = null,
        val important: Boolean = false,
    )

    data class Recording(
        val title: String,
        val course: String?,
        val remainingMin: Int,
        val start: Long?,
    )

    data class Feed(
        val sessions: List<Session>,
        val deadlines: List<Deadline>,
        val exams: List<Session> = emptyList(),
        /** The oldest recordings still to watch, at most [WidgetPrefs.maxRecordings]; [backlogCount] counts all of them. */
        val backlog: List<Recording> = emptyList(),
        val backlogCount: Int = 0,
        val backlogMin: Int = 0,
        /** Times as "2:30 PM" ([app.tumplanner.shared.model.CalendarPrefs.hour12]); the widgets draw without the app. */
        val hour12: Boolean = false,
    )

    fun encode(
        events: List<EventView>,
        tasks: List<TaskView>,
        courses: List<CourseView>,
        now: Long,
        lectures: List<LectureView> = emptyList(),
        prefs: WidgetPrefs = WidgetPrefs(),
        hour12: Boolean = false,
    ): String {
        val short = courses.associate { it.id to it.short }
        val sessions =
            events
                .filter { it.visible && !it.source.allDay && it.source.end > now && it.source.start < now + prefs.days * DAY_MS }
                .sortedBy { it.source.start }
                .take(MAX_SESSIONS)
        val exams =
            events
                .filter {
                    it.visible &&
                        it.source.kind == EventKind.EXAM &&
                        it.source.end > now &&
                        it.source.start < now + prefs.examDays * DAY_MS
                }.sortedBy { it.source.start }
                .take(MAX_EXAMS)
        val deadlines =
            tasks
                .filter { it.dueWithin(now, Long.MAX_VALUE - now) } // no upper limit: the nearest ones, however far
                .sortedBy { it.due }
                .take(prefs.maxDeadlines)
        val backlog = lectures.filter { !it.watched }
        val json =
            buildJsonObject {
                put("sessions", buildJsonArray { sessions.forEach { add(session(it, short)) } })
                put("exams", buildJsonArray { exams.forEach { add(session(it, short)) } })
                put(
                    "deadlines",
                    buildJsonArray {
                        deadlines.forEach { t ->
                            add(
                                buildJsonObject {
                                    put("id", t.id)
                                    put("title", t.title)
                                    put("due", t.due!!)
                                    if (t.priority > 0) put("important", true)
                                    (t.courseId?.let(short::get) ?: t.courseName)?.let { put("course", it) }
                                },
                            )
                        }
                    },
                )
                if (hour12) put("hour12", true)
                put("backlogCount", backlog.size)
                put("backlogMin", backlog.sumOf { it.remainingMin })
                put(
                    "backlog",
                    buildJsonArray {
                        backlog.take(prefs.maxRecordings).forEach { l ->
                            add(
                                buildJsonObject {
                                    put("title", l.source.title)
                                    put("remainingMin", l.remainingMin)
                                    l.source.start?.let { put("start", it) }
                                    (l.courseId?.let(short::get) ?: l.source.courseName)?.let { put("course", it) }
                                },
                            )
                        }
                    },
                )
            }
        return json.toString()
    }

    private fun session(
        e: EventView,
        short: Map<String, String?>,
    ) = buildJsonObject {
        put("id", e.id)
        put("title", e.source.title)
        put("start", e.source.start)
        put("end", e.source.end)
        put("kind", e.source.kind.name)
        e.source.location?.let { put("place", it) }
        e.courseId?.let(short::get)?.let { put("course", it) }
    }

    /** Null for a missing or unreadable feed. Fields missing from a feed of an older version get their defaults. */
    fun decode(text: String?): Feed? =
        runCatching {
            val o = Json.parseToJsonElement(text ?: return null).jsonObject
            Feed(
                o.list("sessions", ::session),
                o.list("deadlines") { d ->
                    Deadline(
                        d.str("title") ?: return@list null,
                        d.long("due") ?: 0,
                        d.str("course"),
                        d.str("id"),
                        d["important"]?.jsonPrimitive?.booleanOrNull == true,
                    )
                },
                o.list("exams", ::session),
                o.list("backlog") { l ->
                    Recording(l.str("title") ?: return@list null, l.str("course"), l.int("remainingMin") ?: 0, l.long("start"))
                },
                o.int("backlogCount") ?: 0,
                o.int("backlogMin") ?: 0,
                o["hour12"]?.jsonPrimitive?.booleanOrNull == true,
            )
        }.getOrNull()

    private fun session(s: JsonObject): Session? =
        Session(
            s.str("title") ?: return null,
            s.long("start") ?: 0,
            s.long("end") ?: 0,
            s.str("place"),
            s.str("course"),
            s.str("id"),
            EventKind.entries.firstOrNull { it.name == s.str("kind") } ?: EventKind.OTHER,
        )

    private fun <T> JsonObject.list(
        key: String,
        item: (JsonObject) -> T?,
    ): List<T> = this[key]?.jsonArray.orEmpty().mapNotNull { item(it.jsonObject) }

    private fun JsonObject.str(k: String) = this[k]?.jsonPrimitive?.content

    private fun JsonObject.long(k: String) = this[k]?.jsonPrimitive?.longOrNull

    private fun JsonObject.int(k: String) = this[k]?.jsonPrimitive?.intOrNull

    private const val DAY_MS = 24 * 3_600_000L
    private const val MAX_SESSIONS = 40
    private const val MAX_EXAMS = 6
}
