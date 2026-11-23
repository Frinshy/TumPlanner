package app.uniplaner.server.connectors

import app.uniplaner.shared.model.Collections
import app.uniplaner.shared.model.ModelJson
import app.uniplaner.shared.model.Source
import app.uniplaner.shared.model.TaskSource
import app.uniplaner.shared.model.encodeSource
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.Serializable
import java.time.OffsetDateTime
import kotlin.math.roundToLong
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Artemis (artemis.tum.de, 10.7). One call, `GET /api/course/courses/for-dashboard`, returns the courses with their
 * exercises, the user's participations, submissions and results. Paths and fields checked against
 * `ls1intum/Artemis` tag `10.7` on 2026-11-23; not yet against the live server. Every DTO is `NON_EMPTY`, so
 * any field may be missing.
 *
 * The secret is the `jwt` session cookie. Artemis rotates remember-me and passkey sessions on use and sends the
 * new cookie back; that one replaces the stored secret. Never send cookie and bearer token together: Artemis
 * rejects that.
 *
 * Emits one `task` per released exercise. Courses stay TUMonline's; tasks link to them by name.
 */
class ArtemisConnector(
    private val http: HttpClient,
    private val base: String = BASE,
    private val now: () -> Long = System::currentTimeMillis,
) : Connector {
    override val source = Source.ARTEMIS
    override val interval: Duration = 30.minutes

    override fun normalize(secret: String) = SessionCookie.normalize(secret)

    override fun validate(secret: String): String? = SessionCookie.problem(secret, now())

    override suspend fun sync(secret: String): SyncOutput {
        val cookie = SessionCookie.normalize(secret)
        SessionCookie.requireLive(cookie, "Artemis", now())
        val res =
            http.get("$base/api/course/courses/for-dashboard") {
                header(HttpHeaders.Cookie, SessionCookie.header(cookie))
                header(HttpHeaders.Accept, "application/json")
            }
        when {
            res.status == HttpStatusCode.Unauthorized || res.status == HttpStatusCode.Forbidden ->
                throw NeedsReauth("Artemis session ended; log in there again and paste the new cookie")
            res.status.value !in OK -> error("Artemis: HTTP ${res.status.value}")
        }
        val text = res.bodyAsText()
        check(text.length <= MAX_BODY) { "Artemis: response too large" }
        val dashboard = ModelJson.decodeFromString(Dashboard.serializer(), text)
        return SyncOutput(
            mapOf(Collections.TASK to tasks(dashboard, now()).mapValues { encodeSource(TaskSource.serializer(), it.value) }),
            secret = SessionCookie.renewed(res),
        )
    }

    /** Released exercises as tasks, keyed `artemis:<exerciseId>`. */
    fun tasks(
        d: Dashboard,
        now: Long,
    ): Map<String, TaskSource> =
        d.courses
            .flatMap { entry -> entry.course.exercises.map { entry.course to it } }
            .filter { (_, e) -> (time(e.releaseDate) ?: time(e.startDate) ?: 0) <= now }
            .associate { (c, e) ->
                val p = e.studentParticipations.firstOrNull()
                val result =
                    p
                        ?.submissions
                        ?.flatMap { it.results }
                        ?.filter { it.score != null }
                        ?.maxByOrNull { time(it.completionDate) ?: 0 }
                val submitted = p != null && (p.hasSubmitted == true || p.submissions.any { it.submitted == true })
                "$PREFIX${e.id}" to
                    TaskSource(
                        origin = Source.ARTEMIS,
                        title = e.title.ifBlank { "Exercise ${e.id}" },
                        due = time(p?.individualDueDate) ?: time(e.dueDate),
                        courseName = c.title,
                        url = "$base/courses/${c.id}/exercises/${e.id}",
                        submitted = submitted,
                        // Artemis scores are percent of the exercise's points.
                        score = result?.score?.let { s -> e.maxPoints?.let { round2(s * it / PERCENT) } ?: s },
                        maxScore = e.maxPoints.takeIf { result != null && it != null },
                    )
            }

    @Serializable
    data class Dashboard(
        val courses: List<CourseEntry> = emptyList(),
    )

    @Serializable
    data class CourseEntry(
        val course: Course,
    )

    @Serializable
    data class Course(
        val id: Long,
        val title: String = "",
        val shortName: String? = null,
        val exercises: List<Exercise> = emptyList(),
    )

    @Serializable
    data class Exercise(
        val id: Long,
        val title: String = "",
        val type: String? = null,
        val maxPoints: Double? = null,
        val releaseDate: String? = null,
        val startDate: String? = null,
        val dueDate: String? = null,
        val studentParticipations: List<Participation> = emptyList(),
    )

    @Serializable
    data class Participation(
        val individualDueDate: String? = null,
        val hasSubmitted: Boolean? = null,
        val submissions: List<Submission> = emptyList(),
    )

    @Serializable
    data class Submission(
        val submitted: Boolean? = null,
        val results: List<Result> = emptyList(),
    )

    @Serializable
    data class Result(
        val completionDate: String? = null,
        val score: Double? = null,
    )

    companion object {
        const val BASE = "https://artemis.tum.de"
        const val PREFIX = "artemis:"
        private const val MAX_BODY = 20_000_000
        private const val PERCENT = 100.0
        private val OK = 200..299

        /** ISO-8601 with `Z` or an offset. */
        fun time(s: String?): Long? = s?.let { runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }

        private fun round2(x: Double) = (x * PERCENT).roundToLong() / PERCENT
    }
}
