package app.tumplanner.data

import app.tumplanner.shared.model.ConnectorState
import app.tumplanner.shared.model.Reminders
import app.tumplanner.shared.model.Source
import app.tumplanner.shared.model.TimerPrefs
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
    /** The user asked for this sync (the sync button, Ctrl+R) and it has not finished yet. */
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
    /** What the morning summary says. */
    val digestParts: Set<DigestPart> = DigestPart.entries.toSet(),
) {
    companion object {
        const val DEFAULT_DIGEST_MIN = 7 * 60 + 30
    }
}

/**
 * The study timer while it runs. Per device. [focusMin] ends it by itself (a focus block); null runs until stopped.
 * With breaks on ([app.tumplanner.shared.model.TimerPrefs.pomodoro]), a focus block is followed by a break of
 * [breakMin]; [round] counts the focus blocks of this cycle, from 1.
 */
data class StudyTimer(
    val start: Long,
    val courseId: String?,
    val focusMin: Int?,
    val breakMin: Int? = null,
    val round: Int = 1,
) {
    val onBreak: Boolean get() = breakMin != null
    val end: Long? get() = (breakMin ?: focusMin)?.let { start + it * 60_000L }

    /** The next focus block after this break: a new cycle after a long break. */
    fun nextFocus(
        p: TimerPrefs,
        at: Long,
    ): StudyTimer = StudyTimer(at, courseId, focusMin, round = if (endsCycle(p)) 1 else round + 1)

    /** This is the long break that ends a cycle. */
    fun endsCycle(p: TimerPrefs): Boolean = onBreak && round % p.longBreakEvery == 0

    /**
     * What happens once this timer reached its [end], seen at [now] (later when the app was closed meanwhile):
     * a focus block becomes study time up to its end and, with breaks on, a break from then on. A break leads to
     * the next block only when the user wants that, the cycle goes on, and the break just ended: a closed app must
     * not pile up study time nobody did. Null for a timer that runs until stopped.
     */
    fun step(
        p: TimerPrefs,
        now: Long,
    ): TimerStep? {
        val end = end ?: return null
        return when {
            !onBreak -> TimerStep(start to end, StudyTimer(end, courseId, focusMin, p.breakAfter(round), round).takeIf { p.pomodoro })
            p.autoContinue && !endsCycle(p) && now - end < AUTO_CONTINUE_MS -> TimerStep(null, nextFocus(p, end))
            else -> TimerStep(null, null)
        }
    }

    companion object {
        /** A break that ended longer ago than this (the app was closed) does not start the next block by itself. */
        const val AUTO_CONTINUE_MS = 2 * 60_000L
    }
}

/** A timer that reached its end: the study time it leaves ([study], from and until) and what runs next. */
data class TimerStep(
    val study: Pair<Long, Long>?,
    val next: StudyTimer?,
)

/** A part of the morning summary ([Digest]). */
enum class DigestPart(
    val label: String,
) {
    SESSIONS("Sessions"),
    EXAMS("Exams"),
    DUE("Due today"),
    BACKLOG("To watch"),
}

/** Light, dark, or whatever the system uses. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** How the app looks on this device. Kept per device, not synced: a phone and a laptop may differ. */
data class Appearance(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /** Android 12+: colours from the wallpaper instead of the app's own TUM blue. */
    val dynamicColor: Boolean = true,
    /** Index into the course palette for the app's accent instead of TUM blue; null keeps TUM blue. */
    val accent: Int? = null,
)
