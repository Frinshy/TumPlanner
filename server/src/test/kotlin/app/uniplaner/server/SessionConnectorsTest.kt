package app.uniplaner.server

import app.uniplaner.server.connectors.ArtemisConnector
import app.uniplaner.server.connectors.NeedsReauth
import app.uniplaner.server.connectors.SessionCookie
import app.uniplaner.server.connectors.TumLiveConnector
import app.uniplaner.shared.api.Chapter
import app.uniplaner.shared.api.Span
import app.uniplaner.shared.api.WatchView
import app.uniplaner.shared.model.Collections
import app.uniplaner.shared.model.LectureSource
import app.uniplaner.shared.model.ModelJson
import app.uniplaner.shared.model.Scoring
import app.uniplaner.shared.model.Source
import app.uniplaner.shared.model.TaskSource
import app.uniplaner.shared.model.UnitSource
import app.uniplaner.shared.model.encodeSource
import app.uniplaner.shared.sync.Hlc
import app.uniplaner.shared.sync.RecordState
import app.uniplaner.shared.sync.Reg
import app.uniplaner.shared.sync.SyncRecord
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** TUM Live and Artemis against responses shaped like their DTOs (GoCast `dev`, Artemis `10.7`). */
class SessionConnectorsTest {
    private val now = 1_764_000_000_000L

    /** A fake JWT whose payload has `exp`; the signature part is never checked by us. */
    private fun cookie(expMs: Long = now + 86_400_000): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        val payload = enc.encodeToString("""{"exp":${expMs / 1000}}""".toByteArray())
        return "aGVhZGVy.$payload.c2ln"
    }

    private val requests = mutableListOf<HttpRequestData>()

    private fun client(reply: MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        HttpClient(
            MockEngine { req ->
                requests += req
                reply(req)
            },
        )

    private fun MockRequestHandleScope.json(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK,
        extra: List<Pair<String, String>> = emptyList(),
    ) = respond(
        body,
        status,
        headersOf(
            *(extra + (HttpHeaders.ContentType to "application/json"))
                .map {
                    it.first to listOf(it.second)
                }.toTypedArray(),
        ),
    )

    @Test
    fun cookieValidation() {
        val c = cookie()
        assertNull(SessionCookie.problem(c, now))
        assertNull(SessionCookie.problem("jwt=$c; Path=/", now))
        assertEquals(c, SessionCookie.normalize(" jwt=$c "))
        assertNotNull(SessionCookie.problem("my password", now))
        assertTrue(SessionCookie.problem(cookie(now - 1), now)!!.contains("expired"))
    }

    @Test
    fun tumLiveListsRecordingsWithProgress() =
        runBlocking {
            val c = cookie()
            val tl =
                TumLiveConnector(
                    client { req ->
                        assertEquals("jwt=$c", req.headers[HttpHeaders.Cookie])
                        when (req.url.encodedPath) {
                            "/api/v2/courses/enrolled" -> json(ENROLLED)
                            "/api/v2/courses/eidi" -> {
                                assertEquals("2026", req.url.parameters["year"])
                                assertEquals("W", req.url.parameters["term"])
                                json(COURSE)
                            }
                            "/api/v2/progress" -> {
                                assertEquals(listOf("56789", "56790"), req.url.parameters.getAll("streamIds"))
                                json("""{"progressBatch":[{"streamId":56789,"progress":0.42,"watched":false}]}""")
                            }
                            else -> error("unexpected ${req.url}")
                        }
                    },
                    now = { now },
                )
            val out = tl.sync(c)
            val lectures =
                out.collections
                    .getValue(Collections.LECTURE)
                    .mapValues { ModelJson.decodeFromJsonElement(LectureSource.serializer(), it.value) }
            assertEquals(setOf("tumlive:56789", "tumlive:56790"), lectures.keys, "the planned stream is not a recording")
            val first = lectures.getValue("tumlive:56789")
            assertEquals(0.42, first.progress)
            assertEquals("Einführung in die Informatik", first.courseName)
            assertEquals(5400, first.durationSec)
            assertEquals("https://live.rbg.tum.de/w/eidi/56789", first.url)
            assertNull(lectures.getValue("tumlive:56790").start, "Go zero time means unset")
            assertEquals(setOf(Collections.LECTURE), out.mayBeEmpty)
        }

    @Test
    fun tumLiveSendsWatchedMarksBackAndMapsExpiryToReauth(): Unit =
        runBlocking {
            val c = cookie()
            val tl = TumLiveConnector(client { json("""{"streamId":56789,"progress":0.42,"watched":true}""") }, now = { now })
            val source = encodeSource(LectureSource.serializer(), LectureSource(Source.TUMLIVE, "VL 3", progress = 0.42))
            val record =
                SyncRecord(
                    Collections.LECTURE,
                    "tumlive:56789",
                    source,
                    RecordState(mapOf("watched" to Reg(JsonPrimitive(true), Hlc(1, 0, "n")))),
                )
            assertEquals(setOf("tumlive:56789"), tl.writeBack(c, listOf(record)))
            val req = requests.single()
            assertEquals(HttpMethod.Patch, req.method)
            assertEquals("/api/v2/progress/56789", req.url.encodedPath)
            assertEquals("""{"progress":0.42,"watched":true}""", (req.body as TextContent).text)
            assertFailsWith<NeedsReauth> { tl.sync(cookie(now - 1)) }
            val gone = TumLiveConnector(client { json("""{"error":"no active session"}""", HttpStatusCode.Unauthorized) }, now = { now })
            assertFailsWith<NeedsReauth> { gone.sync(c) }
        }

    @Test
    fun tumLiveSendsThePlayerPositionBack(): Unit =
        runBlocking {
            val tl = TumLiveConnector(client { json("{}") }, now = { now })
            val source = encodeSource(LectureSource.serializer(), LectureSource(Source.TUMLIVE, "VL 4", progress = 0.1))
            val record =
                SyncRecord(
                    Collections.LECTURE,
                    "tumlive:56790",
                    source,
                    RecordState(mapOf("position" to Reg(JsonPrimitive(0.5), Hlc(1, 0, "n")))),
                )
            assertEquals(setOf("tumlive:56790"), tl.writeBack(cookie(), listOf(record)))
            assertEquals("""{"progress":0.5,"watched":false}""", (requests.single().body as TextContent).text)
        }

    @Test
    fun tumLiveWatchGivesSignedViewsCutSilencesAndChapters() =
        runBlocking {
            val tl =
                TumLiveConnector(
                    client { req ->
                        when (req.url.encodedPath) {
                            "/api/v2/streams/era26w/75570/watch" -> json(WATCH)
                            "/api/v2/streams/era26w/75570/sections" -> json(SECTIONS)
                            else -> error("unexpected ${req.url}")
                        }
                    },
                    now = { now },
                )
            val w = tl.watch(cookie(), "era26w", 75570)
            assertEquals(listOf(WatchView.Kind.COMBINED), w.views.map { it.kind }, "unknown kinds are dropped")
            assertTrue(
                w.views
                    .single()
                    .url
                    .endsWith("playlist.m3u8?jwt=fake"),
            )
            assertEquals(5784, w.durationSec)
            assertEquals(60, w.startSec)
            assertNull(w.endSec)
            assertEquals(listOf(Span(0, 618), Span(5691, 5784)), w.silences)
            assertEquals(listOf(Chapter("Intro", 0), Chapter("Caches", 3723)), w.chapters)
            assertEquals(0.25, w.progress)
            assertTrue(w.expiresAt > now)
        }

    @Test
    fun artemisMapsExercisesAndKeepsTheRenewedCookie() =
        runBlocking {
            val c = cookie()
            val renewed = cookie(now + 7 * 86_400_000L)
            val ar =
                ArtemisConnector(
                    client { req ->
                        assertEquals("jwt=$c", req.headers[HttpHeaders.Cookie])
                        assertNull(req.headers[HttpHeaders.Authorization], "Artemis rejects cookie and bearer together")
                        when (req.url.encodedPath) {
                            "/api/course/courses/for-dashboard" ->
                                json(
                                    DASHBOARD,
                                    extra =
                                        listOf(
                                            HttpHeaders.SetCookie to "jwt=$renewed; Path=/; HttpOnly; Secure; SameSite=Lax",
                                        ),
                                )
                            "/api/lecture/courses/512/lectures-for-overview" -> json(LECTURES)
                            "/api/lecture/lectures/2180/details" -> json(LECTURE_DETAILS)
                            else -> error("unexpected ${req.url}")
                        }
                    },
                    now = { now },
                )
            val out = ar.sync(c)
            assertEquals(renewed, out.secret)
            val tasks =
                out.collections
                    .getValue(Collections.TASK)
                    .mapValues { ModelJson.decodeFromJsonElement(TaskSource.serializer(), it.value) }
            assertEquals(setOf("artemis:9001", "artemis:9002"), tasks.keys, "unreleased exercise 9003 is left out")
            val hello = tasks.getValue("artemis:9001")
            assertEquals(true, hello.submitted)
            assertEquals(8.0, hello.score, "80 % of 10 points")
            assertEquals(10.0, hello.maxScore)
            assertEquals(Scoring.GRADED, hello.scoring)
            assertEquals(ArtemisConnector.time("2025-11-02T22:59:00Z"), hello.due)
            assertEquals("https://artemis.tum.de/courses/512/exercises/9001", hello.url)
            assertEquals("Praktikum: Grundlagen der Programmierung", hello.courseName)
            val quiz = tasks.getValue("artemis:9002")
            assertEquals(false, quiz.submitted)
            assertNull(quiz.score)
            assertEquals(5.0, quiz.points, "points are known before any result")
            assertEquals(Scoring.BONUS, quiz.scoring)
        }

    @Test
    fun artemisListsLectureUnits() =
        runBlocking {
            val ar =
                ArtemisConnector(
                    client { req ->
                        when (req.url.encodedPath) {
                            "/api/course/courses/for-dashboard" -> json(DASHBOARD)
                            "/api/lecture/courses/512/lectures-for-overview" -> json(LECTURES)
                            "/api/lecture/lectures/2180/details" -> json(LECTURE_DETAILS)
                            else -> error("unexpected ${req.url}")
                        }
                    },
                    now = { now },
                )
            val out = ar.sync(cookie())
            val units =
                out.collections
                    .getValue(Collections.UNIT)
                    .mapValues { ModelJson.decodeFromJsonElement(UnitSource.serializer(), it.value) }
            assertEquals(
                setOf("artemis-unit:10280", "artemis-unit:10281"),
                units.keys,
                "exercise units are tasks already; unreleased units and the far-off lecture 2300 are left out",
            )
            val slides = units.getValue("artemis-unit:10280")
            assertEquals(UnitSource.Kind.SLIDES, slides.kind)
            assertTrue(slides.file)
            assertEquals(3, slides.pages)
            assertEquals("Woche 1 - Setup und Organisatorisches", slides.lectureTitle)
            assertEquals(ArtemisConnector.time("2025-10-19T06:00:00Z"), slides.lectureStart)
            assertEquals("https://artemis.tum.de/courses/512/lectures/2180", slides.url)
            assertTrue(slides.completed)
            val link = units.getValue("artemis-unit:10281")
            assertEquals(UnitSource.Kind.LINK, link.kind)
            assertEquals("https://example.org/notes", link.link)
            assertEquals(setOf(Collections.UNIT), out.mayBeEmpty)
        }

    @Test
    fun artemisSendsCompletionBackAndFetchesStudentSlides(): Unit =
        runBlocking {
            val ar =
                ArtemisConnector(
                    client { req ->
                        if (req.method == HttpMethod.Post) respond("", HttpStatusCode.OK) else respond("%PDF-1.7", HttpStatusCode.OK)
                    },
                    now = { now },
                )
            val unit = UnitSource(Source.ARTEMIS, "Woche01", UnitSource.Kind.SLIDES, 2180, 10280, "Woche 1", file = true)
            val record =
                SyncRecord(
                    Collections.UNIT,
                    "artemis-unit:10280",
                    encodeSource(UnitSource.serializer(), unit),
                    RecordState(mapOf("completed" to Reg(JsonPrimitive(true), Hlc(1, 0, "n")))),
                )
            assertEquals(setOf("artemis-unit:10280"), ar.writeBack(cookie(), listOf(record)))
            val post = requests.single()
            assertEquals("/api/lecture/lectures/2180/lecture-units/10280/completion", post.url.encodedPath)
            assertEquals("true", post.url.parameters["completed"])
            assertEquals("%PDF-1.7", String(ar.unitFile(cookie(), 10280)))
            assertEquals("/api/core/files/attachments/attachment-video-units/10280/student/slides.pdf", requests.last().url.encodedPath)
        }

    @Test
    fun artemisExpiredSessionNeedsReauth(): Unit =
        runBlocking {
            val ar = ArtemisConnector(client { respond("", HttpStatusCode.Unauthorized) }, now = { now })
            assertFailsWith<NeedsReauth> { ar.sync(cookie()) }
        }

    private companion object {
        // Shaped like the live answers (Artemis 10.7, 2026-11-23), moved to 2025 to fit the test clock.
        val LECTURES =
            """
            [{"id":2180,"title":"Woche 1 - Setup und Organisatorisches","startDate":"2025-10-19T06:00:00Z",
              "endDate":"2025-10-25T23:59:00Z","isTutorialLecture":false},
             {"id":2300,"title":"Woche 12","startDate":"2026-01-19T06:00:00Z","isTutorialLecture":false}]
            """.trimIndent()
        val LECTURE_DETAILS =
            """
            {"id":2180,"title":"Woche 1 - Setup und Organisatorisches","startDate":"2025-10-19T06:00:00Z",
             "endDate":"2025-10-25T23:59:00Z","isTutorialLecture":false,"course":{"id":512},
             "lectureUnits":[
               {"id":10280,"name":"Woche01","releaseDate":"2025-10-19T06:00:00Z","completed":true,"visibleToStudents":true,
                "attachment":{"id":5959,"name":"Woche01","link":"attachments/attachment-video-units/10280/Woche01.pdf",
                              "attachmentType":"FILE","displayPageNumbers":[1,2,3]},"type":"attachment"},
               {"id":10281,"name":"Notes","releaseDate":"2025-10-19T06:00:00Z","type":"online","source":"https://example.org/notes"},
               {"id":10282,"name":"Hello","type":"exercise"},
               {"id":10283,"name":"Later","releaseDate":"2026-02-01T00:00:00Z","type":"text"}]}
            """.trimIndent()

        // Shaped like the live answer (GoCast v1.17.4, 2026-11-23), signature replaced.
        val WATCH =
            """
            {"stream":{"id":75570,"name":"","displayName":"Lecture: Nov 20, 2026","duration":5784,"recording":true},
             "course":{"id":2440,"slug":"era26w"},
             "views":[{"kind":"WATCH_VIEW_KIND_COMBINED",
                       "playlistUrl":"https://edge.live.rbg.tum.de/vod/75570/STREAM_VERSION_COMBINED/playlist.m3u8?jwt=fake",
                       "sprite":{"fileId":1,"intervalSeconds":30}},
                      {"kind":"WATCH_VIEW_KIND_SOMETHING_NEW","playlistUrl":"https://edge.live.rbg.tum.de/x.m3u8"}],
             "startOffset":60,
             "silences":[{"start":0,"end":618},{"start":5691,"end":5784}],
             "progress":{"streamId":75570,"progress":0.25,"watched":false},
             "viewer":{"signedIn":true},"subtitleLanguages":[]}
            """.trimIndent()
        val SECTIONS =
            """
            {"sections":[{"description":"Caches","startHours":1,"startMinutes":2,"startSeconds":3,"streamId":75570},
                         {"description":"Intro","startHours":0,"startMinutes":0,"startSeconds":0,"streamId":75570}]}
            """.trimIndent()
        val STREAM =
            """
            {"id":56789,"name":"VL 3","description":"","courseId":1234,"start":"2025-10-28T09:15:00Z","end":"2025-10-28T10:45:00Z",
             "roomName":"MW 2001","roomCode":"5510.02.001","playlistUrl":"","liveNow":false,
             "liveNowTimestamp":"0001-01-01T00:00:00Z","recording":true,"ended":true,"vodViews":312,"duration":5400,
             "downloads":[],"isPlanned":false,"isComingUp":false,"isPubliclyVisible":true}
            """.trimIndent()

        val ENROLLED =
            """
            {"courses":[{"id":1234,"name":"Einführung in die Informatik","slug":"eidi","semester":{"teachingTerm":"W","year":2026},
             "tumOnlineIdentifier":"950812345","vodEnabled":true,"streams":[],"lastRecording":$STREAM,"visibility":"loggedin"}]}
            """.trimIndent()

        val COURSE =
            """
            {"course":{"id":1234,"name":"Einführung in die Informatik","slug":"eidi","semester":{"teachingTerm":"W","year":2026},
             "streams":[$STREAM,
              {"id":56790,"name":"","start":"0001-01-01T00:00:00Z","end":"0001-01-01T00:00:00Z","recording":true,"liveNow":false,"duration":0},
              {"id":56791,"name":"VL 5","start":"2026-12-01T09:15:00Z","recording":false,"isPlanned":true}]}}
            """.trimIndent()

        val DASHBOARD =
            """
            {"courses":[{"course":{"id":512,"title":"Praktikum: Grundlagen der Programmierung","shortName":"pgdp2526","semester":"WS25/26",
              "exercises":[
               {"type":"programming","id":9001,"title":"W01H01 Hello","maxPoints":10.0,"releaseDate":"2025-10-20T10:00:00Z",
                "dueDate":"2025-11-02T22:59:00Z","studentParticipations":[{"id":77001,"type":"programming","hasSubmitted":true,
                "submissions":[{"id":880001,"submitted":true,"results":[
                  {"id":990000,"completionDate":"2025-10-30T18:01:30Z","score":40.0,"rated":true},
                  {"id":990001,"completionDate":"2025-11-01T18:01:30+00:00","score":80.0,"rated":true}]}]}]},
               {"type":"quiz","id":9002,"title":"Quiz 1","maxPoints":5.0,"includedInOverallScore":"INCLUDED_AS_BONUS","releaseDate":"2025-10-22T08:00:00Z"},
               {"type":"text","id":9003,"title":"Later","releaseDate":"2099-01-01T00:00:00Z"}],
              "lectures":[{"id":301,"title":"Lecture 1"}]},
             "totalScores":{"maxPoints":15.0},"participationResults":[{"score":80.0,"rated":true,"participationId":77001}]}]}
            """.trimIndent()
    }
}
