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
