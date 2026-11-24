package app.uniplaner.data

import app.uniplaner.shared.api.Paths
import app.uniplaner.shared.api.Watch
import app.uniplaner.shared.client.ApiError
import app.uniplaner.shared.client.AuthClient
import app.uniplaner.shared.client.AuthError
import app.uniplaner.shared.client.BlobStore
import app.uniplaner.shared.client.PersistentSyncStore
import app.uniplaner.shared.client.ServerApi
import app.uniplaner.shared.client.Session
import app.uniplaner.shared.client.SignedOut
import app.uniplaner.shared.model.BookmarkView
import app.uniplaner.shared.model.Collections
import app.uniplaner.shared.model.ConnectorSource
import app.uniplaner.shared.model.ConnectorState
import app.uniplaner.shared.model.CourseMatcher
import app.uniplaner.shared.model.CourseView
import app.uniplaner.shared.model.EventView
import app.uniplaner.shared.model.GradeView
import app.uniplaner.shared.model.LectureView
import app.uniplaner.shared.model.Prefs
import app.uniplaner.shared.model.Reminder
import app.uniplaner.shared.model.Reminders
import app.uniplaner.shared.model.Source
import app.uniplaner.shared.model.TaskView
import app.uniplaner.shared.model.UnitView
import app.uniplaner.shared.model.UserFields
import app.uniplaner.shared.model.sourceAs
import app.uniplaner.shared.model.toBookmarkView
import app.uniplaner.shared.model.toCourseView
import app.uniplaner.shared.model.toEventView
import app.uniplaner.shared.model.toGradeView
import app.uniplaner.shared.model.toLectureView
import app.uniplaner.shared.model.toTaskView
import app.uniplaner.shared.model.toUnitView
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

data class SyncStatus(
    val running: Boolean = false,
    val pending: Int = 0,
    val lastSuccess: Long? = null,
    val error: String? = null,
)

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
)

/** Which notifications this device shows. Kept per device, not synced. */
data class NotifySettings(
    val deadlines: Boolean = true,
    val news: Boolean = true,
)

/** UI-facing state and actions. One instance per app process; screens only read its flows and call its methods. */
class AppModel(
    private val blobs: BlobStore,
    supabaseUrl: String,
    publishableKey: String,
    /** Build-time server ([AppConfig.API_URL]); used until the user picks another one on the sign-in screen. */
    val defaultServer: String,
    val notifier: Notifier = NoNotifier,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val http = HttpClient { install(HttpTimeout) { requestTimeoutMillis = TIMEOUT_MS } }
    private val auth = AuthClient(http, supabaseUrl, publishableKey, blobs, ::now)
    private val _server = MutableStateFlow(defaultServer)

    /** Server this device talks to. Only changes while signed out ([setServer]). */
    val server: StateFlow<String> = _server.asStateFlow()
    val api = ServerApi(http, { _server.value }, auth::accessToken)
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
    private val _notify = MutableStateFlow(NotifySettings())
    val notify: StateFlow<NotifySettings> = _notify.asStateFlow()
    private var scheduled: List<Reminder>? = null
    private val notifyLock = Mutex()
    private val _bookmarks = MutableStateFlow(emptyList<BookmarkView>())

    /** Bookmarks in recordings, by time. */
    val bookmarks: StateFlow<List<BookmarkView>> = _bookmarks.asStateFlow()
    private val _grades = MutableStateFlow(emptyList<GradeView>())

    /** Modules the user entered for the ECTS tracker. */
    val grades: StateFlow<List<GradeView>> = _grades.asStateFlow()
    private val _units = MutableStateFlow(emptyList<UnitView>())

    /** Artemis lecture units (slides, texts, links), by lecture date. */
    val units: StateFlow<List<UnitView>> = _units.asStateFlow()
    private val _playing = MutableStateFlow<String?>(null)

    /** Id of the recording open in the player, if any. */
    val playing: StateFlow<String?> = _playing.asStateFlow()
    private val watchCache = mutableMapOf<String, Watch>()
    private val _connectors = MutableStateFlow(emptyList<ConnectorStatus>())
    val connectors: StateFlow<List<ConnectorStatus>> = _connectors.asStateFlow()
    private val _sync = MutableStateFlow(SyncStatus())
    val sync: StateFlow<SyncStatus> = _sync.asStateFlow()
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** One-off messages for a snackbar. */
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        scope.launch {
            blobs.read(SERVER)?.let { _server.value = it }
            _notify.value = NotifySettings(blobs.read(NOTIFY_DEADLINES) != "false", blobs.read(NOTIFY_NEWS) != "false")
            store = PersistentSyncStore.open(blobs)
            engine = SyncEngine(store, api, deviceId(), ::now, ::newId)
            // Never show one account's data to another, even if a past switch did not finish.
            auth.load()?.let { if (blobs.read(OWNER) != it.userId) claim(it) }
            refresh()
            _ready.value = true
            syncLoop()
        }
    }

    suspend fun signIn(
        email: String,
        password: String,
    ) {
        claim(auth.signIn(email, password))
    }

    /** Returns false when Supabase wants the email confirmed first. */
    suspend fun signUp(
        email: String,
        password: String,
    ): Boolean = auth.signUp(email, password)?.also { claim(it) } != null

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
    }

    /** Local data belongs to one account. Signing in as someone else starts from an empty store. */
    private suspend fun claim(s: Session) {
        if (blobs.read(OWNER) != s.userId) {
            forgetNotified()
            watchCache.clear()
            store.clear()
            blobs.write(OWNER, s.userId)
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
            refresh()
        }

    fun requestSync() {
        kick.trySend(Unit)
    }

    fun setDone(
        task: TaskView,
        done: Boolean,
    ) = edit(task.id, Edit(set = mapOf(UserFields.DONE to JsonPrimitive(done))))

    fun setPriority(
        task: TaskView,
        priority: Int,
    ) = edit(task.id, Edit(set = mapOf(UserFields.PRIORITY to JsonPrimitive(priority))))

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

    fun addTask(
        title: String,
        due: Long?,
    ) {
        val set =
            buildMap {
                put(UserFields.TITLE, JsonPrimitive(title.trim()))
                due?.let { put(UserFields.DUE, JsonPrimitive(it)) }
            }
        edit("user:${newId()}", Edit(set = set))
    }

    /** Shows right away; the server passes it on to TUM Live on its next run. */
    fun setWatched(
        lecture: LectureView,
        watched: Boolean,
    ) = edit(lecture.id, Edit(set = mapOf(UserFields.WATCHED to JsonPrimitive(watched))), Collections.LECTURE)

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

    fun deleteBookmark(id: String) =
        launchCatching {
            engine.delete(Collections.BOOKMARK, id)
            afterEdit()
        }

    /** Creates a module entry when [id] is null, else updates it. [grade] null: not graded yet. */
    fun saveGrade(
        id: String?,
        title: String,
        ects: Double,
        grade: Double?,
        semester: String,
        courseId: String?,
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
                ),
        ),
        Collections.GRADE,
    )

    fun deleteGrade(id: String) =
        launchCatching {
            engine.delete(Collections.GRADE, id)
            afterEdit()
        }

    /** Shows right away; the server passes it on to Artemis on its next run. */
    fun setCompleted(
        unit: UnitView,
        completed: Boolean,
    ) = edit(unit.id, Edit(set = mapOf(UserFields.COMPLETED to JsonPrimitive(completed))), Collections.UNIT)

    /**
     * Where to open [unit]: a short-lived server link to the slides PDF (it needs the Artemis session), the unit's
     * outside link, or else its Artemis page.
     */
    suspend fun unitUrl(unit: UnitView): String? =
        when {
            unit.source.file -> api.artemisUnitLink(unit.source.unitId).url
            unit.source.link != null -> unit.source.link
            else -> unit.source.url
        }

    /** Opens [unit] through [open] (the UI's URI handler); failures go to the snackbar. */
    fun openUnit(
        unit: UnitView,
        open: (String) -> Unit,
    ) = launchCatching { unitUrl(unit)?.let { url -> withContext(Dispatchers.Main) { open(url) } } }

    fun openPlayer(lecture: LectureView) {
        _playing.value = lecture.id
    }

    fun closePlayer() {
        _playing.value = null
    }

    /**
     * Signed stream URLs, fetched through the server (it holds the TUM Live session). Reused until shortly
     * before the signature runs out. A 409 means the session ended; the next sync shows that on Connections.
     */
    suspend fun watch(lecture: LectureView): Watch {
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
     * TUM Live on its next run. Near the end the recording also counts as watched.
     */
    fun savePosition(
        lecture: LectureView,
        fraction: Double,
    ) {
        val f = fraction.coerceIn(0.0, 1.0)
        val set =
            buildMap {
                put(UserFields.POSITION, JsonPrimitive(f))
                if (f >= WATCHED_AT && !lecture.watched) put(UserFields.WATCHED, JsonPrimitive(true))
            }
        edit(lecture.id, Edit(set = set), Collections.LECTURE)
    }

    suspend fun playerRate(): Float = blobs.read(RATE)?.toFloatOrNull() ?: 1f

    fun setPlayerRate(rate: Float) {
        scope.launch { blobs.write(RATE, rate.toString()) }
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
    ) {
        val set =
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
        edit(id ?: "user:${newId()}", Edit(set = set), Collections.EVENT)
    }

    fun deleteEvent(event: EventView) =
        launchCatching {
            check(event.own) { "Only own events can be deleted" }
            engine.delete(Collections.EVENT, event.id)
            afterEdit()
        }

    /** Own tasks only; connector tasks come back on the next sync anyway, so they get marked done instead. */
    fun deleteTask(task: TaskView) =
        launchCatching {
            engine.delete(Collections.TASK, task.id)
            afterEdit()
        }

    fun connect(
        source: Source,
        secret: String,
    ) = launchCatching {
        val info = api.connect(source, secret)
        _messages.emit(if (info.state == ConnectorState.OK) "${source.label} connected" else "${source.label}: ${info.lastError}")
        requestSync()
    }

    /** The server asks TUMonline for a token; the user confirms it there, and the connector turns OK on its own. */
    fun requestTumOnlineToken(tumId: String) =
        launchCatching {
            api.requestTumOnlineToken(tumId)
            _messages.emit("Token requested. Confirm \"UniPlaner\" in TUMonline (Token-Verwaltung).")
            requestSync()
        }

    fun disconnect(source: Source) =
        launchCatching {
            api.disconnect(source)
            requestSync()
        }

    fun syncConnector(source: Source) =
        launchCatching {
            api.syncNow(source)
            requestSync()
        }

    private fun edit(
        id: String,
        edit: Edit,
        collection: String = Collections.TASK,
    ) = launchCatching {
        engine.edit(collection, id, edit)
        afterEdit()
    }

    private suspend fun afterEdit() {
        refresh()
        requestSync()
    }

    private suspend fun syncLoop() {
        while (true) {
            // Wake on demand, else every few minutes. A small delay batches quick successive edits.
            withTimeoutOrNull(PERIOD_MS) { kick.receive() }
            delay(DEBOUNCE_MS)
            if (auth.session.value != null) syncOnce()
        }
    }

    private suspend fun syncOnce() {
        _sync.value = _sync.value.copy(running = true)
        val res = engine.sync()
        val error =
            when (res) {
                is SyncResult.Ok -> null
                is SyncResult.Failed -> if (res.error is SignedOut) "Signed out, please sign in again" else "Offline or server unreachable"
            }
        _sync.value =
            SyncStatus(
                running = false,
                pending = store.pendingCount(),
                lastSuccess = if (error == null) now() else _sync.value.lastSuccess,
                error = error,
            )
        refresh()
    }

    private suspend fun refresh() {
        val courses = store.records(Collections.COURSE).mapNotNull { it.toCourseView() }.sortedBy { it.title }
        val refs = courses.map { it.ref }
        _courses.value = courses
        _tasks.value = store.records(Collections.TASK).mapNotNull { it.toTaskView()?.matched(refs) }
        val hiddenCourses = courses.filter { it.hidden }.map { it.id }.toSet()
        val hiddenSeries = hiddenSeries()
        _events.value =
            store.records(Collections.EVENT).mapNotNull { r ->
                r.toEventView()?.matched(refs)?.let { e ->
                    e.copy(seriesHidden = e.series in hiddenSeries, courseHidden = e.courseId in hiddenCourses)
                }
            }
        _lectures.value =
            store
                .records(Collections.LECTURE)
                .mapNotNull { r ->
                    r.toLectureView()?.let { l ->
                        if (l.courseId != null) l else l.copy(courseId = CourseMatcher.match(refs, null, l.source.courseName))
                    }
                }.sortedBy { it.source.start ?: Long.MAX_VALUE }
        _bookmarks.value = store.records(Collections.BOOKMARK).mapNotNull { it.toBookmarkView() }.sortedBy { it.atSec }
        _grades.value = store.records(Collections.GRADE).mapNotNull { it.toGradeView() }.sortedBy { it.title.lowercase() }
        _units.value =
            store
                .records(Collections.UNIT)
                .mapNotNull { r -> r.toUnitView()?.let { u -> u.copy(courseId = CourseMatcher.match(refs, null, u.source.courseName)) } }
                .sortedWith(compareBy({ it.source.lectureStart ?: Long.MAX_VALUE }, { it.source.unitId }))
        val known = store.records(Collections.CONNECTOR).mapNotNull { it.sourceAs(ConnectorSource.serializer()) }.associateBy { it.source }
        _connectors.value =
            CONNECTABLE.map { s ->
                known[s]?.let { ConnectorStatus(s, it.state, it.lastSuccess, it.lastError) }
                    ?: ConnectorStatus(s, ConnectorState.NOT_CONNECTED, null, null)
            }
        _sync.value = _sync.value.copy(pending = store.pendingCount())
        notifyChanges()
    }

    fun setNotify(settings: NotifySettings) {
        _notify.value = settings
        scope.launch {
            blobs.write(NOTIFY_DEADLINES, settings.deadlines.toString())
            blobs.write(NOTIFY_NEWS, settings.news.toString())
            notifyChanges()
        }
    }

    /**
     * Reschedules deadline reminders and announces what is new since the last look: recordings, Artemis exercises,
     * connectors that need a new login. The first look only records a baseline, so a fresh install stays quiet.
     */
    private suspend fun notifyChanges() = notifyLock.withLock { notifyChangesLocked() }

    private suspend fun notifyChangesLocked() {
        val n = notifier
        val settings = _notify.value
        val courseNames = _courses.value.associate { it.id to it.title }
        val reminders = if (settings.deadlines) Reminders.deadlines(_tasks.value, { courseNames[it] }, now()) else emptyList()
        if (reminders != scheduled) {
            scheduled = reminders
            n.schedule(reminders)
        }
        val news =
            listOf(
                Triple(KNOWN_LECTURES, _lectures.value.map { it.id }.toSet(), "recording"),
                Triple(
                    KNOWN_EXERCISES,
                    _tasks.value
                        .filter { it.origin == Source.ARTEMIS }
                        .map { it.id }
                        .toSet(),
                    "Artemis exercise",
                ),
            )
        for ((key, ids, what) in news) {
            val known =
                blobs
                    .read(key)
                    ?.lines()
                    ?.filter { it.isNotBlank() }
                    ?.toSet()
            val added = Reminders.added(known, ids)
            if (ids.isNotEmpty() && ids != known) blobs.write(key, ids.joinToString("\n"))
            if (!settings.news || added.isEmpty()) continue
            val titles =
                _lectures.value.filter { it.id in added }.map { it.source.title } +
                    _tasks.value.filter { it.id in added }.map { it.title }
            n.show(if (added.size == 1) "New $what" else "${added.size} new ${what}s", titles.take(NEWS_TITLES).joinToString(", "))
        }
        val reauth =
            _connectors.value
                .filter { it.state == ConnectorState.NEEDS_REAUTH }
                .map { it.source.name }
                .toSet()
        val knownReauth =
            blobs
                .read(KNOWN_REAUTH)
                ?.lines()
                ?.filter { it.isNotBlank() }
                ?.toSet()
                .orEmpty()
        if (reauth != knownReauth) blobs.write(KNOWN_REAUTH, reauth.joinToString("\n"))
        (reauth - knownReauth).forEach { name ->
            val label = runCatching { Source.valueOf(name).label }.getOrDefault(name)
            n.show("Log in to $label again", "Its session ended. Open Connections in UniPlaner to reconnect.")
        }
    }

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
                _messages.emit(e.message ?: "Something went wrong")
            }
        }
    }

    /** Stable per install; the HLC node id. */
    private suspend fun deviceId(): String = blobs.read(DEVICE) ?: newId().take(DEVICE_ID_LEN).also { blobs.write(DEVICE, it) }

    private companion object {
        const val TIMEOUT_MS = 30_000L
        const val PERIOD_MS = 5 * 60_000L
        const val DEBOUNCE_MS = 800L
        const val DEVICE = "device.txt"
        const val OWNER = "owner.txt"
        const val SERVER = "server-url.txt"
        const val RATE = "player-rate.txt"
        const val NOTIFY_DEADLINES = "notify-deadlines.txt"
        const val NOTIFY_NEWS = "notify-news.txt"
        const val KNOWN_LECTURES = "known-lectures.txt"
        const val KNOWN_EXERCISES = "known-exercises.txt"
        const val KNOWN_REAUTH = "known-reauth.txt"
        const val NEWS_TITLES = 3
        const val WATCH_MARGIN_MS = 10 * 60_000L
        const val HTTP_CONFLICT = 409

        /** Playback past this fraction marks the recording watched (the closing minutes are often empty). */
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
