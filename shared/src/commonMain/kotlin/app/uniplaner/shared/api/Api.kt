package app.uniplaner.shared.api

import app.uniplaner.shared.model.ConnectorState
import app.uniplaner.shared.model.Source
import kotlinx.serialization.Serializable

/** REST paths, shared by server routes and the client. All under `/v1` need a Supabase access token. */
object Paths {
    const val HEALTH = "/health"
    const val ME = "/v1/me"
    const val PUSH = "/v1/sync/push"
    const val CHANGES = "/v1/sync/changes"
    const val CONNECTORS = "/v1/connectors"

    /** POST [TumOnlineTokenRequest]: the server asks TUMonline for a token; the user then confirms it there. */
    const val TUMONLINE_TOKEN = "/v1/connectors/tumonline/token-request"

    /** POST → [FileLink]: a short-lived link to an Artemis unit's PDF, fetched through the server. */
    const val ARTEMIS_UNIT_LINK = "/v1/artemis/units/{unitId}/link"

    fun artemisUnitLink(unitId: Long) = "/v1/artemis/units/$unitId/link"

    /** GET, no login: the file behind a [FileLink]. The token in the path is the credential. */
    const val FILE = "/v1/files/{token}"

    /** GET [Watch]: freshly signed stream URLs for one TUM Live recording. */
    const val TUMLIVE_WATCH = "/v1/tumlive/watch/{slug}/{streamId}"

    fun tumLiveWatch(
        slug: String,
        streamId: Long,
    ) = "/v1/tumlive/watch/$slug/$streamId"
}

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
)

/** [secret] is an export URL (Moodle, TUMonline iCal) or a token. Never a password. */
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

/** [url] works without login for a few minutes, so the system browser or PDF viewer can open it. */
@Serializable
data class FileLink(
    val url: String,
    val expiresAt: Long,
)
