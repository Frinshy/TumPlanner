package app.tumplanner.server.connectors

import app.tumplanner.shared.model.Collections
import app.tumplanner.shared.model.EventKind
import app.tumplanner.shared.model.EventSource
import app.tumplanner.shared.model.Source
import app.tumplanner.shared.model.TaskSource
import app.tumplanner.shared.model.encodeSource
import io.ktor.client.HttpClient
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/**
 * Moodle deadlines from the official calendar export (Moodle: Calendar, Export calendar).
 * No scraping: the export URL carries its own auth token. Each event becomes a task.
 */
class MoodleIcalConnector(
    private val http: HttpClient,
) : Connector {
    override val source = Source.MOODLE
    override val interval: Duration = 2.hours

    override fun validate(secret: String) = checkUrl(secret, "www.moodle.tum.de", "/calendar/export_execute.php")

    override suspend fun sync(secret: String): SyncOutput = map(Ical.parse(http.fetchText(secret.trim())))

    fun map(events: List<IcalEvent>): SyncOutput {
        val tasks =
            events.associate { e ->
                "moodle:${e.uid}" to
                    encodeSource(
                        TaskSource.serializer(),
                        TaskSource(
                            origin = Source.MOODLE,
                            title = e.summary,
                            due = e.end,
                            courseName = e.categories.firstOrNull(),
                            url = e.url,
                        ),
                    )
            }
        return SyncOutput(mapOf(Collections.TASK to tasks))
    }
}

/**
 * TUMonline calendar through its personal iCal feed (calendar, "Veröffentlichen"). Fallback for the token API.
 * TUMonline repeats one slot once per room; those copies are merged into one event with all rooms.
 */
class TumOnlineIcalConnector(
    private val http: HttpClient,
) : Connector {
    override val source = Source.TUMONLINE
    override val interval: Duration = 3.hours

    override fun validate(secret: String) = checkUrl(secret, "campus.tum.de", "/tumonline")

    override suspend fun sync(secret: String): SyncOutput = map(Ical.parse(http.fetchText(secret.trim())))

    fun map(events: List<IcalEvent>): SyncOutput {
        val slots =
            events
                .filter { it.status != "CANCELLED" }
                .groupBy { Triple(it.summary, it.start, it.end) }
                .values
                .map { group -> group.sortedBy { it.uid } }
        val out =
            slots.associate { group ->
                val e = group.first()
                val (name, kind) = parseTitle(e.summary)
                "tumonline:${e.uid}" to
                    encodeSource(
                        EventSource.serializer(),
                        EventSource(
                            origin = Source.TUMONLINE,
                            title = name,
                            start = e.start,
                            end = e.end,
                            allDay = e.allDay,
                            kind = kind,
                            location =
                                group
                                    .mapNotNull { it.location }
                                    .distinct()
                                    .joinToString(" · ")
                                    .ifEmpty { null },
                            description = e.description,
                            courseName = name,
                            url = e.url,
                        ),
                    )
            }
        return SyncOutput(mapOf(Collections.EVENT to out))
    }

    companion object {
        // TUMonline appends the course type ("VO", "UE", ...) to the title (seen in the token API's calendar, spike 3).
        private val TYPE_SUFFIX = Regex("""^(.*?)[\s,]+(VO|VI|UE|ZU|TT|PR|SE|PS|HS|KO|Tutorium|Übung|Vorlesung)\s*$""")

        fun parseTitle(summary: String): Pair<String, EventKind> {
            val lower = summary.lowercase()
            if ("klausur" in lower || "prüfung" in lower || "exam" in lower) return summary to EventKind.EXAM
            val m = TYPE_SUFFIX.find(summary) ?: return summary to EventKind.OTHER
            val kind =
                when (m.groupValues[2]) {
                    "VO", "VI", "Vorlesung" -> EventKind.LECTURE
                    "UE", "ZU", "TT", "Tutorium", "Übung" -> EventKind.TUTORIAL
                    else -> EventKind.OTHER
                }
            return m.groupValues[1].trim() to kind
        }
    }
}
