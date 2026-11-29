package app.tumplanner.server.connectors

import app.tumplanner.shared.api.Chapter
import app.tumplanner.shared.api.Span
import app.tumplanner.shared.api.Watch
import app.tumplanner.shared.api.WatchView
import app.tumplanner.shared.model.Collections
import app.tumplanner.shared.model.LectureSource
import app.tumplanner.shared.model.ModelJson
import app.tumplanner.shared.model.Source
import app.tumplanner.shared.model.UserFields
import app.tumplanner.shared.model.encodeSource
import app.tumplanner.shared.model.sourceAs
import app.tumplanner.shared.sync.SyncRecord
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
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * TUM Live (GoCast), API v2 under `/api/v2`, JSON via grpc-gateway (lowerCamelCase, zero values always sent).
 * Paths and fields checked against `TUM-Dev/gocast` (`apiv2/server/apiv2.proto`) and the live server
 * (`v1.17.4`) on 2026-11-23.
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
    override val writeBack = mapOf(Collections.LECTURE to setOf(UserFields.WATCHED, UserFields.POSITION))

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
                val streamId = r.id.removePrefix(PREFIX).toLongOrNull() ?: return@mapNotNull null
                val watched =
                    r.user.fields[UserFields.WATCHED]
                        ?.value
                        ?.jsonPrimitive
                        ?.booleanOrNull
                val position =
                    r.user.fields[UserFields.POSITION]
                        ?.value
                        ?.jsonPrimitive
                        ?.doubleOrNull
                if (watched == null && position == null) null else Mark(r, streamId, watched, position)
            }
        for (m in marks) {
            val known = m.record.sourceAs(LectureSource.serializer())
            val watched = m.watched ?: known?.watched ?: false
            // Watched with no position yet: put the position at the end, like the website does.
            val progress =
                (m.position ?: known?.progress?.takeIf { it > 0 || !watched } ?: if (watched) 1.0 else 0.0).coerceIn(0.0, 1.0)
            val res =
                http.patch("$base/progress/${m.streamId}") {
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
            done += m.record.id
        }
        return done
    }

    private class Mark(
        val record: SyncRecord,
        val streamId: Long,
        val watched: Boolean?,
        val position: Double?,
    )

    /**
     * Signed stream URLs for one recording, fetched on demand for the player (`GET /streams/{slug}/{id}/watch`
     * and `/sections`, GoCast `v1.17.4`). The playlist and its segments carry the signature in the query and are
     * served with `Access-Control-Allow-Origin: *`, so every client, the web app too, can play them directly.
     */
    suspend fun watch(
        secret: String,
        slug: String,
        streamId: Long,
    ): Watch {
        val cookie = SessionCookie.normalize(secret)
        SessionCookie.requireLive(cookie, "TUM Live", now())
        val path = "/streams/${slug.encodeURLPathPart()}/$streamId"
        val w = get<StreamWatch>(cookie, "$path/watch")
        val sections = runCatching { get<Sections>(cookie, "$path/sections").sections }.getOrDefault(emptyList())
        return Watch(
            views = w.views.mapNotNull { v -> v.kind()?.let { WatchView(it, v.playlistUrl) }?.takeIf { v.playlistUrl.isNotBlank() } },
            startSec = w.startOffset?.takeIf { it > 0 },
            endSec = w.endOffset?.takeIf { it > 0 },
            durationSec = w.stream.duration?.takeIf { it > 0 },
            silences = w.silences.filter { it.end > it.start }.map { Span(it.start, it.end) },
            chapters =
                sections
                    .map { Chapter(it.description.ifBlank { "Section" }, it.startHours * H + it.startMinutes * M + it.startSeconds) }
                    .sortedBy { it.startSec },
            progress = w.progress?.progress ?: 0.0,
            expiresAt = now() + SIGNED_FOR.inWholeMilliseconds,
        )
    }

    @Serializable
    data class StreamWatch(
        val stream: WatchStream = WatchStream(),
        val views: List<View> = emptyList(),
        val startOffset: Int? = null,
        val endOffset: Int? = null,
        val silences: List<Silence> = emptyList(),
        val progress: Progress? = null,
    )

    @Serializable
    data class WatchStream(
        val duration: Int? = null,
    )

    @Serializable
    data class View(
        val kind: String = "",
        val playlistUrl: String = "",
    ) {
        fun kind(): WatchView.Kind? =
            when (kind) {
                "WATCH_VIEW_KIND_COMBINED" -> WatchView.Kind.COMBINED
                "WATCH_VIEW_KIND_PRESENTATION" -> WatchView.Kind.PRESENTATION
                "WATCH_VIEW_KIND_CAMERA" -> WatchView.Kind.CAMERA
                else -> null
            }
    }

    @Serializable
    data class Silence(
        val start: Int = 0,
        val end: Int = 0,
    )

    @Serializable
    data class Section(
        val description: String = "",
        val startHours: Int = 0,
        val startMinutes: Int = 0,
        val startSeconds: Int = 0,
    )

    @Serializable
    data class Sections(
        val sections: List<Section> = emptyList(),
    )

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
        val streamId: Long = 0,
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
        private const val H = 3600
        private const val M = 60

        /** TUM Live signs for seven hours; ask for a new one a little earlier. */
        private val SIGNED_FOR = 6.hours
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
