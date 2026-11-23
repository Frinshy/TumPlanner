package app.uniplaner.server.connectors

import app.uniplaner.shared.model.Collections
import app.uniplaner.shared.model.LectureSource
import app.uniplaner.shared.model.ModelJson
import app.uniplaner.shared.model.Source
import app.uniplaner.shared.model.UserFields
import app.uniplaner.shared.model.encodeSource
import app.uniplaner.shared.model.sourceAs
import app.uniplaner.shared.sync.SyncRecord
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * TUM Live (GoCast), API v2 under `/api/v2`, JSON via grpc-gateway (lowerCamelCase, zero values always sent).
 * Paths and fields checked against `TUM-Dev/gocast` branch `dev` (`apiv2/server/apiv2.proto`) on 2026-11-23;
 * not yet against the live server.
 *
 * The secret is the `jwt` session cookie from live.rbg.tum.de. It lasts 7 days and is not renewed by use,
 * so the connector goes to `NEEDS_REAUTH` about once a week.
 *
 * Emits one `lecture` record per recording of the current semester's enrolled courses, with TUM Live's own
 * progress and watched mark. A watched mark set in the app is sent back with `PATCH /progress/{id}`.
 */
class TumLiveConnector(
    private val http: HttpClient,
    private val base: String = BASE,
    private val now: () -> Long = System::currentTimeMillis,
) : Connector {
    override val source = Source.TUMLIVE
    override val interval: Duration = 30.minutes
    override val writeBack = mapOf(Collections.LECTURE to setOf(UserFields.WATCHED))

    override fun normalize(secret: String) = SessionCookie.normalize(secret)

    override fun validate(secret: String): String? = SessionCookie.problem(secret, now())

    override suspend fun sync(secret: String): SyncOutput {
        val cookie = SessionCookie.normalize(secret)
        SessionCookie.requireLive(cookie, "TUM Live", now())
        val enrolled = get<Courses>(cookie, "/courses/enrolled").courses
        val lectures = mutableMapOf<String, LectureSource>()
        val streams = mutableListOf<Pair<Course, Stream>>()
        for (c in enrolled.filter { it.slug.isNotBlank() }) {
            val sem = c.semester
            val full =
                get<CourseResponse>(cookie, "/courses/${c.slug.encodeURLPathPart()}") {
                    if (sem != null && sem.year > 0) {
                        parameter("year", sem.year)
                        parameter("term", sem.teachingTerm)
                    }
                }.course
            full.streams.filter { it.recording && !it.liveNow }.forEach { streams += c to it }
        }
        val progress = progressOf(cookie, streams.map { it.second.id })
        for ((c, s) in streams) {
            val p = progress[s.id]
            val start = instant(s.start)
            lectures[id(s.id)] =
                LectureSource(
                    origin = Source.TUMLIVE,
                    title = s.name.ifBlank { "Lecture" },
                    start = start,
                    end = instant(s.end),
                    durationSec = s.duration.takeIf { it > 0 }?.toInt(),
                    progress = p?.progress ?: 0.0,
                    watched = p?.watched == true,
                    courseName = c.name,
                    room = s.roomName.ifBlank { null },
                    url = "https://live.rbg.tum.de/w/${c.slug}/${s.id}",
                )
        }
        return SyncOutput(
            mapOf(Collections.LECTURE to lectures.mapValues { encodeSource(LectureSource.serializer(), it.value) }),
            // Enrolled courses but no recordings yet is normal at the start of a semester.
            mayBeEmpty = if (enrolled.isNotEmpty()) setOf(Collections.LECTURE) else emptySet(),
        )
    }

    override suspend fun writeBack(
        secret: String,
        records: List<SyncRecord>,
    ): Set<String> {
        val cookie = SessionCookie.normalize(secret)
        SessionCookie.requireLive(cookie, "TUM Live", now())
        val done = mutableSetOf<String>()
        val marks =
            records.mapNotNull { r ->
                val streamId = r.id.removePrefix(PREFIX).toLongOrNull()
                val watched =
                    r.user.fields[UserFields.WATCHED]
                        ?.value
                        ?.jsonPrimitive
                        ?.booleanOrNull
                if (streamId == null || watched == null) null else Triple(r, streamId, watched)
            }
        for ((r, streamId, watched) in marks) {
            val known = r.sourceAs(LectureSource.serializer())
            // Watched with no position yet: put the position at the end, like the website does.
            val progress = known?.progress?.takeIf { it > 0 || !watched } ?: if (watched) 1.0 else 0.0
            val res =
                http.patch("$base/progress/$streamId") {
                    header(HttpHeaders.Cookie, SessionCookie.header(cookie))
                    contentType(ContentType.Application.Json)
                    setBody(
                        buildJsonObject {
                            put("progress", progress)
                            put("watched", watched)
                        }.toString(),
                    )
                }
            check(res)
            done += r.id
        }
        return done
    }

    private suspend fun progressOf(
        cookie: String,
        ids: List<Long>,
    ): Map<Long, Progress> =
        ids
            .chunked(PROGRESS_BATCH)
            .flatMap { chunk ->
                get<ProgressBatch>(cookie, "/progress") { chunk.forEach { parameter("streamIds", it) } }.progressBatch
            }.associateBy { it.streamId }

    private suspend inline fun <reified T> get(
        cookie: String,
        path: String,
        crossinline params: io.ktor.client.request.HttpRequestBuilder.() -> Unit = {},
    ): T {
        val res =
            http.get("$base$path") {
                header(HttpHeaders.Cookie, SessionCookie.header(cookie))
                header(HttpHeaders.Accept, "application/json")
                params()
            }
        check(res)
        val text = res.bodyAsText()
        check(text.length <= MAX_BODY) { "TUM Live: response too large" }
        return JSON.decodeFromString(text)
    }

    private fun check(res: HttpResponse) {
        when {
            res.status == HttpStatusCode.Unauthorized || res.status == HttpStatusCode.Forbidden ->
                throw NeedsReauth("TUM Live session ended; log in there again and paste the new cookie")
            res.status.value !in OK -> error("TUM Live: HTTP ${res.status.value}")
        }
    }

    @Serializable
    data class Semester(
        val teachingTerm: String = "",
        val year: Int = 0,
    )

    @Serializable
    data class Stream(
        val id: Long,
        val name: String = "",
        val start: String? = null,
        val end: String? = null,
        val roomName: String = "",
        val recording: Boolean = false,
        val liveNow: Boolean = false,
        val duration: Long = 0,
    )

    @Serializable
    data class Course(
        val id: Long,
        val name: String = "",
        val slug: String = "",
        val semester: Semester? = null,
        val streams: List<Stream> = emptyList(),
    )

    @Serializable
    data class Courses(
        val courses: List<Course> = emptyList(),
    )

    @Serializable
    data class CourseResponse(
        val course: Course,
    )

    @Serializable
    data class Progress(
        val streamId: Long,
        val progress: Double = 0.0,
        val watched: Boolean = false,
    )

    @Serializable
    data class ProgressBatch(
        val progressBatch: List<Progress> = emptyList(),
    )

    companion object {
        const val BASE = "https://live.rbg.tum.de/api/v2"
        const val PREFIX = "tumlive:"
        private const val PROGRESS_BATCH = 50
        private const val MAX_BODY = 20_000_000
        private val OK = 200..299
        private val JSON =
            Json(ModelJson) {
                coerceInputValues = true
            }

        fun id(streamId: Long) = "$PREFIX$streamId"

        /** RFC 3339; GoCast sends Go's zero time for "unset". */
        fun instant(s: String?): Long? =
            s
                ?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
                ?.takeIf { it > 0 }
    }
}
