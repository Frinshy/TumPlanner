package app.tumplanner.server.connectors

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** One VEVENT. Times are epoch milliseconds. */
data class IcalEvent(
    val uid: String,
    val summary: String,
    val start: Long,
    val end: Long,
    val allDay: Boolean,
    val location: String?,
    val description: String?,
    val categories: List<String>,
    val url: String?,
    val status: String?,
)

/**
 * Small RFC 5545 reader: enough for Moodle and TUMonline exports. Handles line folding, escaped text,
 * UTC, floating and TZID times, and all-day dates. Recurrence rules are not expanded (neither export uses them).
 */
object Ical {
    private val DATE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    private val DATE = DateTimeFormatter.ofPattern("yyyyMMdd")

    fun parse(
        text: String,
        defaultZone: ZoneId = ZoneId.of("Europe/Berlin"),
    ): List<IcalEvent> {
        val events = mutableListOf<IcalEvent>()
        var current: MutableMap<String, Prop>? = null
        for (line in unfold(text)) {
            when {
                line.equals("BEGIN:VEVENT", ignoreCase = true) -> current = mutableMapOf()
                line.equals("END:VEVENT", ignoreCase = true) -> {
                    current?.let { toEvent(it, defaultZone) }?.let(events::add)
                    current = null
                }
                current != null -> parseProp(line)?.let { p -> current.putIfAbsent(p.name, p) }
            }
        }
        return events
    }

    private data class Prop(
        val name: String,
        val params: Map<String, String>,
        val value: String,
    )

    private fun unfold(text: String): List<String> {
        val out = mutableListOf<StringBuilder>()
        for (raw in text.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            if ((raw.startsWith(" ") || raw.startsWith("\t")) && out.isNotEmpty()) {
                out.last().append(raw, 1, raw.length)
            } else if (raw.isNotEmpty()) {
                out += StringBuilder(raw)
            }
        }
        return out.map { it.toString() }
    }

    private fun parseProp(line: String): Prop? {
        val colon = valueColon(line)
        if (colon < 0) return null
        val head = line.substring(0, colon).split(';')
        val params =
            head
                .drop(1)
                .mapNotNull {
                    val eq = it.indexOf('=')
                    if (eq < 0) null else it.substring(0, eq).uppercase() to it.substring(eq + 1).trim('"')
                }.toMap()
        return Prop(head[0].uppercase(), params, line.substring(colon + 1))
    }

    /** First colon outside a quoted parameter value. */
    private fun valueColon(line: String): Int {
        var quoted = false
        for ((i, ch) in line.withIndex()) {
            if (ch == '"') quoted = !quoted
            if (ch == ':' && !quoted) return i
        }
        return -1
    }

    private fun toEvent(
        p: Map<String, Prop>,
        zone: ZoneId,
    ): IcalEvent? {
        val uid = p["UID"]?.value ?: return null
        val startProp = p["DTSTART"] ?: return null
        val allDay = startProp.params["VALUE"] == "DATE" || startProp.value.length == DATE_LENGTH
        val start = time(startProp, zone) ?: return null
        val end = p["DTEND"]?.let { time(it, zone) } ?: if (allDay) start + DAY_MS else start
        return IcalEvent(
            uid = uid,
            summary = p["SUMMARY"]?.value?.let(::text).orEmpty(),
            start = start,
            end = maxOf(start, end),
            allDay = allDay,
            location = p["LOCATION"]?.value?.let(::text)?.takeIf { it.isNotBlank() },
            description = p["DESCRIPTION"]?.value?.let(::text)?.takeIf { it.isNotBlank() },
            categories =
                p["CATEGORIES"]
                    ?.value
                    ?.let(::text)
                    ?.split(',')
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() }
                    .orEmpty(),
            url = p["URL"]?.value?.takeIf { it.startsWith("https://") },
            status = p["STATUS"]?.value?.uppercase(),
        )
    }

    private fun time(
        p: Prop,
        defaultZone: ZoneId,
    ): Long? =
        runCatching {
            val v = p.value.trim()
            when {
                v.length == DATE_LENGTH ->
                    LocalDate
                        .parse(v, DATE)
                        .atStartOfDay(defaultZone)
                        .toInstant()
                        .toEpochMilli()
                v.endsWith("Z") -> LocalDateTime.parse(v.dropLast(1), DATE_TIME).toInstant(ZoneOffset.UTC).toEpochMilli()
                else -> {
                    val zone = p.params["TZID"]?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: defaultZone
                    LocalDateTime
                        .parse(v, DATE_TIME)
                        .atZone(zone)
                        .toInstant()
                        .toEpochMilli()
                }
            }
        }.getOrNull()

    private fun text(v: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < v.length) {
            val ch = v[i]
            if (ch == '\\' && i + 1 < v.length) {
                when (val n = v[i + 1]) {
                    'n', 'N' -> sb.append('\n')
                    else -> sb.append(n)
                }
                i += 2
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString().trim()
    }

    private const val DATE_LENGTH = 8
    private const val DAY_MS = 24L * 60 * 60 * 1000
}
