package app.tumplanner.shared.model

import app.tumplanner.shared.sync.Conflicts
import app.tumplanner.shared.sync.Hlc
import app.tumplanner.shared.sync.SyncRecord
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Synced collection names. Every connector-produced record lives in one of these. */
object Collections {
    const val COURSE = "course"
    const val EVENT = "event"
    const val LECTURE = "lecture"
    const val TASK = "task"

    /** User-only records: a moment in a recording with a note. */
    const val BOOKMARK = "bookmark"

    /** User-only records of finished (or planned) modules: title, ECTS, grade. */
    const val GRADE = "grade"

    /** User-only records of study time from the timer ([StudyView]). */
    const val STUDY = "study"

    /** User-only records `day:<epoch day>`, tagged `w:<lecture id>` for each recording finished that day. */
    const val ACTIVITY = "activity"

    /** Lecture units from the old Artemis session connector; only still named so the server can clear them. */
    const val UNIT = "unit"
    const val CONNECTOR = "connector"

    /** User-only records of notifications sent ([NoticeView]), shared by all devices. Not in backups: history. */
    const val NOTICE = "notice"

    /** User-only settings records, e.g. [Prefs.CALENDAR]. */
    const val PREF = "pref"
}

/** Ids and tag prefixes of the user settings records in [Collections.PREF]. */
object Prefs {
    /** Tags `series:<key>` hide every event of that series, including ones the source adds later. */
    const val CALENDAR = "pref:calendar"
    const val SERIES = "series:"

    /** What the user customised ([Preferences]), one field per group. */
    const val APP = "pref:app"

    /** Course tags `revised:<epoch day of the week's Monday>`: lecture weeks ticked off in exam prep. */
    const val REVISED = "revised:"
}

/** NavigaTUM page of a TUM room code like `5602.EG.001`. */
fun navigaTumUrl(roomCode: String): String = "https://nav.tum.de/room/$roomCode"

/** Where a record came from. `USER` records have no source part. */
@Serializable
enum class Source { TUMONLINE, MOODLE, ARTEMIS, TUMLIVE, OBSIDIAN, GOODNOTES, USER }

@Serializable
enum class EventKind { LECTURE, TUTORIAL, EXAM, DEADLINE, OTHER }

/** Times are epoch milliseconds (UTC). All-day events start at local midnight and have [allDay] set. */
@Serializable
data class EventSource(
    val origin: Source,
    val title: String,
    val start: Long,
    val end: Long,
    val allDay: Boolean = false,
    val kind: EventKind = EventKind.OTHER,
    val location: String? = null,
    /** TUM room codes like `5602.EG.001`, for NavigaTUM links. */
    val roomCodes: List<String> = emptyList(),
    val description: String? = null,
    val courseId: String? = null,
    /** Course name as the source spells it; used for matching until [courseId] is set. */
    val courseName: String? = null,
    /** Module code like `IN0015`, when the source has one. */
    val courseCode: String? = null,
    val url: String? = null,
    /** Gone at the source. Kept, never deleted. */
    val archived: Boolean = false,
)

@Serializable
data class CourseSource(
    val origin: Source,
    val title: String,
    val shortTitle: String? = null,
    val code: String? = null,
    val semester: String? = null,
    val ects: Double? = null,
    val url: String? = null,
    val archived: Boolean = false,
)

@Serializable
data class TaskSource(
    val origin: Source,
    val title: String,
    val due: Long? = null,
    val courseId: String? = null,
    val courseName: String? = null,
    val url: String? = null,
    val archived: Boolean = false,
)

/** A recorded lecture (TUM Live). [progress] is the watched fraction, 0 to 1. */
@Serializable
data class LectureSource(
    val origin: Source,
    val title: String,
    val start: Long? = null,
    val end: Long? = null,
    val durationSec: Int? = null,
    val progress: Double = 0.0,
    val watched: Boolean = false,
    val courseName: String? = null,
    val courseId: String? = null,
    val room: String? = null,
    val url: String? = null,
    val archived: Boolean = false,
)

@Serializable
enum class ConnectorState {
    OK,
    DEGRADED,
    NEEDS_REAUTH,
    NOT_CONNECTED,

    /** Credential stored, waiting for the user to confirm it at the source (TUMonline token). */
    PENDING,
}

@Serializable
data class ConnectorSource(
    val source: Source,
    val state: ConnectorState,
    val lastSuccess: Long? = null,
    val lastError: String? = null,
    /** Artemis: course record id to its Artemis course page, for courses with a calendar link. */
    val courses: Map<String, String> = emptyMap(),
)

/** Field names of user-owned data. Shared so client and server agree. */
object UserFields {
    const val TITLE = "title"
    const val DUE = "due"
    const val DONE = "done"
    const val PRIORITY = "priority"
    const val NOTES = "notes"
    const val ESTIMATE_MIN = "estimateMin"
    const val HIDDEN = "hidden"
    const val COLOR = "color"
    const val COURSE_ID = "courseId"

    /** Short course name for tight spots like the week grid. */
    const val SHORT = "short"

    /** Courses: whether the course's tasks are mandatory, shown on its tasks. */
    const val TASKS_MANDATORY = "tasksMandatory"

    /** Own events. Times in epoch ms, like [EventSource]. */
    const val START = "start"
    const val END = "end"
    const val ALL_DAY = "allDay"
    const val LOCATION = "location"

    /** Own events from "Plan my week": the task or recording record id the block is for. */
    const val PLAN_FOR = "planFor"

    /** [Prefs.CALENDAR]: lists show only the current semester. */
    const val SEMESTER_ONLY = "semesterOnly"

    /** Own events made as a repeating series: the id they share. */
    const val REPEAT_ID = "repeatId"

    /** Own tasks: days until the next one; ticking one off makes the next. */
    const val REPEAT_DAYS = "repeatDays"

    /** Tasks: a checklist, a JSON array of [CheckItem]. */
    const val CHECKLIST = "checklist"

    /**
     * Tasks: the user's own reminder times for this task, a JSON array of minutes before the deadline; an empty
     * array means no reminders. Absent or null: the device's reminder settings.
     */
    const val REMIND = "remind"

    /**
     * Lectures: the user's watched mark, set offline. The server forwards it to TUM Live on the next sync and then
     * clears it, so the source stays the single truth (and unmarking on the TUM Live website works).
     */
    const val WATCHED = "watched"

    /**
     * Lectures: where the user stopped, as a fraction of the recording from 0 to 1. Saved while playing in the app,
     * forwarded to TUM Live like [WATCHED] and then cleared.
     */
    const val POSITION = "position"

    /** Bookmarks: the recording's record id and the second into it. */
    const val LECTURE = "lecture"
    const val AT_SEC = "atSec"

    /** Grades: ECTS credits and the grade (1.0 best, 5.0 failed; null while not graded yet). */
    const val ECTS = "ects"
    const val GRADE = "grade"
    const val SEMESTER = "semester"

    /** Grades: the grade bonus (from exercises) applies, one step better on a passed exam. */
    const val BONUS = "bonus"

    /** Long text: concurrent edits keep a conflict copy instead of last-write-wins (see `Conflicts`). */
    val TEXT = setOf(NOTES)
}

val ModelJson =
    Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

fun <T> SyncRecord.sourceAs(serializer: KSerializer<T>): T? =
    source?.let {
        runCatching { ModelJson.decodeFromJsonElement(serializer, it) }.getOrNull()
    }

fun <T> encodeSource(
    serializer: KSerializer<T>,
    value: T,
): JsonObject = ModelJson.encodeToJsonElement(serializer, value).jsonObject

private fun SyncRecord.userField(name: String): JsonElement? = user.fields[name]?.value

fun SyncRecord.userString(name: String): String? = userField(name)?.jsonPrimitive?.contentOrNull

fun SyncRecord.userBool(name: String): Boolean? = userField(name)?.jsonPrimitive?.booleanOrNull

fun SyncRecord.userLong(name: String): Long? = userField(name)?.jsonPrimitive?.longOrNull

fun SyncRecord.userInt(name: String): Int? = userField(name)?.jsonPrimitive?.intOrNull

fun SyncRecord.userDouble(name: String): Double? = userField(name)?.jsonPrimitive?.doubleOrNull

/** A to-do item as the UI sees it: source data with user fields on top. */
data class TaskView(
    val id: String,
    val title: String,
    val due: Long?,
    val courseId: String?,
    /** The user picked the course (or "none"); automatic matching must not override it. */
    val courseManual: Boolean,
    val courseName: String?,
    val origin: Source,
    val url: String?,
    val done: Boolean,
    val priority: Int,
    val notes: String?,
    val tags: Set<String>,
    val estimateMin: Int? = null,
    /** Stamp of [notes]; an edit sends it as its base so the server can spot concurrent edits. */
    val notesStamp: Hlc? = null,
    val noteConflicts: List<Conflicts.Copy> = emptyList(),
    val checklist: List<CheckItem> = emptyList(),
    /** When it was ticked off, from the stamp of the done mark; null while open. */
    val doneAt: Long? = null,
    /** Own repeating tasks: days to the next one ([UserFields.REPEAT_DAYS]). */
    val repeatDays: Int? = null,
    /** Reminder times of this task in minutes before it is due ([UserFields.REMIND]); null: the device's settings. */
    val remindMin: List<Int>? = null,
)

/** One step of a task's checklist. */
@Serializable
data class CheckItem(
    val text: String,
    val done: Boolean = false,
)

/**
 * How far back the summaries (Today, the Tasks badge, the widget) still count an open task as overdue. Older ones
 * stay in the Tasks list, but a deadline missed weeks ago (often an exercise the user never ticked off) is not news.
 */
const val OVERDUE_WINDOW_MS = 7L * 24 * 60 * 60 * 1000

/** Open, due before [now] + [aheadMs], and not overdue for longer than [OVERDUE_WINDOW_MS]. */
fun TaskView.dueWithin(
    now: Long,
    aheadMs: Long,
): Boolean = !done && due.let { it != null && it >= now - OVERDUE_WINDOW_MS && it < now + aheadMs }

/** Open and overdue, but within [OVERDUE_WINDOW_MS]. */
fun TaskView.recentlyOverdue(now: Long): Boolean = dueWithin(now, 0)

fun SyncRecord.toTaskView(): TaskView? {
    if (user.deleted) return null
    val s = sourceAs(TaskSource.serializer())
    if (s?.archived == true) return null
    val title = s?.title ?: userString(UserFields.TITLE) ?: return null
    return TaskView(
        id = id,
        title = title,
        due = s?.due ?: userLong(UserFields.DUE),
        courseId = userCourse() ?: s?.courseId,
        courseManual = courseIsManual(),
        courseName = s?.courseName,
        origin = s?.origin ?: Source.USER,
        url = s?.url,
        done = userBool(UserFields.DONE) ?: false,
        priority = userInt(UserFields.PRIORITY) ?: 0,
        notes = userString(UserFields.NOTES),
        tags = user.tags(),
        estimateMin = userInt(UserFields.ESTIMATE_MIN)?.takeIf { it > 0 },
        notesStamp = notesStamp(),
        noteConflicts = Conflicts.copies(user, UserFields.NOTES),
        checklist =
            userField(UserFields.CHECKLIST)
                ?.takeIf { it !is JsonNull }
                ?.let { runCatching { ModelJson.decodeFromJsonElement(ListSerializer(CheckItem.serializer()), it) }.getOrNull() }
                .orEmpty(),
        repeatDays = userInt(UserFields.REPEAT_DAYS)?.takeIf { it > 0 },
        remindMin =
            userField(UserFields.REMIND)
                ?.takeIf { it !is JsonNull }
                ?.let { runCatching { ModelJson.decodeFromJsonElement(ListSerializer(Int.serializer()), it) }.getOrNull() }
                ?.filter { it > 0 },
        doneAt =
            user.fields[UserFields.DONE]
                ?.takeIf { userBool(UserFields.DONE) == true }
                ?.hlc
                ?.wall,
    )
}

private fun SyncRecord.notesStamp(): Hlc? = user.fields[UserFields.NOTES]?.hlc

data class EventView(
    val id: String,
    val source: EventSource,
    val hidden: Boolean,
    val courseId: String? = null,
    val courseManual: Boolean = false,
    /** Hidden because the user hid the whole series or course, not this event. */
    val seriesHidden: Boolean = false,
    val courseHidden: Boolean = false,
    val notes: String? = null,
    val notesStamp: Hlc? = null,
    val noteConflicts: List<Conflicts.Copy> = emptyList(),
    /** A planned work block: the task or recording it is for ([UserFields.PLAN_FOR]). */
    val planFor: String? = null,
    /** Own events of one repeating series share this ([UserFields.REPEAT_ID]). */
    val repeatId: String? = null,
) {
    /** Same course, title and kind: all sessions of one lecture or tutorial. */
    val series: String get() = "${source.origin}|${source.title}|${source.kind}"

    val visible: Boolean get() = !hidden && !seriesHidden && !courseHidden

    /** Made by the user in the app: editable and deletable. */
    val own: Boolean get() = source.origin == Source.USER
}

fun SyncRecord.toEventView(): EventView? {
    if (user.deleted) return null
    val s = (if (source == null) ownEvent() else sourceAs(EventSource.serializer()))?.takeIf { !it.archived } ?: return null
    return EventView(
        id,
        s,
        userBool(UserFields.HIDDEN) == true,
        userCourse() ?: s.courseId,
        courseIsManual(),
        notes = userString(UserFields.NOTES),
        notesStamp = notesStamp(),
        noteConflicts = Conflicts.copies(user, UserFields.NOTES),
        planFor = userString(UserFields.PLAN_FOR),
        repeatId = userString(UserFields.REPEAT_ID),
    )
}

/** An event the user made: everything lives in user fields. Needs a title and a start. */
private fun SyncRecord.ownEvent(): EventSource? {
    val title = userString(UserFields.TITLE)?.takeIf { it.isNotBlank() } ?: return null
    val start = userLong(UserFields.START) ?: return null
    val allDay = userBool(UserFields.ALL_DAY) == true
    val end = userLong(UserFields.END)?.takeIf { it > start } ?: (start + if (allDay) DAY_MS else HOUR_MS)
    return EventSource(
        origin = Source.USER,
        title = title,
        start = start,
        end = end,
        allDay = allDay,
        location = userString(UserFields.LOCATION)?.takeIf { it.isNotBlank() },
    )
}

private const val HOUR_MS = 3_600_000L
private const val DAY_MS = 24 * HOUR_MS

/** A JSON null in the course field means "back to automatic". */
private fun SyncRecord.courseIsManual(): Boolean = user.fields[UserFields.COURSE_ID]?.value.let { it != null && it !is JsonNull }

/** User override of the course. An empty string means "no course". */
private fun SyncRecord.userCourse(): String? = userString(UserFields.COURSE_ID)?.takeIf { it.isNotEmpty() }

data class LectureView(
    val id: String,
    val source: LectureSource,
    val watched: Boolean,
    val courseId: String? = null,
    /** Fraction watched, 0 to 1: the app's own position until TUM Live has it, else TUM Live's. */
    val progress: Double = source.progress,
) {
    /** Minutes still to watch. */
    val remainingMin: Int
        get() = if (watched) 0 else (((source.durationSec ?: 0) * (1 - progress.coerceIn(0.0, 1.0))) / SECONDS_PER_MIN).toInt()

    /** TUM Live's `/w/{slug}/{streamId}` parts, needed to fetch the playable stream. */
    val stream: Pair<String, Long>?
        get() {
            val parts = source.url?.substringAfter("/w/", "")?.split('/') ?: return null
            val slug = parts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: return null
            val streamId = parts.getOrNull(1)?.toLongOrNull() ?: return null
            return slug to streamId
        }
}

private const val SECONDS_PER_MIN = 60

fun SyncRecord.toLectureView(): LectureView? {
    if (user.deleted) return null
    val s = sourceAs(LectureSource.serializer())?.takeIf { !it.archived } ?: return null
    return LectureView(id, s, userBool(UserFields.WATCHED) ?: s.watched, s.courseId, userDouble(UserFields.POSITION) ?: s.progress)
}

data class CourseView(
    val id: String,
    val title: String,
    val code: String?,
    val url: String?,
    val hidden: Boolean,
    val short: String = title,
    /** The user set [short]; otherwise it comes from the source or [CourseMatcher.shortName]. */
    val shortManual: Boolean = false,
    /** The name as the source spells it, for matching; [title] may be renamed by the user. */
    val sourceTitle: String = title,
    /** Index into the app's course palette the user picked; null: one picked from the id. */
    val color: Int? = null,
    /** The user marked the course's tasks as mandatory. */
    val tasksMandatory: Boolean = false,
    /** Lecture weeks revised for the exam, as epoch days of their Mondays ([Prefs.REVISED]). */
    val revised: Set<Long> = emptySet(),
) {
    val ref get() = CourseMatcher.Course(id, sourceTitle, code)
}

fun SyncRecord.toCourseView(): CourseView? {
    if (user.deleted) return null
    val s = sourceAs(CourseSource.serializer())?.takeIf { !it.archived } ?: return null
    val short = userString(UserFields.SHORT)?.takeIf { it.isNotBlank() }
    return CourseView(
        id = id,
        title = userString(UserFields.TITLE) ?: s.title,
        code = s.code,
        url = s.url,
        hidden = userBool(UserFields.HIDDEN) == true,
        short = short ?: s.shortTitle ?: CourseMatcher.shortName(s.title),
        shortManual = short != null,
        sourceTitle = s.title,
        color = userInt(UserFields.COLOR)?.takeIf { it >= 0 },
        tasksMandatory = userBool(UserFields.TASKS_MANDATORY) == true,
        revised =
            user
                .tags()
                .filter { it.startsWith(Prefs.REVISED) }
                .mapNotNull { it.removePrefix(Prefs.REVISED).toLongOrNull() }
                .toSet(),
    )
}
