package app.tumplanner.ui.shell

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import app.tumplanner.shared.model.Source
import app.tumplanner.ui.settings.LoginSite

/**
 * The five places of the app. Settings and account sit behind the avatar on every tab; progress and course pages
 * open from Courses.
 */
internal enum class Dest(
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
    /** Shortcut digit with Ctrl or Cmd. */
    val key: Key,
    /** What the create button makes on this tab; null for none. */
    val create: String? = null,
) {
    TODAY("Today", Icons.Outlined.Today, Icons.Filled.Today, Key.One),
    CALENDAR("Calendar", Icons.Outlined.CalendarMonth, Icons.Filled.CalendarMonth, Key.Two, "New event"),
    TASKS("Tasks", Icons.Outlined.TaskAlt, Icons.Filled.TaskAlt, Key.Three, "New task"),
    LECTURES("Lectures", Icons.Outlined.VideoLibrary, Icons.Filled.VideoLibrary, Key.Four),
    COURSES("Courses", Icons.Outlined.School, Icons.Filled.School, Key.Five),
}

/** The views of the Tasks tab. Kept by the [Navigator], so other screens can open one directly. */
internal enum class TaskTab(
    val label: String,
) {
    TODO("To do"),
    DONE("Done"),
}

/** Switches tabs and opens and closes the pages above them. */
internal val LocalNavigator = compositionLocalOf<Navigator> { error("No navigator") }

/**
 * All of the app's navigation in one place: the selected tab, and a stack of pages on top of it.
 * Selecting a tab, the current one included, closes every page, so a tab always lands on its own start.
 */
@Stable
internal class Navigator(
    private val stack: MutableList<String>,
    private val tabState: MutableState<Dest>,
    private val taskTabState: MutableState<TaskTab>,
    private val lectureCourseState: MutableState<String?>,
) {
    val tab: Dest get() = tabState.value

    /** The view the Tasks tab shows: to do or done. */
    var taskTab: TaskTab
        get() = taskTabState.value
        set(value) {
            taskTabState.value = value
        }

    /** The course the Lectures tab is filtered to; null for all. */
    var lectureCourse: String?
        get() = lectureCourseState.value
        set(value) {
            lectureCourseState.value = value
        }

    /** Whether the search palette is open. */
    var searching by mutableStateOf(false)

    /** The study timer sheet is open. */
    var timing by mutableStateOf(false)

    /**
     * Details to open once the tab just selected shows (the search palette picks a task in Tasks, say). The tab's
     * details host takes it and clears it.
     */
    var pendingDetail by mutableStateOf<Detail?>(null)

    /** Goes to [dest] and opens [detail] there. */
    fun show(
        dest: Dest,
        detail: Detail,
    ) {
        select(dest)
        pendingDetail = detail
    }

    /** The page on top, null on a tab's start. */
    val page: String? get() = stack.lastOrNull()

    /** How many pages are stacked on the tab. */
    val depth: Int get() = stack.size

    /** Whether [route] is somewhere in the stack; tells a push from a pop. */
    operator fun contains(route: String?) = route in stack

    fun select(
        dest: Dest,
        taskTab: TaskTab? = null,
    ) {
        stack.clear()
        tabState.value = dest
        taskTab?.let { taskTabState.value = it }
    }

    /** The Lectures tab with the recordings of [courseId] (null: all courses). */
    fun lectures(courseId: String?) {
        lectureCourseState.value = courseId
        select(Dest.LECTURES)
    }

    fun open(route: String) {
        if (stack.lastOrNull() != route) stack.add(route)
    }

    fun back() {
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
    }

    companion object {
        const val SETTINGS = "settings"
        const val CUSTOMIZE = "customize"
        const val NOTIFICATIONS = "notifications"
        const val PROGRESS = "progress"
        const val COURSE = "course/"
        const val LOGIN = "login/"

        fun course(id: String) = COURSE + id

        /** The embedded TUM login for [sites], one after the other. */
        fun login(sites: List<LoginSite>) = LOGIN + sites.joinToString(",") { it.name }

        fun loginSites(route: String) =
            route.removePrefix(LOGIN).split(',').mapNotNull { n -> LoginSite.entries.firstOrNull { it.name == n } }
    }
}

/** What the details pane (or sheet) shows. */
sealed interface Detail {
    data class Task(
        val id: String,
    ) : Detail

    data class Event(
        val id: String,
    ) : Detail

    data class Connector(
        val source: Source,
    ) : Detail
}

/**
 * The open details of one tab or page. Rows call [open]; the frame shows the details beside the list on wide
 * windows and as a sheet on narrow ones. One per tab and per page, so each keeps its own selection.
 */
@Stable
class Details internal constructor(
    initial: Detail?,
) {
    var current by mutableStateOf(initial)
        private set

    fun open(d: Detail) {
        current = d
    }

    /** Opens [d], or closes it when it is open already (a second click on the selected row). */
    fun toggle(d: Detail) {
        current = if (current == d) null else d
    }

    fun close() {
        current = null
    }

    fun isOpen(d: Detail) = current == d

    internal companion object {
        val saver: Saver<Details, String> =
            Saver(
                save = { d ->
                    when (val c = d.current) {
                        is Detail.Task -> "t:" + c.id
                        is Detail.Event -> "e:" + c.id
                        is Detail.Connector -> "c:" + c.source.name
                        null -> ""
                    }
                },
                restore = { s ->
                    val v = s.drop(2)
                    Details(
                        when (s.take(2)) {
                            "t:" -> Detail.Task(v)
                            "e:" -> Detail.Event(v)
                            "c:" -> Source.entries.firstOrNull { it.name == v }?.let { Detail.Connector(it) }
                            else -> null
                        },
                    )
                },
            )
    }
}

@Composable
internal fun rememberDetails(): Details = rememberSaveable(saver = Details.saver) { Details(null) }

/** The details of the tab or page around the caller. */
val LocalDetails = compositionLocalOf<Details> { error("No details host") }
