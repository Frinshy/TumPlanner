package app.tumplanner.server.connectors

import app.tumplanner.shared.model.Collections
import app.tumplanner.shared.model.EventKind
import app.tumplanner.shared.model.EventSource
import app.tumplanner.shared.model.Source
import app.tumplanner.shared.model.TaskSource
import app.tumplanner.shared.model.encodeSource
import io.ktor.client.HttpClient
import io.ktor.http.Url
import kotlinx.serialization.json.JsonObject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/**
 * Artemis through its calendar subscriptions, one per course (Artemis: course, Calendar, Subscribe). No login
 * session: each URL carries Artemis' own subscription token, so TumPlanner never holds an Artemis session.
 * The secret has one line per course, `<course record id> <url>`, set from the course's settings in the app. Tasks
 * and events get that course id, so they land in the right course without name matching. A bare `<url>` line
 * (older versions) still syncs and is matched by name.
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
    override val version = 5

    override fun normalize(secret: String) = format(links(secret))

    override fun validate(secret: String): String? {
        val links = links(secret)
        return when {
            links.isEmpty() -> "add an Artemis calendar link to at least one course"
            links.size > MAX_URLS -> "at most $MAX_URLS calendar links"
            else -> links.firstNotNullOfOrNull { problem(it.url)?.let { p -> "${it.url}: $p" } }
        }
    }

    /** Why [url] is not a course calendar link, or null when it is. */
    fun problem(url: String): String? =
        checkUrl(url, HOST, PATH) ?: "not a course calendar link (…/courses/<id>/calendar-events-ics?token=…)".takeIf {
            artemisId(url) == null
        }

    /** [secret] with [courseId]'s link set to [url], or removed when [url] is null. Drops lines that are not links. */
    fun withCourse(
        secret: String?,
        courseId: String,
        url: String?,
    ): String {
        val link = url?.trim()
        // A link moved to another course leaves the old one.
        val kept = links(secret.orEmpty()).filter { it.courseId != courseId && it.url != link && problem(it.url) == null }
        return format(if (link == null) kept else kept + Link(courseId, link))
    }

    /** Course record id to its Artemis course page, for linked courses. Not secret: no token in it. */
    fun courses(secret: String): Map<String, String> =
        links(secret).mapNotNull { l -> l.courseId?.let { c -> artemisId(l.url)?.let { c to url(it) } } }.toMap()

    override suspend fun sync(secret: String): SyncOutput {
        // Also catches a session cookie stored by older versions.
        validate(secret)?.let { throw NeedsReauth("Artemis: $it; add the calendar links in each course's settings") }
        val tasks = mutableMapOf<String, JsonObject>()
        val events = mutableMapOf<String, JsonObject>()
        for (link in links(secret)) {
            val out = map(artemisId(link.url).orEmpty(), Ical.parse(http.fetchText(link.url)), link.courseId)
            tasks += out.getValue(Collections.TASK)
            events += out.getValue(Collections.EVENT)
        }
        return SyncOutput(
            // UNIT: clears lecture units synced by the old session connector.
            mapOf(Collections.TASK to tasks, Collections.EVENT to events, Collections.UNIT to emptyMap()),
            mayBeEmpty = setOf(Collections.TASK, Collections.EVENT, Collections.UNIT),
        )
    }

    /** [artemisId]: the Artemis course, for links; [courseId]: the app's course record the user linked it to. */
    fun map(
        artemisId: String,
        events: List<IcalEvent>,
        courseId: String? = null,
    ): Map<String, Map<String, JsonObject>> =
        events
            .mapNotNull { e -> record(artemisId, courseId, e)?.let { (collection, json) -> Triple(collection, "$PREFIX${e.uid}", json) } }
            .groupBy({ it.first }, { it.second to it.third })
            .mapValues { it.value.toMap() }
            .let { mapOf(Collections.TASK to it[Collections.TASK].orEmpty(), Collections.EVENT to it[Collections.EVENT].orEmpty()) }

    /** The collection and source of one calendar entry, or null for entries we skip. */
    private fun record(
        artemisId: String,
        courseId: String?,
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
                            courseId = courseId,
                            courseName = course,
                            url = url(artemisId, "/exercises"),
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
                            courseId = courseId,
                            courseName = course,
                            url = url(artemisId),
                        )
                    Collections.EVENT to encodeSource(EventSource.serializer(), event)
                }
            else -> null
        }
    }

    private fun url(
        artemisId: String,
        path: String = "",
    ) = "https://$HOST/courses/$artemisId$path"

    /** One calendar link; [courseId] is null for bare links from older versions. */
    data class Link(
        val courseId: String?,
        val url: String,
    )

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

        /** Lines of `<course id> <url>` or a bare `<url>`; one link per course and URL, first wins. */
        fun links(secret: String): List<Link> =
            secret
                .lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { line ->
                    val url = line.substringAfterLast(' ').substringAfterLast('\t')
                    Link(line.removeSuffix(url).trim().ifEmpty { null }, url)
                }.distinctBy { it.courseId ?: it.url }
                .distinctBy { it.url }

        private fun format(links: List<Link>) = links.joinToString("\n") { l -> listOfNotNull(l.courseId, l.url).joinToString(" ") }

        private fun artemisId(url: String): String? =
            runCatching { Url(url).encodedPath }.getOrNull()?.let { COURSE_ID.find(it)?.groupValues?.get(1) }
    }
}
