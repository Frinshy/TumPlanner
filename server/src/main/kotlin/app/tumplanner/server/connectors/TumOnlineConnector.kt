package app.tumplanner.server.connectors

import app.tumplanner.shared.model.Collections
import app.tumplanner.shared.model.CourseSource
import app.tumplanner.shared.model.EventKind
import app.tumplanner.shared.model.EventSource
import app.tumplanner.shared.model.Source
import app.tumplanner.shared.model.encodeSource
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/** The token exists but the user has not confirmed it in TUMonline yet. */
class Pending(
    msg: String,
) : Exception(msg)

/**
 * TUMonline. The secret is either a TUMonline API token (preferred) or the personal iCal feed URL (fallback).
 * Token API: `https://campus.tum.de/tumonline/wbservicesbasic.<name>?pToken=…`, XML. Verified against the live
 * server on 2026-11-22 (`kalender`, `isTokenConfirmed`, `requestToken`). `veranstaltungenEigene` answered with
 * a server-side error that day, so courses come from the calendar for now.
 */
class TumOnlineConnector(
    private val http: HttpClient,
    private val base: String = BASE,
) : Connector {
    override val source = Source.TUMONLINE
    override val interval: Duration = 3.hours

    // 2: emits courses and module codes.
    override val version = 2
    private val ical = TumOnlineIcalConnector(http)

    override fun validate(secret: String): String? =
        when {
            TOKEN.matches(secret.trim()) -> null
            secret.trim().startsWith("https://") -> ical.validate(secret)
            else -> "expected a TUMonline token or the iCal link from campus.tum.de"
        }

    override suspend fun sync(secret: String): SyncOutput {
        val s = secret.trim()
        if (!TOKEN.matches(s)) return ical.sync(s)
        return map(call("kalender", "pToken" to s))
    }

    /** Asks TUMonline for a new token for [tumId]. The user confirms it in TUMonline afterwards. */
    suspend fun requestToken(
        tumId: String,
        name: String,
    ): String {
        val doc = call("requestToken", "pUsername" to tumId, "pTokenName" to name)
        val token = doc.textContent.trim()
        check(doc.tagName == "token" && TOKEN.matches(token)) { "TUMonline did not return a token" }
        return token
    }

    private suspend fun call(
        function: String,
        vararg params: Pair<String, String>,
    ): Element {
        val res = http.get("$base$function") { params.forEach { (k, v) -> parameter(k, v) } }
        check(res.status.isSuccess()) { "TUMonline: HTTP ${res.status.value}" }
        val text = res.bodyAsText()
        check(text.length <= MAX_BODY) { "TUMonline: response too large" }
        val root = parseXml(text)
        if (root.tagName == "error") {
            val msg =
                root
                    .getElementsByTagName("message")
                    .item(0)
                    ?.textContent
                    ?.trim() ?: "unknown error"
            throw when {
                "nicht bestätigt" in msg -> Pending("Confirm the token in TUMonline (Token-Verwaltung)")
                "ungültig" in msg -> NeedsReauth("TUMonline token is invalid or was deleted")
                "Keine Rechte" in msg || "nicht erlaubt" in msg -> NeedsReauth("Token lacks the permission for $function: $msg")
                else -> IllegalStateException("TUMonline: $msg")
            }
        }
        return root
    }

    fun map(root: Element): SyncOutput {
        val events = root.children("event").mapNotNull(::parseEvent)
        // TUMonline repeats a slot once per room (overflow rooms with video, exams in many halls): merge them.
        val merged =
            events
                .groupBy { Triple(it.lvNr ?: it.rawTitle, it.start, it.end) }
                .values
                .map { copies ->
                    val rooms = copies.sortedWith(compareBy({ it.isStream }, { it.nr }))
                    val e = rooms.first()
                    val t = parseTitle(e.rawTitle, e.isExam)
                    "tumonline:${e.lvNr ?: e.nr}:${e.start}" to
                        EventSource(
                            origin = Source.TUMONLINE,
                            title = t.title,
                            start = e.start,
                            end = e.end,
                            kind = t.kind,
                            location =
                                rooms
                                    .mapNotNull { it.location }
                                    .distinct()
                                    .joinToString(" · ")
                                    .ifEmpty { null },
                            roomCodes = rooms.mapNotNull { it.roomCode }.distinct(),
                            description = rooms.firstNotNullOfOrNull { it.note },
                            courseName = t.courseName,
                            courseCode = t.code,
                            url = e.url,
                        )
                }
        val out = merged.associate { (id, e) -> id to encodeSource(EventSource.serializer(), e) }
        return SyncOutput(mapOf(Collections.EVENT to out, Collections.COURSE to courses(merged.map { it.second })))
    }

    /** One course per module code. The title is the name most sessions use; the link is the lecture's TUMonline page. */
    private fun courses(events: List<EventSource>) =
        events
            .filter { it.courseCode != null }
            .groupBy { it.courseCode!! }
            .mapKeys { "course:${it.key}" }
            .mapValues { (_, list) ->
                val lecture = list.firstOrNull { it.kind == EventKind.LECTURE } ?: list.first()
                val title =
                    list
                        .mapNotNull { it.courseName }
                        .groupingBy { it }
                        .eachCount()
                        .maxBy { it.value }
                        .key
                encodeSource(
                    CourseSource.serializer(),
                    CourseSource(origin = Source.TUMONLINE, title = title, code = lecture.courseCode, url = lecture.url),
                )
            }

    private data class RawEvent(
        val nr: String,
        val rawTitle: String,
        val start: Long,
        val end: Long,
        val location: String?,
        val roomCode: String?,
        val url: String?,
        val lvNr: String?,
        val isExam: Boolean,
        val isStream: Boolean,
        val note: String?,
    )

    private fun parseEvent(e: Element): RawEvent? {
        val nr = e.text("nr") ?: return null
        val start = e.text("dtstart")?.let(::time) ?: return null
        val end = e.text("dtend")?.let(::time) ?: start
        val description = e.text("description").orEmpty()
        // "fix; Abhaltung; Videoübertragung aus MW 0001": state; type; free text.
        val parts = description.split(';').map { it.trim() }
        val location = e.text("location")
        val url = e.text("url")?.takeIf { it.startsWith("https://campus.tum.de/") }
        return RawEvent(
            nr = nr,
            rawTitle = e.text("title") ?: return null,
            start = start,
            end = maxOf(start, end),
            location = location,
            roomCode = location?.let { ROOM_CODE.find(it)?.groupValues?.get(1) },
            url = url,
            lvNr = url?.let { LV_NR.find(it)?.groupValues?.get(1) },
            isExam = parts.getOrNull(1) == "Prüfungstermin",
            isStream = "Videoübertragung" in description,
            note =
                parts
                    .drop(2)
                    .filter { it.isNotEmpty() }
                    .joinToString("; ")
                    .ifEmpty { null },
        )
    }

    data class Title(
        val title: String,
        val courseName: String,
        val code: String?,
        val kind: EventKind,
    )

    companion object {
        private const val BASE = "https://campus.tum.de/tumonline/wbservicesbasic."
        private const val MAX_BODY = 10_000_000
        val TOKEN = Regex("[0-9A-Fa-f]{32}")
        val TUM_ID = Regex("[a-z]{2}[0-9]{2}[a-z]{3}")
        private val BERLIN: ZoneId = ZoneId.of("Europe/Berlin")
        private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        private val ROOM_CODE = Regex("""\((\d{4}\.[\w]{2}\.\d{3}[A-Z]?)\)\s*$""")
        private val LV_NR = Regex("""cLvNr=(\d+)""")

        // "Übungen zu Diskrete Strukturen (IN0015) - 5 (Fr) UE", "Diskrete Strukturen (IN0015) VO", "Klausur - X FA"
        private val TITLE = Regex("""^(.*?)\s+(VO|UE|PR|SE|PS|FA|VI|TT|ZU|HS|KO|AG)$""")
        private val CODE = Regex("""\s*\(([A-Z]{2,4}\d{3,6})\)""")
        private val GROUP_SUFFIX = Regex("""\s+-\s+(?:Gruppen?\b.*|\d+\s*\(\w+\).*)$""")
        private val PREFIX =
            Regex("""^(?:Übungen zu|Übung zu|Tutorübung zu|Zentralübung zu|Klausur\s*-|Übung\d*\s*-|Wiederholungsklausur\s*-)\s*""")

        fun parseTitle(
            raw: String,
            exam: Boolean = false,
        ): Title {
            val m = TITLE.find(raw.trim())
            val body = m?.groupValues?.get(1) ?: raw.trim()
            val type = m?.groupValues?.get(2)
            val code = CODE.find(body)?.groupValues?.get(1)
            val title = body.replace(CODE, "").replace(GROUP_SUFFIX, "").trim()
            val kind =
                when {
                    exam || "klausur" in raw.lowercase() -> EventKind.EXAM
                    type == "VO" || type == "VI" -> EventKind.LECTURE
                    type == "UE" || type == "TT" || type == "ZU" || type == "PR" -> EventKind.TUTORIAL
                    else -> EventKind.OTHER
                }
            return Title(title, title.replace(PREFIX, "").trim(), code, kind)
        }

        private fun time(v: String): Long? =
            runCatching {
                LocalDateTime
                    .parse(v.trim(), TIME)
                    .atZone(BERLIN)
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull()

        /** DOM parse with DTDs and external entities off (XXE). */
        fun parseXml(text: String): Element {
            val f =
                DocumentBuilderFactory.newInstance().apply {
                    setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                    setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
                    isXIncludeAware = false
                    isExpandEntityReferences = false
                }
            return f.newDocumentBuilder().parse(InputSource(StringReader(text))).documentElement
        }

        private fun Element.children(tag: String): List<Element> =
            (0 until childNodes.length).map { childNodes.item(it) }.filterIsInstance<Element>().filter { it.tagName == tag }

        private fun Element.text(tag: String): String? =
            children(tag)
                .firstOrNull()
                ?.textContent
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
    }
}
