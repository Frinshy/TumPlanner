package app.tumplanner.data

import app.tumplanner.shared.model.ConnectorState
import app.tumplanner.shared.model.Reminders
import app.tumplanner.shared.model.Source
import io.ktor.client.request.get
import kotlinx.datetime.plus

/** How the last sync went, as far as the user cares. */
enum class Connection {
    /** Last sync worked (or none has run yet). */
    OK,

    /** The device has no network. */
    NO_INTERNET,

    /** The network is there (or unknown), but the server did not answer. */
    UNREACHABLE,

    /** The server answered with an error. */
    SERVER_ERROR,
}

data class SyncStatus(
    /** A sync is talking to the server right now (also the automatic ones). */
    val running: Boolean = false,
    /** The user asked for this sync (pull to refresh, the sync button) and it has not finished yet. */
    val manual: Boolean = false,
    val pending: Int = 0,
    val lastSuccess: Long? = null,
    val connection: Connection = Connection.OK,
    val error: String? = null,
) {
    val offline: Boolean get() = connection != Connection.OK
}

/** An own event being created or edited. Times are epoch ms. */
data class EventDraft(
    val title: String,
    val start: Long,
    val end: Long,
    val allDay: Boolean = false,
    val location: String = "",
)

data class ConnectorStatus(
    val source: Source,
    val state: ConnectorState,
    val lastSuccess: Long?,
    val lastError: String?,
    /** Artemis: course id to its Artemis course page, for courses with a calendar link. */
    val courses: Map<String, String> = emptyMap(),
)

/** Which notifications this device shows. Kept per device, not synced. */
data class NotifySettings(
    val deadlines: Boolean = true,
    /** Minutes before a deadline, from [Reminders.OPTIONS_MIN]; never empty. */
    val offsets: List<Int> = Reminders.DEFAULT_MIN,
    val recordings: Boolean = true,
    val exercises: Boolean = true,
    /** A source whose login ran out. */
    val connections: Boolean = true,
    /** The morning summary ([Digest]), at [digestMin] minutes after midnight. */
    val digest: Boolean = false,
    val digestMin: Int = DEFAULT_DIGEST_MIN,
) {
    companion object {
        const val DEFAULT_DIGEST_MIN = 7 * 60 + 30
    }
}

/** The study timer while it runs. Per device. [focusMin] ends it by itself (a focus block); null runs until stopped. */
data class StudyTimer(
    val start: Long,
    val courseId: String?,
    val focusMin: Int?,
) {
    val end: Long? get() = focusMin?.let { start + it * 60_000L }
}

/** Light, dark, or whatever the system uses. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** How the app looks on this device. Kept per device, not synced: a phone and a laptop may differ. */
data class Appearance(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /** Android 12+: colours from the wallpaper instead of the app's own TUM blue. */
    val dynamicColor: Boolean = true,
)
