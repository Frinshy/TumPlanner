package app.uniplaner.data

import app.uniplaner.shared.model.CourseView
import app.uniplaner.shared.model.EventView
import app.uniplaner.shared.model.TaskView
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * What a home-screen widget shows, written by the app after every refresh so the widget never needs the app (or
 * the network) running: the sessions of the next days and the nearest open deadlines. The widget picks "now" and
 * "next" itself when it draws, so a feed written in the morning is still right in the afternoon.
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
    )

    data class Deadline(
        val title: String,
        val due: Long,
        val course: String?,
    )

    data class Feed(
        val sessions: List<Session>,
        val deadlines: List<Deadline>,
    )

    fun encode(
        events: List<EventView>,
        tasks: List<TaskView>,
        courses: List<CourseView>,
        now: Long,
    ): String {
        val short = courses.associate { it.id to it.short }
        val sessions =
            events
                .filter { it.visible && !it.source.allDay && it.source.end > now && it.source.start < now + HORIZON_MS }
                .sortedBy { it.source.start }
                .take(MAX_SESSIONS)
        val deadlines =
            tasks
                .filter { !it.done && it.due != null && it.due!! > now - OVERDUE_MS }
                .sortedBy { it.due }
                .take(MAX_DEADLINES)
        val json =
            buildJsonObject {
                put(
                    "sessions",
                    buildJsonArray {
                        sessions.forEach { e ->
                            add(
                                buildJsonObject {
                                    put("title", e.source.title)
                                    put("start", e.source.start)
                                    put("end", e.source.end)
                                    e.source.location?.let { put("place", it) }
                                    e.courseId?.let(short::get)?.let { put("course", it) }
                                },
                            )
                        }
                    },
                )
                put(
                    "deadlines",
                    buildJsonArray {
                        deadlines.forEach { t ->
                            add(
                                buildJsonObject {
                                    put("title", t.title)
                                    put("due", t.due!!)
                                    (t.courseId?.let(short::get) ?: t.courseName)?.let { put("course", it) }
                                },
                            )
                        }
                    },
                )
            }
        return json.toString()
    }

    /** Null for a missing or unreadable feed. */
    fun decode(text: String?): Feed? =
        runCatching {
            val o = Json.parseToJsonElement(text ?: return null).jsonObject

            fun JsonObject.str(k: String) = this[k]?.jsonPrimitive?.content

            fun JsonObject.long(k: String) = this[k]?.jsonPrimitive?.longOrNull
            Feed(
                o["sessions"]?.jsonArray.orEmpty().mapNotNull { e ->
                    val s = e.jsonObject
                    Session(
                        s.str("title") ?: return@mapNotNull null,
                        s.long("start") ?: 0,
                        s.long("end") ?: 0,
                        s.str("place"),
                        s.str("course"),
                    )
                },
                o["deadlines"]?.jsonArray.orEmpty().mapNotNull { e ->
                    val d = e.jsonObject
                    Deadline(d.str("title") ?: return@mapNotNull null, d.long("due") ?: 0, d.str("course"))
                },
            )
        }.getOrNull()

    private const val HORIZON_MS = 7 * 24 * 3_600_000L

    /** Deadlines just missed still show for a day, marked overdue. */
    private const val OVERDUE_MS = 24 * 3_600_000L
    private const val MAX_SESSIONS = 20
    private const val MAX_DEADLINES = 8
}
