package app.uniplaner.server.connectors

import app.uniplaner.shared.model.Collections
import app.uniplaner.shared.model.EventKind
import app.uniplaner.shared.model.EventSource
import app.uniplaner.shared.model.Source
import app.uniplaner.shared.model.TaskSource
import app.uniplaner.shared.model.encodeSource
import io.ktor.client.HttpClient
import io.ktor.http.Url
import kotlinx.serialization.json.JsonObject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/**
 * Artemis through its calendar subscriptions, one per course (Artemis: course, Calendar, Subscribe). No login
 * session: each URL carries Artemis' own subscription token, so UniPlaner never holds an Artemis session.
 * The secret is the list of URLs, one per line.
 *
 * Summaries look like `<course> <type> | <title>`, exercises with a prefix such as `Due: ` (German: `Abgabefrist: `);
 * checked against `ls1intum/Artemis` `CalendarSubscriptionService` on 2026-11-24. Exercise due dates become tasks,
 * exams and the user's tutorial sessions become events. Lectures are skipped: TUMonline already has them.
 */
class ArtemisConnector(
    private val http: HttpClient,
) : Connector {
    override val source = Source.ARTEMIS
    override val interval: Duration = 2.hours
    override val version = 4

    override fun normalize(secret: String) = urls(secret).joinToString("\n")

    override fun validate(secret: String): String? {
        val urls = urls(secret)
        return when {
            urls.isEmpty() -> "paste at least one Artemis calendar link"
            urls.size > MAX_URLS -> "at most $MAX_URLS calendar links"
            else -> urls.firstNotNullOfOrNull { url -> problem(url)?.let { "$url: $it" } }
        }
    }

    private fun problem(url: String): String? =
        checkUrl(url, HOST, PATH) ?: "not a course calendar link (…/courses/<id>/calendar-events-ics?token=…)".takeIf {
            courseId(url) == null
        }

    override suspend fun sync(secret: String): SyncOutput {
        // Also catches a session cookie stored by older versions.
        validate(secret)?.let { throw NeedsReauth("Artemis: $it; paste the course calendar links") }
        val tasks = mutableMapOf<String, JsonObject>()
        val events = mutableMapOf<String, JsonObject>()
        for (url in urls(secret)) {
            val out = map(courseId(url).orEmpty(), Ical.parse(http.fetchText(url)))
            tasks += out.getValue(Collections.TASK)
            events += out.getValue(Collections.EVENT)
        }
        return SyncOutput(
            // UNIT: clears lecture units synced by the old session connector.
            mapOf(Collections.TASK to tasks, Collections.EVENT to events, Collections.UNIT to emptyMap()),
            mayBeEmpty = setOf(Collections.TASK, Collections.EVENT, Collections.UNIT),
        )
    }

    fun map(
        courseId: String,
        events: List<IcalEvent>,
    ): Map<String, Map<String, JsonObject>> =
        events
            .mapNotNull { e -> record(courseId, e)?.let { (collection, json) -> Triple(collection, "$PREFIX${e.uid}", json) } }
            .groupBy({ it.first }, { it.second to it.third })
            .mapValues { it.value.toMap() }
            .let { mapOf(Collections.TASK to it[Collections.TASK].orEmpty(), Collections.EVENT to it[Collections.EVENT].orEmpty()) }

    /** The collection and source of one calendar entry, or null for entries we skip. */
    private fun record(
        courseId: String,
        e: IcalEvent,
    ): Pair<String, JsonObject>? {
        val (course, type, rest) = SUMMARY.find(e.summary)?.destructured ?: return null
        return when (type) {
            "Exercise", "Aufgabe" ->
                DUE.firstOrNull { rest.startsWith(it) }?.let { prefix ->
                    val task =
                        TaskSource(
                            Source.ARTEMIS,
                            rest.removePrefix(prefix),
                            due = e.start,
                            courseName = course,
                            url = url(courseId, "/exercises"),
                        )
                    Collections.TASK to encodeSource(TaskSource.serializer(), task)
                }
            "Exam", "Klausur", "Tutorial", "Tutorium" ->
                if (EXAM_EXTRAS.any { rest.startsWith(it) }) {
                    null
                } else {
                    val kind = if (type == "Exam" || type == "Klausur") EventKind.EXAM else EventKind.TUTORIAL
                    val event =
                        EventSource(
                            Source.ARTEMIS,
                            rest,
                            e.start,
                            e.end,
                            kind = kind,
                            location = e.location,
                            courseName = course,
                            url = url(courseId),
                        )
                    Collections.EVENT to encodeSource(EventSource.serializer(), event)
                }
            else -> null
        }
    }

    private fun url(
        courseId: String,
        path: String = "",
    ) = "https://$HOST/courses/$courseId$path"

    companion object {
        const val PREFIX = "artemis:"
        private const val HOST = "artemis.tum.de"
        private const val PATH = "/api/calendar/courses/"
        private const val MAX_URLS = 30
        private val COURSE_ID = Regex("""^/api/calendar/courses/(\d+)/calendar-events-ics$""")
        private val SUMMARY = Regex("""^(.*?) (Exercise|Aufgabe|Lecture|Vorlesung|Tutorial|Tutorium|Exam|Klausur) \| (.*)$""")
        private val DUE = listOf("Due: ", "Abgabefrist: ")

        // Result release and review dates are not the exam itself.
        private val EXAM_EXTRAS =
            listOf(
                "Results Release: ",
                "Veröffentlichung Ergebnisse: ",
                "Review Start: ",
                "Einsicht Start: ",
                "Review End: ",
                "Einsicht Ende: ",
            )

        fun urls(secret: String): List<String> = secret.split(Regex("\\s+")).filter { it.isNotBlank() }.distinct()

        private fun courseId(url: String): String? =
            runCatching { Url(url).encodedPath }.getOrNull()?.let { COURSE_ID.find(it)?.groupValues?.get(1) }
    }
}
