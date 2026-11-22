package app.uniplaner.shared.model

import app.uniplaner.shared.sync.SyncRecord
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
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
    const val CONNECTOR = "connector"
}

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
    val submitted: Boolean? = null,
    val score: Double? = null,
    val maxScore: Double? = null,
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
    val submitted: Boolean?,
    val score: Double?,
    val maxScore: Double?,
    val done: Boolean,
    val priority: Int,
    val notes: String?,
    val tags: Set<String>,
)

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
        submitted = s?.submitted,
        score = s?.score,
        maxScore = s?.maxScore,
        done = userBool(UserFields.DONE) ?: (s?.submitted == true),
        priority = userInt(UserFields.PRIORITY) ?: 0,
        notes = userString(UserFields.NOTES),
        tags = user.tags(),
    )
}

data class EventView(
    val id: String,
    val source: EventSource,
    val hidden: Boolean,
    val courseId: String? = null,
    val courseManual: Boolean = false,
)

fun SyncRecord.toEventView(): EventView? {
    if (user.deleted) return null
    val s = sourceAs(EventSource.serializer())?.takeIf { !it.archived } ?: return null
    return EventView(
        id,
        s,
        userBool(UserFields.HIDDEN) == true,
        userCourse() ?: s.courseId,
        courseIsManual(),
    )
}

/** A JSON null in the course field means "back to automatic". */
private fun SyncRecord.courseIsManual(): Boolean = user.fields[UserFields.COURSE_ID]?.value.let { it != null && it !is JsonNull }

/** User override of the course. An empty string means "no course". */
private fun SyncRecord.userCourse(): String? = userString(UserFields.COURSE_ID)?.takeIf { it.isNotEmpty() }

data class CourseView(
    val id: String,
    val title: String,
    val code: String?,
    val url: String?,
    val hidden: Boolean,
) {
    val ref get() = CourseMatcher.Course(id, title, code)
}

fun SyncRecord.toCourseView(): CourseView? {
    if (user.deleted) return null
    val s = sourceAs(CourseSource.serializer())?.takeIf { !it.archived } ?: return null
    return CourseView(id, userString(UserFields.TITLE) ?: s.shortTitle ?: s.title, s.code, s.url, userBool(UserFields.HIDDEN) == true)
}
