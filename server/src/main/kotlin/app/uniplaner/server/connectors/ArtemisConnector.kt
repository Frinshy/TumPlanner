package app.uniplaner.server.connectors

import app.uniplaner.shared.model.Collections
import app.uniplaner.shared.model.ModelJson
import app.uniplaner.shared.model.Scoring
import app.uniplaner.shared.model.Source
import app.uniplaner.shared.model.TaskSource
import app.uniplaner.shared.model.UnitSource
import app.uniplaner.shared.model.UserFields
import app.uniplaner.shared.model.encodeSource
import app.uniplaner.shared.model.sourceAs
import app.uniplaner.shared.sync.SyncRecord
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.OffsetDateTime
import kotlin.math.roundToLong
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Artemis (artemis.tum.de, 10.7). One call, `GET /api/course/courses/for-dashboard`, returns the courses with their
 * exercises, the user's participations, submissions and results. Paths and fields checked against
 * `ls1intum/Artemis` tag `10.7` and the live server on 2026-11-23. Every DTO is `NON_EMPTY`, so
 * any field may be missing.
 *
 * The secret is the `jwt` session cookie. Artemis rotates remember-me and passkey sessions on use and sends the
 * new cookie back; that one replaces the stored secret. Never send cookie and bearer token together: Artemis
 * rejects that.
 *
 * Emits one `task` per released exercise and one `unit` per released lecture unit (slides, texts, links; exercise
 * units are already tasks). Lectures come from `GET /api/lecture/courses/{id}/lectures-for-overview` and
 * `GET /api/lecture/lectures/{id}/details`, checked against the live server on 2026-11-23. A completed mark set in
 * the app goes back with `POST /api/lecture/lectures/{l}/lecture-units/{u}/completion?completed=`. Courses stay
 * TUMonline's; tasks and units link to them by name.
 */
class ArtemisConnector(
    private val http: HttpClient,
    private val base: String = BASE,
    private val now: () -> Long = System::currentTimeMillis,
) : Connector {
    override val source = Source.ARTEMIS
    override val interval: Duration = 30.minutes
    override val version = 3
    override val writeBack = mapOf(Collections.UNIT to setOf(UserFields.COMPLETED))

    override fun normalize(secret: String) = SessionCookie.normalize(secret)

    override fun validate(secret: String): String? = SessionCookie.problem(secret, now())

    override suspend fun sync(secret: String): SyncOutput {
        val cookie = SessionCookie.normalize(secret)
        SessionCookie.requireLive(cookie, "Artemis", now())
        val res = request(cookie, "/api/course/courses/for-dashboard")
        val dashboard = ModelJson.decodeFromString(Dashboard.serializer(), body(res))
        val courses = dashboard.courses.map { it.course }
        val units = courses.flatMap { units(cookie, it) }.toMap()
        return SyncOutput(
            mapOf(
                Collections.TASK to tasks(dashboard, now()).mapValues { encodeSource(TaskSource.serializer(), it.value) },
                Collections.UNIT to units.mapValues { encodeSource(UnitSource.serializer(), it.value) },
            ),
            secret = SessionCookie.renewed(res),
            // Many courses publish no lectures on Artemis.
            mayBeEmpty = if (courses.isNotEmpty()) setOf(Collections.UNIT) else emptySet(),
        )
    }

    override suspend fun writeBack(
        secret: String,
        records: List<SyncRecord>,
    ): Set<String> {
        val cookie = SessionCookie.normalize(secret)
        SessionCookie.requireLive(cookie, "Artemis", now())
        val done = mutableSetOf<String>()
        val marks =
            records.mapNotNull { r ->
                val unit = r.sourceAs(UnitSource.serializer())
                val completed =
                    r.user.fields[UserFields.COMPLETED]
                        ?.value
                        ?.jsonPrimitive
                        ?.booleanOrNull
                if (unit == null || completed == null) null else Triple(r.id, unit, completed)
            }
        for ((id, unit, completed) in marks) {
            val res =
                http.post("$base/api/lecture/lectures/${unit.lectureId}/lecture-units/${unit.unitId}/completion") {
                    header(HttpHeaders.Cookie, SessionCookie.header(cookie))
                    parameter("completed", completed)
                }
            check(res)
            done += id
        }
        return done
    }

    /** The student version of a slides unit's PDF, as Artemis' own lecture page loads it. */
    suspend fun unitFile(
        secret: String,
        unitId: Long,
    ): ByteArray {
        val cookie = SessionCookie.normalize(secret)
        SessionCookie.requireLive(cookie, "Artemis", now())
        val res = request(cookie, "/api/core/files/attachments/attachment-video-units/$unitId/student/slides.pdf", json = false)
        val bytes = res.bodyAsBytes()
        check(bytes.size <= MAX_FILE) { "Artemis: file too large" }
        return bytes
    }

    /** Released units of the course's lectures that have started (or start within a week). */
    private suspend fun units(
        cookie: String,
        course: Course,
    ): List<Pair<String, UnitSource>> {
        val lectures =
            JSON.decodeFromString<List<LectureOverview>>(body(request(cookie, "/api/lecture/courses/${course.id}/lectures-for-overview")))
        val soon = now() + LOOKAHEAD_MS
        return lectures
            .filter { !it.isTutorialLecture && (time(it.startDate) ?: 0) <= soon }
            .flatMap { l ->
                val details = JSON.decodeFromString<LectureDetails>(body(request(cookie, "/api/lecture/lectures/${l.id}/details")))
                details.lectureUnits
                    .filter { it.visibleToStudents != false && it.type != "exercise" && (time(it.releaseDate) ?: 0) <= now() }
                    .map { u -> "$UNIT_PREFIX${u.id}" to unitSource(course, details, u) }
            }
    }

    private fun unitSource(
        course: Course,
        l: LectureDetails,
        u: LectureUnit,
    ): UnitSource {
        val pdf = u.attachment?.takeIf { it.attachmentType == "FILE" && it.link.orEmpty().endsWith(".pdf", ignoreCase = true) }
        val kind =
            when {
                pdf != null -> UnitSource.Kind.SLIDES
                u.type == "text" -> UnitSource.Kind.TEXT
                u.type == "online" -> UnitSource.Kind.LINK
                !u.videoSource.isNullOrBlank() -> UnitSource.Kind.VIDEO
                else -> UnitSource.Kind.OTHER
            }
        return UnitSource(
            origin = Source.ARTEMIS,
            title = u.name.ifBlank { l.title },
            kind = kind,
            lectureId = l.id,
            unitId = u.id,
            lectureTitle = l.title,
            lectureStart = time(l.startDate),
            lectureEnd = time(l.endDate),
            release = time(u.releaseDate),
            courseName = course.title,
            url = "$base/courses/${course.id}/lectures/${l.id}",
            file = pdf != null,
            pages = pdf?.displayPageNumbers?.size?.takeIf { it > 0 },
            link =
                (
                    u.source ?: u.videoSource ?: u.attachment?.link?.takeIf {
                        u.attachment.attachmentType == "URL"
                    }
                )?.takeIf { it.startsWith("https://") },
            completed = u.completed == true,
        )
    }

    private suspend fun request(
        cookie: String,
        path: String,
        json: Boolean = true,
    ): HttpResponse {
        val res =
            http.get("$base$path") {
                header(HttpHeaders.Cookie, SessionCookie.header(cookie))
                if (json) header(HttpHeaders.Accept, "application/json")
            }
        check(res)
        return res
    }

    private suspend fun body(res: HttpResponse): String {
        val text = res.bodyAsText()
        check(text.length <= MAX_BODY) { "Artemis: response too large" }
        return text
    }

    private fun check(res: HttpResponse) {
        when {
            res.status == HttpStatusCode.Unauthorized ->
                throw NeedsReauth("Artemis session ended; log in there again")
            res.status.value !in OK -> error("Artemis: HTTP ${res.status.value}")
        }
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
                        points = e.maxPoints,
                        scoring =
                            when (e.includedInOverallScore) {
                                "INCLUDED_AS_BONUS" -> Scoring.BONUS
                                "NOT_INCLUDED" -> Scoring.UNGRADED
                                else -> Scoring.GRADED
                            },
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
        val includedInOverallScore: String? = null,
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

    @Serializable
    data class LectureOverview(
        val id: Long,
        val startDate: String? = null,
        val isTutorialLecture: Boolean = false,
    )

    @Serializable
    data class LectureDetails(
        val id: Long,
        val title: String = "",
        val startDate: String? = null,
        val endDate: String? = null,
        val lectureUnits: List<LectureUnit> = emptyList(),
    )

    @Serializable
    data class LectureUnit(
        val id: Long,
        val name: String = "",
        val type: String? = null,
        val releaseDate: String? = null,
        val completed: Boolean? = null,
        val visibleToStudents: Boolean? = null,
        val attachment: Attachment? = null,
        val videoSource: String? = null,
        val source: String? = null,
    )

    @Serializable
    data class Attachment(
        val link: String? = null,
        val attachmentType: String? = null,
        val displayPageNumbers: List<Int> = emptyList(),
    )

    companion object {
        const val BASE = "https://artemis.tum.de"
        const val PREFIX = "artemis:"
        const val UNIT_PREFIX = "artemis-unit:"
        private const val MAX_FILE = 200_000_000
        private const val LOOKAHEAD_MS = 7 * 86_400_000L
        private val JSON = Json(ModelJson) { coerceInputValues = true }
        private const val MAX_BODY = 20_000_000
        private const val PERCENT = 100.0
        private val OK = 200..299

        /** ISO-8601 with `Z` or an offset. */
        fun time(s: String?): Long? = s?.let { runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }

        private fun round2(x: Double) = (x * PERCENT).roundToLong() / PERCENT
    }
}
