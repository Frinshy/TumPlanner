package app.tumplanner.shared.api

import app.tumplanner.shared.model.ConnectorState
import app.tumplanner.shared.model.Source
import kotlinx.serialization.Serializable

/** REST paths, shared by server routes and the client. All under `/v1` need a Supabase access token. */
object Paths {
    const val HEALTH = "/health"

    /** GET [VersionInfo], no token needed. */
    const val VERSION = "/version"

    /** GET [AuthConfig], no token needed: where the apps sign in for this server. */
    const val AUTH_CONFIG = "/auth-config"
    const val ME = "/v1/me"
    const val PUSH = "/v1/sync/push"
    const val CHANGES = "/v1/sync/changes"
    const val CONNECTORS = "/v1/connectors"

    /** POST [TumOnlineTokenRequest]: the server asks TUMonline for a token; the user then confirms it there. */
    const val TUMONLINE_TOKEN = "/v1/connectors/tumonline/token-request"

    /** PUT [ArtemisCourseLink]: sets or removes one course's Artemis calendar link, then syncs Artemis. */
    const val ARTEMIS_COURSE = "/v1/connectors/artemis/course"

    /** GET [Watch]: freshly signed stream URLs for one TUM Live recording. */
    const val TUMLIVE_WATCH = "/v1/tumlive/watch/{slug}/{streamId}"

    fun tumLiveWatch(
        slug: String,
        streamId: Long,
    ) = "/v1/tumlive/watch/$slug/$streamId"

    /** GET, POST (new link, the old one stops working) and DELETE the user's [CalendarFeed]. */
    const val CALENDAR_FEED = "/v1/calendar-feed"

    /** The feed itself: iCalendar, no token header; the secret is in the path (`<token>.ics`). */
    const val FEED = "/feed/{file}"

    fun feed(token: String) = "/feed/$token.ics"
}

/** The user's calendar subscription: [path] on this server (its secret is in it), or null while there is none. */
@Serializable
data class CalendarFeed(
    val path: String? = null,
)

/** What a build is: [version] like `0.1.0-dev.142`, [commit] a short hash, empty outside CI. */
@Serializable
data class VersionInfo(
    val version: String,
    val commit: String = "",
)

/** The Supabase project whose tokens this server accepts. The apps sign in there, at `[supabaseUrl]/auth/v1`. */
@Serializable
data class AuthConfig(
    val supabaseUrl: String,
)

@Serializable
data class Me(
    val id: String,
    val email: String,
)

@Serializable
data class ConnectorInfo(
    val source: Source,
    val state: ConnectorState,
    val lastSuccess: Long? = null,
    val lastError: String? = null,
    /** Artemis: course record id to its Artemis course page, for courses with a calendar link. */
    val courses: Map<String, String> = emptyMap(),
)

/** [url] is the course's Artemis calendar subscription link; null removes it. */
@Serializable
data class ArtemisCourseLink(
    val courseId: String,
    val url: String? = null,
)

/** [secret] is an export URL (Moodle, TUMonline iCal, Artemis calendar links) or a token. Never a password. */
@Serializable
data class ConnectRequest(
    val secret: String,
)

/** TUM ID like `ab12cde`. Never a password. */
@Serializable
data class TumOnlineTokenRequest(
    val tumId: String,
)

/** RFC 9457 problem details. */
@Serializable
data class Problem(
    val title: String,
    val status: Int,
    val detail: String? = null,
    val type: String = "about:blank",
)

/**
 * What the player needs for one recording. Clients stream straight from TUM Live's edge; the URLs carry a
 * signature that lasts about seven hours ([expiresAt]), so fetch a new one rather than storing it.
 */
@Serializable
data class Watch(
    val views: List<WatchView>,
    /** The lecturer's cut, in seconds into the recording: play from here, stop at [endSec]. */
    val startSec: Int? = null,
    val endSec: Int? = null,
    val durationSec: Int? = null,
    /** Stretches without speech the player offers to skip. */
    val silences: List<Span> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
    /** TUM Live's saved position, 0 to 1. */
    val progress: Double = 0.0,
    val expiresAt: Long,
)

@Serializable
data class WatchView(
    val kind: Kind,
    val url: String,
) {
    enum class Kind { COMBINED, PRESENTATION, CAMERA }
}

@Serializable
data class Span(
    val startSec: Int,
    val endSec: Int,
)

@Serializable
data class Chapter(
    val title: String,
    val startSec: Int,
)
