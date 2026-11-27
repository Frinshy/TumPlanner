package app.uniplaner.data

import app.uniplaner.shared.api.AuthConfig
import app.uniplaner.shared.api.Paths
import app.uniplaner.shared.api.VersionInfo
import app.uniplaner.shared.api.Watch
import app.uniplaner.shared.api.WatchView
import app.uniplaner.shared.client.ApiError
import app.uniplaner.shared.client.AuthClient
import app.uniplaner.shared.client.AuthError
import app.uniplaner.shared.client.BlobStore
import app.uniplaner.shared.client.PersistentSyncStore
import app.uniplaner.shared.client.ServerApi
import app.uniplaner.shared.client.Session
import app.uniplaner.shared.client.SignedOut
import app.uniplaner.shared.model.Activity
import app.uniplaner.shared.model.Backup
import app.uniplaner.shared.model.BookmarkView
import app.uniplaner.shared.model.CheckItem
import app.uniplaner.shared.model.Collections
import app.uniplaner.shared.model.ConnectorSource
import app.uniplaner.shared.model.ConnectorState
import app.uniplaner.shared.model.CourseMatcher
import app.uniplaner.shared.model.CourseView
import app.uniplaner.shared.model.EventView
import app.uniplaner.shared.model.GradeView
import app.uniplaner.shared.model.LectureView
import app.uniplaner.shared.model.ModelJson
import app.uniplaner.shared.model.Prefs
import app.uniplaner.shared.model.Reminder
import app.uniplaner.shared.model.Reminders
import app.uniplaner.shared.model.Source
import app.uniplaner.shared.model.StudyPlanner
import app.uniplaner.shared.model.StudyView
import app.uniplaner.shared.model.TaskView
import app.uniplaner.shared.model.UserFields
import app.uniplaner.shared.model.sourceAs
import app.uniplaner.shared.model.toBookmarkView
import app.uniplaner.shared.model.toCourseView
import app.uniplaner.shared.model.toEventView
import app.uniplaner.shared.model.toGradeView
import app.uniplaner.shared.model.toLectureView
import app.uniplaner.shared.model.toStudyView
import app.uniplaner.shared.model.toTaskView
import app.uniplaner.shared.model.userBool
import app.uniplaner.shared.sync.Conflicts
import app.uniplaner.shared.sync.Edit
import app.uniplaner.shared.sync.Hlc
import app.uniplaner.shared.sync.SyncEngine
import app.uniplaner.shared.sync.SyncResult
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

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

/** A one-off message for the snackbar, with an optional action such as "Undo". Errors stay longer. */
data class Message(
    val text: String,
    val action: String? = null,
    val onAction: (() -> Unit)? = null,
    val error: Boolean = false,
)

/** UI-facing state and actions. One instance per app process; screens only read its flows and call its methods. */
class AppModel(
    private val blobs: BlobStore,
    /** Build-time Supabase project; used until a server names its own ([AuthConfig]) on sign-in or [setServer]. */
    private val supabaseUrl: String,
    publishableKey: String,
    /** Build-time server ([AppConfig.API_URL]); used until the user picks another one on the sign-in screen. */
    val defaultServer: String,
    val notifier: Notifier = NoNotifier,
    /** Whether the device has a network: true, false, or null when the platform cannot tell. */
    private val isOnline: () -> Boolean? = { null },
    /** Called after [WidgetFeed] changed, so a home-screen widget can redraw. */
    private val onWidgetFeed: () -> Unit = {},
    /** Recordings saved on this device for watching offline. */
    val offline: OfflineVideos = NoOfflineVideos,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val http = HttpClient { install(HttpTimeout) { requestTimeoutMillis = TIMEOUT_MS } }
    private val authUrl = MutableStateFlow(supabaseUrl)
    private val auth = AuthClient(http, { authUrl.value }, publishableKey, blobs, ::now)
    private val _server = MutableStateFlow(defaultServer)

    /** Server this device talks to. Only changes while signed out ([setServer]). */
    val server: StateFlow<String> = _server.asStateFlow()

    // A token the server rejects is refreshed once; if the server rejects the fresh one too (another Supabase
    // project, a reset server), the session is dropped so the sign-in screen shows. Local data stays until another
    // account signs in ([claim]).
    val api = ServerApi(http, { _server.value }, auth::accessToken, auth::renew, auth::drop)
    private val kick = Channel<Unit>(Channel.CONFLATED)
    private lateinit var store: PersistentSyncStore
    private lateinit var engine: SyncEngine

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()
    val session: StateFlow<Session?> = auth.session

    private val _tasks = MutableStateFlow(emptyList<TaskView>())
    val tasks: StateFlow<List<TaskView>> = _tasks.asStateFlow()
    private val _courses = MutableStateFlow(emptyList<CourseView>())
    val courses: StateFlow<List<CourseView>> = _courses.asStateFlow()
    private val _events = MutableStateFlow(emptyList<EventView>())
    val events: StateFlow<List<EventView>> = _events.asStateFlow()
    private val _lectures = MutableStateFlow(emptyList<LectureView>())

    /** Recordings (TUM Live), oldest first. */
    val lectures: StateFlow<List<LectureView>> = _lectures.asStateFlow()
    private val _appearance = MutableStateFlow(Appearance())
    val appearance: StateFlow<Appearance> = _appearance.asStateFlow()
    private val _notify = MutableStateFlow(NotifySettings())
    val notify: StateFlow<NotifySettings> = _notify.asStateFlow()
    private var scheduled: List<Reminder>? = null
    private val notifyLock = Mutex()

    /** Keeps refreshes in order, so one that read the store earlier cannot overwrite a newer one. */
    private val refreshLock = Mutex()

    /** Task edits shown before they reach the store, so ticking a task off shows on the very next frame. */
    private val previews = MutableStateFlow(mapOf<String, Pair<Any, (TaskView) -> TaskView>>())
    private val _bookmarks = MutableStateFlow(emptyList<BookmarkView>())

    /** Bookmarks in recordings, by time. */
    val bookmarks: StateFlow<List<BookmarkView>> = _bookmarks.asStateFlow()
    private val _grades = MutableStateFlow(emptyList<GradeView>())

    /** Modules the user entered for the ECTS tracker. */
    val grades: StateFlow<List<GradeView>> = _grades.asStateFlow()
    private val _rate = MutableStateFlow(1f)

    /** The player's speed on this device; the catch-up time is counted at it. */
    val rate: StateFlow<Float> = _rate.asStateFlow()
    private val _autoRemoveDownloads = MutableStateFlow(true)

    /** Downloaded recordings are deleted once watched. Per device. */
    val autoRemoveDownloads: StateFlow<Boolean> = _autoRemoveDownloads.asStateFlow()
    private val _timer = MutableStateFlow<StudyTimer?>(null)

    /** The running study timer, if any. */
    val timer: StateFlow<StudyTimer?> = _timer.asStateFlow()
    private var focusJob: Job? = null
    private val _studies = MutableStateFlow(emptyList<StudyView>())

    /** Study time from the timer, newest first. */
    val studies: StateFlow<List<StudyView>> = _studies.asStateFlow()
    private val _watchedDays = MutableStateFlow(emptyMap<Long, Int>())

    /** Recordings finished per epoch day, for the activity heatmap. */
    val watchedDays: StateFlow<Map<Long, Int>> = _watchedDays.asStateFlow()
    private val _semesterOnly = MutableStateFlow(false)

    /** Lists show only the current semester ([Semester]); synced, so every device agrees. */
    val semesterOnly: StateFlow<Boolean> = _semesterOnly.asStateFlow()
    private val _playing = MutableStateFlow<String?>(null)

    /** Id of the recording open in the player, if any. */
    val playing: StateFlow<String?> = _playing.asStateFlow()
    private val watchCache = mutableMapOf<String, Watch>()
    private val _connectors = MutableStateFlow(emptyList<ConnectorStatus>())
    val connectors: StateFlow<List<ConnectorStatus>> = _connectors.asStateFlow()
    private val _sync = MutableStateFlow(SyncStatus())
    val sync: StateFlow<SyncStatus> = _sync.asStateFlow()

    /** Counts the user's sync requests, so a sync that was already running does not end their spinner. */
    @Volatile private var manualSeq = 0

    @Volatile private var lastAttempt = 0L
    private val _messages = MutableSharedFlow<Message>(extraBufferCapacity = 8)

    /** One-off messages for a snackbar. */
    val messages: SharedFlow<Message> = _messages.asSharedFlow()

    private suspend fun say(text: String) = _messages.emit(Message(text))

    private suspend fun complain(text: String) = _messages.emit(Message(text, error = true))

    private val _link = MutableStateFlow<String?>(null)

    /** Where a tapped notification wants to go ([Links]); the main screen goes there and calls [linkHandled]. */
    val link: StateFlow<String?> = _link.asStateFlow()

    fun openLink(link: String) {
        _link.value = link
    }

    fun linkHandled() {
        _link.value = null
    }

    /** Tells the user what just happened and offers to take it back. */
    private fun offerUndo(
        text: String,
        undo: () -> Unit,
    ) {
        _messages.tryEmit(Message(text, "Undo", undo))
    }

    init {
        scope.launch {
            blobs.read(SERVER)?.let { _server.value = it }
            blobs.read(AUTH_URL)?.let { authUrl.value = it }
            _appearance.value =
                Appearance(
                    ThemeMode.entries.firstOrNull { it.name == blobs.read(THEME) } ?: ThemeMode.SYSTEM,
                    blobs.read(DYNAMIC_COLOR) != "false",
                )
            _notify.value = readNotify()
            _rate.value = playerRate()
            _timer.value = readTimer()
            _autoRemoveDownloads.value = blobs.read(OFFLINE_AUTO_REMOVE) != "false"
            store = PersistentSyncStore.open(blobs)
            engine = SyncEngine(store, api, deviceId(), ::now, ::newId)
            // Never show one account's data to another, even if a past switch did not finish.
            auth.load()?.let { if (blobs.read(OWNER) != it.userId) claim(it) }
            refresh()
            watchFocus()
            _ready.value = true
            // Catch up right after start, not only when the first period runs out.
            requestSync()
            syncLoop()
        }
    }

    suspend fun signIn(
        email: String,
        password: String,
    ) = inModel {
        followServerAuth(_server.value)
        claim(auth.signIn(email, password))
    }

    /** Returns false when Supabase wants the email confirmed first. */
    suspend fun signUp(
        email: String,
        password: String,
    ): Boolean =
        inModel {
            followServerAuth(_server.value)
            auth.signUp(email, password)?.also { claim(it) } != null
        }

    /**
     * Signs in where [server] says ([AuthConfig]), for example the Supabase Auth in its own stack, instead of the
     * build-time project. Unreachable: keeps the current choice. A server without the route: the build-time project.
     */
    private suspend fun followServerAuth(server: String) {
        val url =
            try {
                api
                    .authConfig(server)
                    .supabaseUrl
                    .trim()
                    .trimEnd('/')
                    .takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: supabaseUrl
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: ApiError) {
                if (e.status == HTTP_NOT_FOUND) supabaseUrl else return
            } catch (
                @Suppress("TooGenericExceptionCaught", "SwallowedException") e: Exception,
            ) {
                return
            }
        blobs.write(AUTH_URL, url.takeIf { it != supabaseUrl })
        authUrl.value = url
    }

    /**
     * Runs [block] in the model's scope. Signing in swaps the sign-in screen for the main one, which cancels the
     * screen's coroutines; the work after the session appears (clearing another account's data, the first sync)
     * must not die with it.
     */
    private suspend fun <T> inModel(block: suspend () -> T): T = scope.async { block() }.await()

    /**
     * Switches to another server after checking that its `/health` answers. Blank means the build-time default.
     * Only for the sign-in screen: local data belongs to one server, and signing out has already cleared it.
     * Throws [IllegalArgumentException] with a message for the user when the URL is unusable.
     */
    suspend fun setServer(url: String) {
        check(session.value == null) { "Sign out before switching servers" }
        val target = url.trim().trimEnd('/').ifEmpty { defaultServer }
        require(target.startsWith("http://") || target.startsWith("https://")) { "Start the address with http:// or https://" }
        val ok =
            runCatching {
                val res = http.get(target + Paths.HEALTH)
                res.status.isSuccess() && res.bodyAsText().trim() == "ok"
            }.getOrDefault(false)
        require(ok) { "No UniPlaner server answers at $target" }
        blobs.write(SERVER, target.takeIf { it != defaultServer })
        _server.value = target
        followServerAuth(target)
    }

    /** Local data belongs to one account. Signing in as someone else starts from an empty store. */
    private suspend fun claim(s: Session) {
        if (blobs.read(OWNER) != s.userId) {
            forgetNotified()
            watchCache.clear()
            store.clear()
            blobs.write(OWNER, s.userId)
            _sync.value = SyncStatus()
            refresh()
        }
        requestSync()
    }

    fun signOut() =
        launchCatching {
            auth.signOut()
            _playing.value = null
            watchCache.clear()
            forgetNotified()
            // Unsent edits are lost here; the next account must not see this one's data.
            store.clear()
            // A sync that was still running may write a last page into the emptied store. Forgetting the owner
            // makes the next sign-in, even to the same account, start from an empty store and a full pull.
            blobs.write(OWNER, null)
            _sync.value = SyncStatus()
            refresh()
        }

    /** The server's build, or null when it cannot be reached or is too old to say. */
    suspend fun serverVersion(): VersionInfo? =
        try {
            api.version()
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (
            // Throwable: Ktor's JS/Wasm engine reports network failures as kotlin.Error, not Exception.
            @Suppress("TooGenericExceptionCaught") e: Throwable,
        ) {
            null
        }

    /** Background sync, e.g. after an edit. Batched with other quick requests; shows no spinner. */
    fun requestSync() {
        kick.trySend(Unit)
    }

    /** The user asked to sync (pull to refresh, the sync button, Ctrl+R): runs right away and shows progress. */
    fun syncNow() {
        if (session.value == null) return
        manualSeq++
        _sync.update { it.copy(manual = true) }
        kick.trySend(Unit)
    }

    /**
     * The app came to the front or the network came back. Syncs unless the last attempt was moments ago,
     * so switching windows back and forth does not hammer the server.
     */
    fun wake() {
        if (_sync.value.offline || now() - lastAttempt > WAKE_AFTER_MS) requestSync()
    }

    fun setDone(
        task: TaskView,
        done: Boolean,
    ) {
        editTask(task.id, Edit(set = mapOf(UserFields.DONE to JsonPrimitive(done)))) { it.copy(done = done) }
        if (done) {
            notifier.dismiss(Links.dueTag(task.id))
            // A repeating own task makes its next one; undo takes that back too.
            val next = if (!task.done) nextOf(task)?.also { (id, set) -> edit(id, Edit(set = set)) } else null
            offerUndo("Done: ${task.title}") {
                setDone(task, false)
                next?.let { (id, _) -> launchCatching { engine.delete(Collections.TASK, id).also { afterEdit() } } }
            }
        }
    }

    /** The next task of a repeating own task: same title, course, estimate and checklist (unticked), due later. */
    private fun nextOf(task: TaskView): Pair<String, Map<String, JsonElement>>? {
        val days = task.repeatDays ?: return null
        if (task.origin != Source.USER) return null
        val zone = TimeZone.currentSystemDefault()
        val due = Instant.fromEpochMilliseconds(task.due ?: now()).plus(days, DateTimeUnit.DAY, zone).toEpochMilliseconds()
        val set =
            buildMap {
                put(UserFields.TITLE, JsonPrimitive(task.title))
                put(UserFields.DUE, JsonPrimitive(due))
                put(UserFields.REPEAT_DAYS, JsonPrimitive(days))
                if (task.courseManual) task.courseId?.let { put(UserFields.COURSE_ID, JsonPrimitive(it)) }
                task.estimateMin?.let { put(UserFields.ESTIMATE_MIN, JsonPrimitive(it)) }
                if (task.priority > 0) put(UserFields.PRIORITY, JsonPrimitive(task.priority))
                if (task.checklist.isNotEmpty()) put(UserFields.CHECKLIST, checklistJson(task.checklist.map { it.copy(done = false) }))
            }
        return "user:${newId()}" to set
    }

    /** Own tasks: repeat every [days] days once done; null stops repeating. */
    fun setRepeatDays(
        task: TaskView,
        days: Int?,
    ) = edit(task.id, Edit(set = mapOf(UserFields.REPEAT_DAYS to (days?.let(::JsonPrimitive) ?: JsonNull))))

    fun setChecklist(
        task: TaskView,
        items: List<CheckItem>,
    ) = editTask(task.id, Edit(set = mapOf(UserFields.CHECKLIST to checklistJson(items)))) { it.copy(checklist = items) }

    private fun checklistJson(items: List<CheckItem>): JsonElement =
        ModelJson.encodeToJsonElement(ListSerializer(CheckItem.serializer()), items)

    /** Own events: creates all of [drafts] as one repeating series (they share a repeat id). */
    fun saveEventSeries(drafts: List<EventDraft>) {
        val series = newId()
        launchCatching {
            for (d in drafts) {
                engine.edit(
                    Collections.EVENT,
                    "user:${newId()}",
                    Edit(
                        set =
                            eventFields(d) + (UserFields.REPEAT_ID to JsonPrimitive(series)),
                    ),
                )
            }
            afterEdit()
        }
    }

    /** Deletes several own events at once, with one undo. */
    fun deleteEvents(
        events: List<EventView>,
        text: String,
    ) = launchCatching {
        val own = events.filter { it.own }
        for (e in own) engine.delete(Collections.EVENT, e.id)
        afterEdit()
        offerUndo(text) {
            launchCatching {
                for (e in own) engine.delete(Collections.EVENT, e.id, deleted = false)
                afterEdit()
            }
        }
    }

    /**
     * Ticks a task off from outside the app's screens: the deadlines widget. Waits for the store to load (the widget
     * may start the app's process) and returns once the edit is stored and the widget feed rewritten; the sync to the
     * server follows on its own. A task that is gone or already done is left alone.
     */
    suspend fun markDone(taskId: String) {
        ready.first { it }
        val task = _tasks.value.firstOrNull { it.id == taskId && !it.done } ?: return
        notifier.dismiss(Links.dueTag(taskId))
        try {
            engine.edit(Collections.TASK, taskId, Edit(set = mapOf(UserFields.DONE to JsonPrimitive(true))))
            nextOf(task)?.let { (id, set) -> engine.edit(Collections.TASK, id, Edit(set = set)) }
        } finally {
            afterEdit()
        }
    }

    fun setPriority(
        task: TaskView,
        priority: Int,
    ) = editTask(task.id, Edit(set = mapOf(UserFields.PRIORITY to JsonPrimitive(priority)))) { it.copy(priority = priority) }

    /** [courseId] null: back to automatic matching. Empty string: explicitly no course. */
    fun setCourse(
        task: TaskView,
        courseId: String?,
    ) = edit(task.id, Edit(set = mapOf(UserFields.COURSE_ID to (courseId?.let(::JsonPrimitive) ?: JsonNull))))

    fun setHidden(
        event: EventView,
        hidden: Boolean,
    ) = edit(event.id, Edit(set = mapOf(UserFields.HIDDEN to JsonPrimitive(hidden))), Collections.EVENT)

    /** Hides every session of [series] (see [EventView.series]), also ones that show up later. */
    fun setSeriesHidden(
        series: String,
        hidden: Boolean,
    ) {
        val tag = setOf(Prefs.SERIES + series)
        edit(Prefs.CALENDAR, if (hidden) Edit(addTags = tag) else Edit(removeTags = tag), Collections.PREF)
    }

    /** Hidden courses keep their tasks; only their sessions leave the calendar and Today. */
    fun setSemesterOnly(on: Boolean) =
        edit(Prefs.CALENDAR, Edit(set = mapOf(UserFields.SEMESTER_ONLY to JsonPrimitive(on))), Collections.PREF)

    fun setCourseHidden(
        courseId: String,
        hidden: Boolean,
    ) = edit(courseId, Edit(set = mapOf(UserFields.HIDDEN to JsonPrimitive(hidden))), Collections.COURSE)

    /** Blank goes back to the automatic short name. */
    fun setCourseShort(
        courseId: String,
        short: String,
    ) = edit(
        courseId,
        Edit(set = mapOf(UserFields.SHORT to (short.trim().takeIf { it.isNotEmpty() }?.let(::JsonPrimitive) ?: JsonNull))),
        Collections.COURSE,
    )

    /** [index] into the course palette; null goes back to the automatic colour. */
    fun setCourseColor(
        courseId: String,
        index: Int?,
    ) = edit(courseId, Edit(set = mapOf(UserFields.COLOR to (index?.let(::JsonPrimitive) ?: JsonNull))), Collections.COURSE)

    fun addTask(
        title: String,
        due: Long?,
        courseId: String? = null,
        important: Boolean = false,
    ) {
        val set =
            buildMap {
                put(UserFields.TITLE, JsonPrimitive(title.trim()))
                due?.let { put(UserFields.DUE, JsonPrimitive(it)) }
                courseId?.let { put(UserFields.COURSE_ID, JsonPrimitive(it)) }
                if (important) put(UserFields.PRIORITY, JsonPrimitive(1))
            }
        edit("user:${newId()}", Edit(set = set))
    }

    /** Shows right away; the server passes it on to TUM Live on its next run. */
    fun setWatched(
        lecture: LectureView,
        watched: Boolean,
    ) {
        edit(lecture.id, Edit(set = mapOf(UserFields.WATCHED to JsonPrimitive(watched))), Collections.LECTURE)
        logWatched(lecture.id, watched)
        if (watched) offerUndo("Marked as watched") { setWatched(lecture, false) }
    }

    /** Creates a bookmark when [id] is null, else changes its note. */
    fun saveBookmark(
        id: String?,
        lectureId: String,
        atSec: Int,
        note: String,
    ) = edit(
        id ?: "user:${newId()}",
        Edit(
            set =
                mapOf(
                    UserFields.LECTURE to JsonPrimitive(lectureId),
                    UserFields.AT_SEC to JsonPrimitive(atSec),
                    UserFields.NOTES to JsonPrimitive(note.trim()),
                ),
        ),
        Collections.BOOKMARK,
    )

    fun deleteBookmark(id: String) = remove(Collections.BOOKMARK, id, "Bookmark deleted")

    /** Creates a module entry when [id] is null, else updates it. [grade] null: not graded yet. */
    fun saveGrade(
        id: String?,
        title: String,
        ects: Double,
        grade: Double?,
        semester: String,
        courseId: String?,
        bonus: Boolean = false,
    ) = edit(
        id ?: "user:${newId()}",
        Edit(
            set =
                mapOf(
                    UserFields.TITLE to JsonPrimitive(title.trim()),
                    UserFields.ECTS to JsonPrimitive(ects),
                    UserFields.GRADE to (grade?.let(::JsonPrimitive) ?: JsonNull),
                    UserFields.SEMESTER to (semester.trim().takeIf { it.isNotEmpty() }?.let(::JsonPrimitive) ?: JsonNull),
                    UserFields.COURSE_ID to (courseId?.let(::JsonPrimitive) ?: JsonNull),
                    UserFields.BONUS to JsonPrimitive(bonus),
                ),
        ),
        Collections.GRADE,
    )

    /** Exam prep: ticks the lecture week starting on the Monday [mondayEpochDay] off as revised, or not. */
    fun setRevised(
        courseId: String,
        mondayEpochDay: Long,
        revised: Boolean,
    ) {
        val tag = setOf(Prefs.REVISED + mondayEpochDay)
        edit(courseId, if (revised) Edit(addTags = tag) else Edit(removeTags = tag), Collections.COURSE)
    }

    fun deleteGrade(id: String) = remove(Collections.GRADE, id, "Module deleted")

    fun openPlayer(lecture: LectureView) {
        _playing.value = lecture.id
    }

    fun closePlayer() {
        _playing.value = null
        scope.launch { removeWatchedDownloads() }
    }

    /**
     * Signed stream URLs, fetched through the server (it holds the TUM Live session). Reused until shortly
     * before the signature runs out. A 409 means the session ended; the next sync shows that on Connections.
     */
    suspend fun watch(lecture: LectureView): Watch {
        // A saved copy plays without a network and without asking the server.
        offline.meta(lecture.id)?.let { meta ->
            runCatching { ModelJson.decodeFromString(Watch.serializer(), meta) }.getOrNull()?.let { return it }
        }
        watchCache[lecture.id]?.takeIf { it.expiresAt > now() + WATCH_MARGIN_MS }?.let { return it }
        val (slug, streamId) = lecture.stream ?: error("This recording has no TUM Live link")
        return try {
            api.tumLiveWatch(slug, streamId).also { watchCache[lecture.id] = it }
        } catch (e: ApiError) {
            if (e.status == HTTP_CONFLICT) requestSync()
            throw e
        }
    }

    /**
     * Saves where playback stopped, as a fraction of the recording. Works offline; the server forwards it to
     * TUM Live on its next run. Near the end the recording also counts as watched. [end] is where the lecturer's
     * cut ends the recording, as a fraction too; "near the end" is measured against it.
     */
    fun savePosition(
        lecture: LectureView,
        fraction: Double,
        end: Double = 1.0,
    ) {
        val f = fraction.coerceIn(0.0, 1.0)
        val set =
            buildMap {
                put(UserFields.POSITION, JsonPrimitive(f))
                if (f >= WATCHED_AT * end.coerceIn(0.0, 1.0) && !lecture.watched) put(UserFields.WATCHED, JsonPrimitive(true))
            }
        edit(lecture.id, Edit(set = set), Collections.LECTURE)
        if (UserFields.WATCHED in set) logWatched(lecture.id, true)
    }

    /**
     * Saves [lecture] on this device: the combined view (else the first one), with chapters and silences so the
     * player works offline as it does online.
     */
    fun download(lecture: LectureView) =
        launchCatching {
            val w = watch(lecture)
            val view = w.views.firstOrNull { it.kind == WatchView.Kind.COMBINED } ?: w.views.firstOrNull() ?: error("Nothing to download")
            val saved = w.copy(views = listOf(view), expiresAt = Long.MAX_VALUE)
            offline.download(lecture.id, view.url, lecture.source.title, ModelJson.encodeToString(Watch.serializer(), saved))
            say("Downloading “${lecture.source.title}”")
        }

    fun removeDownload(lecture: LectureView) {
        offline.remove(lecture.id)
        watchCache.remove(lecture.id)
    }

    fun setAutoRemoveDownloads(on: Boolean) {
        _autoRemoveDownloads.value = on
        scope.launch { blobs.write(OFFLINE_AUTO_REMOVE, on.toString()) }
        if (on) scope.launch { removeWatchedDownloads() }
    }

    /** Watched recordings no longer need their copy; never the one playing, which may still be near its end. */
    private fun removeWatchedDownloads() {
        if (!_autoRemoveDownloads.value || !offline.supported) return
        val saved = offline.downloads.value
        if (saved.isEmpty()) return
        _lectures.value
            .filter { it.watched && it.id in saved && it.id != _playing.value }
            .forEach { offline.remove(it.id) }
    }

    /** Starts the study timer for [courseId]; [focusMin] makes it a focus block that ends by itself. */
    fun startTimer(
        courseId: String?,
        focusMin: Int?,
    ) {
        val t = StudyTimer(now(), courseId, focusMin)
        _timer.value = t
        scope.launch {
            blobs.write(TIMER, listOf(t.start, t.courseId.orEmpty(), t.focusMin ?: "").joinToString("|"))
            notifyChanges()
        }
        watchFocus()
    }

    /** Stops the timer and keeps the time as a study session (from a minute on). */
    fun stopTimer() {
        val t = _timer.value ?: return
        saveStudy(t, minOf(now(), t.end ?: Long.MAX_VALUE))
    }

    private fun saveStudy(
        t: StudyTimer,
        end: Long,
    ) {
        _timer.value = null
        focusJob?.cancel()
        scope.launch {
            blobs.write(TIMER, "")
            notifyChanges()
        }
        if (end - t.start < MIN_STUDY_MS) return
        val set =
            buildMap {
                put(UserFields.START, JsonPrimitive(t.start))
                put(UserFields.END, JsonPrimitive(end))
                t.courseId?.let { put(UserFields.COURSE_ID, JsonPrimitive(it)) }
            }
        edit("user:${newId()}", Edit(set = set), Collections.STUDY)
    }

    fun deleteStudy(id: String) = remove(Collections.STUDY, id, "Study time deleted")

    /** A focus block ends by itself at its end, also when that passed while the app was closed. */
    private fun watchFocus() {
        focusJob?.cancel()
        val t = _timer.value ?: return
        val end = t.end ?: return
        focusJob =
            scope.launch {
                while (now() < end) delay((end - now()).coerceIn(1, FOCUS_STEP_MS))
                if (_timer.value == t) saveStudy(t, end)
            }
    }

    private suspend fun readTimer(): StudyTimer? {
        val parts = blobs.read(TIMER)?.split('|')?.takeIf { it.size == 3 } ?: return null
        val start = parts[0].toLongOrNull() ?: return null
        return StudyTimer(start, parts[1].ifEmpty { null }, parts[2].toIntOrNull())
    }

    /** Reminders that are not deadlines: the end of a running focus block, and the morning summaries. */
    private fun otherReminders(): List<Reminder> {
        val settings = _notify.value
        val digest =
            if (settings.digest) {
                Digest.reminders(now(), settings.digestMin, _events.value, _tasks.value, _lectures.value, _courses.value)
            } else {
                emptyList()
            }
        val t = _timer.value
        val end = t?.end ?: return digest
        val course = t.courseId?.let { id -> _courses.value.firstOrNull { it.id == id }?.short }
        val what = listOfNotNull("${t.focusMin} min", course?.let { "of $it" }).joinToString(" ")
        return digest + Reminder("focus:${t.start}", end, "Focus time is up", "$what done. Take a short break.", "", Links.TIMER)
    }

    /** Notes on today's activity record that [lectureId] was finished (or takes it back), for the heatmap. */
    private fun logWatched(
        lectureId: String,
        watched: Boolean,
    ) {
        val today =
            Clock.System
                .now()
                .toLocalDateTime(TimeZone.currentSystemDefault())
                .date
                .toEpochDays()
        val tag = setOf(Activity.WATCHED_TAG + lectureId)
        edit(Activity.dayId(today), if (watched) Edit(addTags = tag) else Edit(removeTags = tag), Collections.ACTIVITY)
    }

    suspend fun playerRate(): Float = blobs.read(RATE)?.toFloatOrNull() ?: 1f

    fun setPlayerRate(rate: Float) {
        _rate.value = rate
        scope.launch { blobs.write(RATE, rate.toString()) }
    }

    /**
     * Adds [blocks] from "Plan my week" as own events, each linked to its task or recording and coloured by its
     * course, and deletes [replace] (the earlier plan). One undo takes all of it back.
     */
    fun savePlan(
        blocks: List<StudyPlanner.Block>,
        replace: List<EventView>,
    ) = launchCatching {
        val added = blocks.map { "user:${newId()}" to it }
        for ((id, b) in added) {
            val name = if (b.work.kind == StudyPlanner.Kind.RECORDING) "Watch: ${b.work.title}" else b.work.title
            val title = if (b.parts > 1) "$name (${b.part}/${b.parts})" else name
            val set =
                buildMap {
                    put(UserFields.TITLE, JsonPrimitive(title))
                    put(UserFields.START, JsonPrimitive(b.start))
                    put(UserFields.END, JsonPrimitive(b.end))
                    put(UserFields.ALL_DAY, JsonPrimitive(false))
                    put(UserFields.PLAN_FOR, JsonPrimitive(b.work.id))
                    b.work.courseId?.let { put(UserFields.COURSE_ID, JsonPrimitive(it)) }
                }
            engine.edit(Collections.EVENT, id, Edit(set = set))
        }
        for (e in replace) engine.delete(Collections.EVENT, e.id)
        afterEdit()
        val text = if (blocks.size == 1) "Planned 1 block" else "Planned ${blocks.size} blocks"
        offerUndo(text) {
            launchCatching {
                for ((id, _) in added) engine.delete(Collections.EVENT, id)
                for (e in replace) engine.delete(Collections.EVENT, e.id, deleted = false)
                afterEdit()
            }
        }
    }

    /** Minutes of work; null clears it. */
    fun setEstimate(
        task: TaskView,
        minutes: Int?,
    ) = edit(task.id, Edit(set = mapOf(UserFields.ESTIMATE_MIN to (minutes?.let(::JsonPrimitive) ?: JsonNull))))

    /** Own tasks only: connector tasks take title and due date from their source. */
    fun setTaskBasics(
        task: TaskView,
        title: String,
        due: Long?,
    ) = edit(
        task.id,
        Edit(set = mapOf(UserFields.TITLE to JsonPrimitive(title.trim()), UserFields.DUE to (due?.let(::JsonPrimitive) ?: JsonNull))),
    )

    /**
     * [base]: stamp of the notes the user started editing from ([Conflicts.NONE] if there were none).
     * When someone else changed them meanwhile, the server keeps the older text as a conflict copy.
     */
    fun setNotes(
        id: String,
        collection: String,
        text: String,
        base: Hlc?,
    ) = edit(
        id,
        Edit(set = mapOf(UserFields.NOTES to JsonPrimitive(text)), bases = mapOf(UserFields.NOTES to (base ?: Conflicts.NONE))),
        collection,
    )

    enum class Resolve { USE_COPY, KEEP_BOTH, DISCARD }

    fun resolveConflict(
        id: String,
        collection: String,
        current: String?,
        copy: Conflicts.Copy,
        how: Resolve,
    ) {
        val notes =
            when (how) {
                Resolve.USE_COPY -> copy.text
                Resolve.KEEP_BOTH -> listOfNotNull(current?.takeIf { it.isNotBlank() }, copy.text).joinToString("\n\n")
                Resolve.DISCARD -> null
            }
        val set =
            buildMap {
                put(copy.field, JsonNull)
                notes?.let { put(UserFields.NOTES, JsonPrimitive(it)) }
            }
        edit(id, Edit(set = set), collection)
    }

    /** Creates an own event when [id] is null, else updates it. */
    fun saveEvent(
        id: String?,
        draft: EventDraft,
    ) = edit(id ?: "user:${newId()}", Edit(set = eventFields(draft)), Collections.EVENT)

    private fun eventFields(draft: EventDraft): Map<String, JsonElement> =
        mapOf(
            UserFields.TITLE to JsonPrimitive(draft.title.trim()),
            UserFields.START to JsonPrimitive(draft.start),
            UserFields.END to JsonPrimitive(draft.end),
            UserFields.ALL_DAY to JsonPrimitive(draft.allDay),
            UserFields.LOCATION to (
                draft.location
                    .trim()
                    .takeIf { it.isNotEmpty() }
                    ?.let(::JsonPrimitive) ?: JsonNull
            ),
        )

    /** Own events only; imported ones get hidden instead. */
    fun deleteEvent(event: EventView) {
        if (event.own) remove(Collections.EVENT, event.id, "Event deleted")
    }

    /** Deletes any task; the UI offers it for own tasks only, since connector tasks are marked done instead. */
    fun deleteTask(task: TaskView) = remove(Collections.TASK, task.id, "Task deleted")

    /** Deletes a record (a tombstone, so it syncs) and offers to bring it back. */
    private fun remove(
        collection: String,
        id: String,
        text: String,
    ) = launchCatching {
        engine.delete(collection, id)
        afterEdit()
        offerUndo(text) {
            launchCatching {
                engine.delete(collection, id, deleted = false)
                afterEdit()
            }
        }
    }

    /** Returns whether it worked, so the form keeps what was typed when it did not. */
    suspend fun connect(
        source: Source,
        secret: String,
    ): Boolean =
        inModel {
            val info = runReporting { api.connect(source, secret) } ?: return@inModel false
            requestSync()
            when (info.state) {
                ConnectorState.OK -> say("${source.label} connected")
                ConnectorState.PENDING -> say("Almost there: confirm the token in TUMonline")
                else -> complain("${source.label} did not connect: ${info.lastError ?: "check what you pasted"}")
            }
            info.state == ConnectorState.OK || info.state == ConnectorState.PENDING
        }

    /**
     * The calendar subscription link: [renew] makes a new one (the old one stops working), else the current one.
     * Null when there is none or the server could not be reached (that is reported).
     */
    suspend fun calendarFeed(renew: Boolean = false): String? =
        inModel {
            runReporting { if (renew) api.newCalendarFeed() else api.calendarFeed() }?.path?.let { _server.value.trimEnd('/') + it }
        }

    /** Everything the user owns as one JSON file ([Backup]). */
    suspend fun exportBackup(): String = inModel { Backup.encode(Backup.COLLECTIONS.flatMap { store.records(it) }, now()) }

    /** Merges a backup back in as edits (nothing is deleted) and syncs it. Reports how it went. */
    fun importBackup(text: String) =
        launchCatching {
            val file =
                try {
                    Backup.decode(text)
                } catch (e: IllegalArgumentException) {
                    complain(e.message ?: "This is not a UniPlaner backup")
                    return@launchCatching
                }
            for (r in file.records) engine.edit(r.collection, r.id, Edit(set = r.fields, addTags = r.tags.toSet()))
            afterEdit()
            say(if (file.records.size == 1) "Imported 1 record" else "Imported ${file.records.size} records")
        }

    /** Turns the calendar subscription off; calendars subscribed to it stop updating. */
    suspend fun deleteCalendarFeed(): Boolean = inModel { runReporting { api.deleteCalendarFeed() } != null }

    /** Sets [courseId]'s Artemis calendar link; blank removes it. Its deadlines then show in that course. */
    fun setArtemisLink(
        courseId: String,
        url: String,
    ) = launchCatching {
        val info = api.setArtemisLink(courseId, url.trim().takeIf { it.isNotEmpty() })
        say(
            when {
                url.isBlank() -> "Artemis link removed"
                info.state == ConnectorState.OK -> "Artemis linked"
                else -> "Artemis did not link: ${info.lastError ?: "check the calendar link"}"
            },
        )
        requestSync()
    }

    /** The server asks TUMonline for a token; the user confirms it there, and the connector turns OK on its own. */
    fun requestTumOnlineToken(tumId: String) =
        launchCatching {
            api.requestTumOnlineToken(tumId)
            say("Token requested. Confirm \"UniPlaner\" in TUMonline (Token-Verwaltung).")
            requestSync()
        }

    fun disconnect(source: Source) =
        launchCatching {
            api.disconnect(source)
            say("${source.label} disconnected")
            requestSync()
        }

    /** Waits for the server to fetch [source], then says how it went. */
    fun syncConnector(source: Source) =
        launchCatching {
            val info = api.syncNow(source)
            requestSync()
            when (info.state) {
                ConnectorState.OK -> say("${source.label} is up to date")
                ConnectorState.PENDING -> say("TUMonline still waits for you to confirm the token")
                ConnectorState.NEEDS_REAUTH -> complain("${source.label} needs a new login")
                else -> complain("${source.label}: ${info.lastError ?: "update failed, retrying later"}")
            }
        }

    /** So the user can see what a notification looks like here, and that they arrive at all. */
    fun testNotification() {
        notifier.show(
            Notice(NoticeKind.NEWS, "test", "Notifications work", "This is how UniPlaner tells you about deadlines and news."),
        )
    }

    private fun edit(
        id: String,
        edit: Edit,
        collection: String = Collections.TASK,
    ) = launchCatching {
        engine.edit(collection, id, edit)
        afterEdit()
    }

    /** Like [edit] for a task, but shows [preview] of the change right away. */
    private fun editTask(
        id: String,
        edit: Edit,
        preview: (TaskView) -> TaskView,
    ) {
        val token = Any()
        previews.update { it + (id to (token to preview)) }
        _tasks.update { list -> list.map { if (it.id == id) preview(it) else it } }
        launchCatching {
            try {
                engine.edit(Collections.TASK, id, edit)
            } finally {
                // Dropped before the refresh: from here on the store holds the change (or the edit failed and
                // the refresh shows the truth again). Only this edit's own preview, not a newer one on the same task.
                previews.update { if (it[id]?.first === token) it - id else it }
                afterEdit()
            }
        }
    }

    private suspend fun afterEdit() {
        refresh()
        requestSync()
    }

    private suspend fun syncLoop() {
        var failures = 0
        while (true) {
            // Wake on demand, else on a timer: every couple of minutes while all is well, and sooner (backing
            // off) while the server cannot be reached, so the app catches up on its own once it is back.
            val wait = if (failures == 0) PERIOD_MS else (RETRY_MS shl (failures - 1).coerceAtMost(RETRY_STEPS)).coerceAtMost(PERIOD_MS)
            withTimeoutOrNull(wait) { kick.receive() }
            // A small delay batches quick successive edits; the user asking waits for nothing.
            if (!_sync.value.manual) delay(DEBOUNCE_MS)
            if (auth.session.value == null) {
                _sync.update { it.copy(manual = false) }
                continue
            }
            failures = if (syncOnce()) 0 else failures + 1
        }
    }

    /** One push and pull. Returns whether it reached the server. */
    private suspend fun syncOnce(): Boolean {
        val asked = manualSeq
        lastAttempt = now()
        _sync.update { it.copy(running = true) }
        val res = engine.sync()
        val failure = (res as? SyncResult.Failed)?.error
        val connection =
            when {
                failure == null -> Connection.OK
                failure is ApiError -> Connection.SERVER_ERROR
                isOnline() == false -> Connection.NO_INTERNET
                else -> Connection.UNREACHABLE
            }
        val error =
            when {
                failure == null -> null
                failure is SignedOut -> "Signed out, please sign in again"
                failure is ApiError -> "Server error (${failure.message}). Changes are kept on this device."
                connection == Connection.NO_INTERNET -> "No internet connection. Changes are kept on this device."
                else -> "Can't reach the server. Changes are kept on this device."
            }
        val pending = store.pendingCount()
        _sync.update {
            it.copy(
                running = false,
                // A request that came in while this sync ran gets its own run; keep its spinner until then.
                manual = it.manual && manualSeq > asked,
                pending = pending,
                lastSuccess = if (failure == null) now() else it.lastSuccess,
                connection = connection,
                error = error,
            )
        }
        refresh()
        return failure == null
    }

    private suspend fun refresh() = refreshLock.withLock { refreshLocked() }

    private suspend fun refreshLocked() {
        val allCourses = store.records(Collections.COURSE).mapNotNull { it.toCourseView() }.sortedBy { it.title }
        val refs = allCourses.map { it.ref }
        val stored = store.records(Collections.TASK).mapNotNull { it.toTaskView()?.matched(refs) }
        val shown = previews.value
        val allTasks = if (shown.isEmpty()) stored else stored.map { t -> shown[t.id]?.second?.invoke(t) ?: t }
        val hiddenCourses = allCourses.filter { it.hidden }.map { it.id }.toSet()
        val pref = store.records(Collections.PREF).firstOrNull { it.id == Prefs.CALENDAR }
        val hiddenSeries = hiddenSeries()
        val events =
            store.records(Collections.EVENT).mapNotNull { r ->
                r.toEventView()?.matched(refs)?.let { e ->
                    e.copy(seriesHidden = e.series in hiddenSeries, courseHidden = e.courseId in hiddenCourses)
                }
            }
        val allLectures =
            store
                .records(Collections.LECTURE)
                .mapNotNull { r ->
                    r.toLectureView()?.let { l ->
                        if (l.courseId != null) l else l.copy(courseId = CourseMatcher.match(refs, null, l.source.courseName))
                    }
                }.sortedBy { it.source.start ?: Long.MAX_VALUE }
        // "Only this semester": what belongs to earlier semesters drops out of every list; the calendar keeps its
        // history. Nothing is deleted, so switching it off brings it all back.
        val semesterOnly = pref?.userBool(UserFields.SEMESTER_ONLY) == true
        _semesterOnly.value = semesterOnly
        val shownNow = if (semesterOnly) Semester.current(now()).only(allCourses, allTasks, allLectures, events) else null
        _courses.value = shownNow?.courses ?: allCourses
        _tasks.value = shownNow?.tasks ?: allTasks
        _events.value = events
        _lectures.value = shownNow?.lectures ?: allLectures
        _bookmarks.value = store.records(Collections.BOOKMARK).mapNotNull { it.toBookmarkView() }.sortedBy { it.atSec }
        _watchedDays.value =
            store
                .records(Collections.ACTIVITY)
                .mapNotNull { r ->
                    Activity.epochDayOf(r.id)?.let { it to r.user.tags().count { t -> t.startsWith(Activity.WATCHED_TAG) } }
                }.filter { it.second > 0 }
                .toMap()
        _studies.value = store.records(Collections.STUDY).mapNotNull { it.toStudyView() }.sortedByDescending { it.start }
        _grades.value = store.records(Collections.GRADE).mapNotNull { it.toGradeView() }.sortedBy { it.title.lowercase() }
        val known = store.records(Collections.CONNECTOR).mapNotNull { it.sourceAs(ConnectorSource.serializer()) }.associateBy { it.source }
        _connectors.value =
            CONNECTABLE.map { s ->
                known[s]?.let { ConnectorStatus(s, it.state, it.lastSuccess, it.lastError, it.courses) }
                    ?: ConnectorStatus(s, ConnectorState.NOT_CONNECTED, null, null)
            }
        val pending = store.pendingCount()
        _sync.update { it.copy(pending = pending) }
        writeWidgetFeed()
        notifyChanges()
        removeWatchedDownloads()
    }

    private var lastFeed: String? = null

    private suspend fun writeWidgetFeed() {
        val feed = WidgetFeed.encode(_events.value, _tasks.value, _courses.value, now(), _lectures.value)
        if (feed == lastFeed) return
        lastFeed = feed
        blobs.write(WidgetFeed.BLOB, feed)
        onWidgetFeed()
    }

    fun setAppearance(appearance: Appearance) {
        _appearance.value = appearance
        scope.launch {
            blobs.write(THEME, appearance.theme.name)
            blobs.write(DYNAMIC_COLOR, appearance.dynamicColor.toString())
        }
    }

    fun setNotify(settings: NotifySettings) {
        val s = if (settings.offsets.isEmpty()) settings.copy(offsets = Reminders.DEFAULT_MIN) else settings
        _notify.value = s
        scope.launch {
            blobs.write(NOTIFY_DEADLINES, s.deadlines.toString())
            blobs.write(NOTIFY_OFFSETS, s.offsets.sortedDescending().joinToString(","))
            blobs.write(NOTIFY_RECORDINGS, s.recordings.toString())
            blobs.write(NOTIFY_EXERCISES, s.exercises.toString())
            blobs.write(NOTIFY_CONNECTIONS, s.connections.toString())
            blobs.write(NOTIFY_DIGEST, if (s.digest) s.digestMin.toString() else "")
            notifyChanges()
        }
    }

    /** Before the news setting was split up, one switch stood for all three; it is their default. */
    private suspend fun readNotify(): NotifySettings {
        val news = blobs.read(NOTIFY_NEWS) != "false"

        suspend fun flag(key: String) = blobs.read(key)?.let { it != "false" } ?: news
        val offsets =
            blobs
                .read(NOTIFY_OFFSETS)
                ?.split(',')
                ?.mapNotNull { it.trim().toIntOrNull() }
                ?.filter { it in Reminders.OPTIONS_MIN }
                ?.takeIf { it.isNotEmpty() }
                ?: Reminders.DEFAULT_MIN
        return NotifySettings(
            deadlines = blobs.read(NOTIFY_DEADLINES) != "false",
            offsets = offsets,
            recordings = flag(NOTIFY_RECORDINGS),
            exercises = flag(NOTIFY_EXERCISES),
            connections = flag(NOTIFY_CONNECTIONS),
            digest = blobs.read(NOTIFY_DIGEST)?.toIntOrNull() != null,
            digestMin = blobs.read(NOTIFY_DIGEST)?.toIntOrNull() ?: NotifySettings.DEFAULT_DIGEST_MIN,
        )
    }

    /**
     * Reschedules deadline reminders and announces what is new since the last look: recordings, Artemis exercises,
     * connectors that need a new login. The first look only records a baseline, so a fresh install stays quiet.
     */
    private suspend fun notifyChanges() = notifyLock.withLock { notifyChangesLocked() }

    private suspend fun notifyChangesLocked() {
        val n = notifier
        val settings = _notify.value
        val now = now()
        val courseNames = _courses.value.associate { it.id to it.title }
        val reminders =
            (if (settings.deadlines) Reminders.deadlines(_tasks.value, { courseNames[it] }, now, settings.offsets) else emptyList()) +
                otherReminders()
        if (reminders != scheduled) {
            scheduled = reminders
            n.schedule(reminders)
        }
        // Recordings: only fresh ones. A course added later brings its whole archive, which is not news.
        val lectures = _lectures.value
        newSince(KNOWN_LECTURES, lectures.map { it.id }.toSet()) { added ->
            val fresh = lectures.filter { it.id in added && (it.source.start ?: now) > now - FRESH_MS }
            if (!settings.recordings || fresh.isEmpty()) return@newSince
            val one = fresh.singleOrNull()
            n.show(
                Notice(
                    NoticeKind.NEWS,
                    "recordings",
                    if (one != null) "New recording" else "${fresh.size} new recordings",
                    if (one != null) {
                        listOfNotNull(one.source.title, courseNames[one.courseId] ?: one.source.courseName).joinToString(" · ")
                    } else {
                        Reminders.list(fresh.map { it.source.title })
                    },
                    Links.LECTURES,
                ),
            )
        }
        // Artemis exercises: only ones still open.
        val exercises = _tasks.value.filter { it.origin == Source.ARTEMIS }
        newSince(KNOWN_EXERCISES, exercises.map { it.id }.toSet()) { added ->
            val open = exercises.filter { it.id in added && !it.done && (it.due ?: Long.MAX_VALUE) > now }
            if (!settings.exercises || open.isEmpty()) return@newSince
            val one = open.singleOrNull()
            n.show(
                Notice(
                    NoticeKind.NEWS,
                    "exercises",
                    if (one != null) "New Artemis exercise" else "${open.size} new Artemis exercises",
                    if (one != null) {
                        listOfNotNull(one.title, courseNames[one.courseId] ?: one.courseName).joinToString(" · ")
                    } else {
                        Reminders.list(open.map { it.title })
                    },
                    one?.let { Links.task(it.id) } ?: Links.TASKS,
                ),
            )
        }
        val reauth =
            _connectors.value
                .filter { it.state == ConnectorState.NEEDS_REAUTH }
                .map { it.source.name }
                .toSet()
        val knownReauth = readSet(KNOWN_REAUTH).orEmpty()
        if (reauth != knownReauth) blobs.write(KNOWN_REAUTH, reauth.joinToString("\n"))
        if (!settings.connections) return
        (reauth - knownReauth).forEach { name ->
            val source = Source.entries.firstOrNull { it.name == name } ?: return@forEach
            n.show(
                Notice(
                    NoticeKind.ACCOUNT,
                    "reauth:$name",
                    "${source.label} needs a new login",
                    "Its session ended, so UniPlaner gets no updates from it. Tap to connect again.",
                    Links.connector(source),
                ),
            )
        }
    }

    /** Calls [onAdded] with the ids in [ids] not seen before under [key], then remembers [ids]. */
    private suspend fun newSince(
        key: String,
        ids: Set<String>,
        onAdded: (Set<String>) -> Unit,
    ) {
        val known = readSet(key)
        if (ids.isNotEmpty() && ids != known) blobs.write(key, ids.joinToString("\n"))
        Reminders.added(known, ids).takeIf { it.isNotEmpty() }?.let(onAdded)
    }

    private suspend fun readSet(key: String) =
        blobs
            .read(key)
            ?.lines()
            ?.filter { it.isNotBlank() }
            ?.toSet()

    /** A new account must not be compared with the last one's items. */
    private suspend fun forgetNotified() {
        listOf(KNOWN_LECTURES, KNOWN_EXERCISES, KNOWN_REAUTH).forEach { blobs.write(it, "") }
        scheduled = null
    }

    private suspend fun hiddenSeries(): Set<String> =
        store
            .records(Collections.PREF)
            .firstOrNull { it.id == Prefs.CALENDAR }
            ?.user
            ?.tags()
            .orEmpty()
            .filter { it.startsWith(Prefs.SERIES) }
            .map { it.removePrefix(Prefs.SERIES) }
            .toSet()

    /** Fills in the course by matching, unless the source already knows it or the user picked one. */
    private fun TaskView.matched(refs: List<CourseMatcher.Course>) =
        if (courseManual || courseId != null) this else copy(courseId = CourseMatcher.match(refs, null, courseName))

    private fun EventView.matched(refs: List<CourseMatcher.Course>) =
        if (courseManual || courseId != null) this else copy(courseId = CourseMatcher.match(refs, source.courseCode, source.courseName))

    private fun launchCatching(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (
                // Throwable: Ktor's JS/Wasm engine reports network failures as kotlin.Error, not Exception.
                @Suppress("TooGenericExceptionCaught") e: Throwable,
            ) {
                complain(errorText(e))
            }
        }
    }

    /** Runs [block]; on failure tells the user why in plain words and returns null. */
    private suspend fun <T> runReporting(block: suspend () -> T): T? =
        try {
            block()
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Throwable,
        ) {
            complain(errorText(e))
            null
        }

    /** What went wrong, for a person: the server's own explanation, else what the user can do about it. */
    private fun errorText(e: Throwable): String =
        when (e) {
            is SignedOut -> "You were signed out. Sign in again to continue."
            is ApiError ->
                when (e.status) {
                    HTTP_UNAUTHORIZED -> "You were signed out. Sign in again to continue."
                    in HTTP_SERVER_ERRORS -> "The server had a problem (${e.status}). Try again in a moment."
                    else -> e.problem?.detail ?: e.problem?.title ?: "The server refused that (${e.status})."
                }
            is SerializationException -> "The server sent an answer this app does not understand. Is it up to date?"
            // The model's own checks (require, check, error) word their messages for the user.
            is IllegalArgumentException, is IllegalStateException -> e.message ?: GENERIC_ERROR
            else ->
                if (isOnline() == false) {
                    "You're offline. Try again once you're connected."
                } else {
                    "Can't reach the server. Try again in a moment."
                }
        }

    /** Stable per install; the HLC node id. */
    private suspend fun deviceId(): String = blobs.read(DEVICE) ?: newId().take(DEVICE_ID_LEN).also { blobs.write(DEVICE, it) }

    private companion object {
        const val TIMEOUT_MS = 30_000L
        const val PERIOD_MS = 2 * 60_000L

        /** First retry after a failed sync; doubles up to [RETRY_STEPS] times, capped at [PERIOD_MS]. */
        const val RETRY_MS = 5_000L
        const val RETRY_STEPS = 4
        const val WAKE_AFTER_MS = 30_000L
        const val DEBOUNCE_MS = 800L
        const val DEVICE = "device.txt"
        const val OWNER = "owner.txt"
        const val SERVER = "server-url.txt"
        const val AUTH_URL = "auth-url.txt"
        const val RATE = "player-rate.txt"
        const val TIMER = "study-timer.txt"
        const val MIN_STUDY_MS = 60_000L
        const val FOCUS_STEP_MS = 30_000L
        const val OFFLINE_AUTO_REMOVE = "offline-auto-remove.txt"
        const val NOTIFY_DEADLINES = "notify-deadlines.txt"
        const val NOTIFY_NEWS = "notify-news.txt"
        const val NOTIFY_OFFSETS = "notify-offsets.txt"
        const val NOTIFY_RECORDINGS = "notify-recordings.txt"
        const val NOTIFY_EXERCISES = "notify-exercises.txt"
        const val NOTIFY_CONNECTIONS = "notify-connections.txt"
        const val NOTIFY_DIGEST = "notify-digest.txt"
        const val THEME = "theme.txt"
        const val DYNAMIC_COLOR = "dynamic-color.txt"
        const val KNOWN_LECTURES = "known-lectures.txt"
        const val KNOWN_EXERCISES = "known-exercises.txt"
        const val KNOWN_REAUTH = "known-reauth.txt"
        const val FRESH_MS = 3 * 24 * 3_600_000L
        const val GENERIC_ERROR = "Something went wrong"
        const val WATCH_MARGIN_MS = 10 * 60_000L
        const val HTTP_CONFLICT = 409
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_NOT_FOUND = 404
        val HTTP_SERVER_ERRORS = 500..599

        /** Playback past this share of the recording (up to the lecturer's cut) marks it watched; the closing minutes are often empty. */
        const val WATCHED_AT = 0.9
        const val DEVICE_ID_LEN = 12
        val CONNECTABLE = listOf(Source.TUMONLINE, Source.MOODLE, Source.ARTEMIS, Source.TUMLIVE)

        fun now(): Long = Clock.System.now().toEpochMilliseconds()

        @OptIn(ExperimentalUuidApi::class)
        fun newId(): String = Uuid.random().toHexString()
    }
}

val Source.label: String
    get() =
        when (this) {
            Source.TUMONLINE -> "TUMonline"
            Source.MOODLE -> "Moodle"
            Source.ARTEMIS -> "Artemis"
            Source.TUMLIVE -> "TUM Live"
            Source.OBSIDIAN -> "Obsidian"
            Source.GOODNOTES -> "GoodNotes"
            Source.USER -> "Own"
        }

/** Turns sign-in failures into text for the form. */
fun authMessage(e: Throwable): String =
    if (e is AuthError) e.message ?: "Sign-in failed" else "Can't reach Supabase. Check your connection."
