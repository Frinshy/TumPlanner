@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.lectures

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.shared.model.CourseView
import app.tumplanner.shared.model.LectureView
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.backlog
import app.tumplanner.ui.backlogByCourse
import app.tumplanner.ui.backlogText
import app.tumplanner.ui.components.AppList
import app.tumplanner.ui.components.AppPage
import app.tumplanner.ui.components.CardGrid
import app.tumplanner.ui.components.CourseMark
import app.tumplanner.ui.components.Empty
import app.tumplanner.ui.components.LocalWindowClass
import app.tumplanner.ui.components.PillField
import app.tumplanner.ui.components.Section
import app.tumplanner.ui.components.SegmentedToggle
import app.tumplanner.ui.components.ShapeIcon
import app.tumplanner.ui.components.Tip
import app.tumplanner.ui.components.group
import app.tumplanner.ui.components.groupColors
import app.tumplanner.ui.components.header
import app.tumplanner.ui.continueWatching
import app.tumplanner.ui.numbers
import app.tumplanner.ui.shell.CommonActions
import app.tumplanner.ui.shell.LocalNavigator
import app.tumplanner.ui.shell.Shortcuts
import app.tumplanner.ui.syncLine
import app.tumplanner.ui.theme.Dimens
import app.tumplanner.ui.today.CatchUpBreakdown
import kotlinx.datetime.LocalDate

/** Which recordings the Lectures tab lists. */
internal enum class LectureFilter(
    val label: String,
) {
    ALL("All"),
    TO_WATCH("To watch"),
    WATCHED("Watched"),
    DOWNLOADED("Saved"),
}

/**
 * Every TUM Live recording in one place. Search by title, course or date ("ds 18.11."), narrow to one course
 * (a course list beside the recordings on wide panes, chips on narrow ones) and to watched or not; started ones
 * wait under "Continue watching". Grouped by week, newest first, because "last Tuesday's lecture" is how people
 * look for one.
 */
@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
fun LecturesScreen(model: AppModel) {
    val lectures by model.lectures.collectAsState()
    val all by model.courses.collectAsState()
    val sync by model.sync.collectAsState()
    val rate by model.rate.collectAsState()
    val downloads by model.offline.downloads.collectAsState()
    // "Saved" only where recordings can be saved.
    val filters = LectureFilter.entries.filter { it != LectureFilter.DOWNLOADED || model.offline.supported }
    val nav = LocalNavigator.current
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(LectureFilter.ALL) }
    var oldestFirst by rememberSaveable { mutableStateOf(false) }
    val search = remember { FocusRequester() }
    Shortcuts.Register { e ->
        if (e.key != Key.F) return@Register false
        runCatching { search.requestFocus() }
        true
    }
    // Only courses with recordings; a filter to a course that lost them falls back to all.
    val courses = all.filter { c -> lectures.any { it.courseId == c.id } }
    val course = nav.lectureCourse?.takeIf { id -> courses.any { it.id == id } }
    val numbers = remember(lectures) { lectures.numbers() }
    val inCourse = lectures.filter { course == null || it.courseId == course }
    val tokens =
        query
            .trim()
            .lowercase()
            .split(' ')
            .filter { it.isNotEmpty() }
    val shown =
        inCourse
            .filter {
                when (filter) {
                    LectureFilter.ALL -> true
                    LectureFilter.TO_WATCH -> !it.watched
                    LectureFilter.WATCHED -> it.watched
                    LectureFilter.DOWNLOADED -> it.id in downloads
                }
            }.filter { l -> tokens.isEmpty() || searchText(l, all, numbers).let { t -> tokens.all { it in t } } }
    val resume = if (tokens.isEmpty() && filter != LectureFilter.WATCHED) inCourse.continueWatching() else emptyList()
    val backlog = inCourse.backlog()
    // Across courses only, and not while searching or looking at what is watched.
    val breakdown =
        if (course == null && tokens.isEmpty() && filter != LectureFilter.WATCHED) {
            lectures.backlogByCourse(all.associate { it.id to it.title }).takeIf { it.size > 1 }
        } else {
            null
        }
    val shorts = all.associate { it.id to it.short }
    val subtitle =
        syncLine(sync) ?: when {
            lectures.isEmpty() -> null
            backlog.isEmpty() -> "All ${inCourse.size} watched"
            else -> backlog.backlogText(rate)
        }

    AppPage(
        "Lectures",
        subtitle = subtitle,
        maxWidth = if (LocalWindowClass.current.twoPane) null else Dimens.readable,
        actions = {
            val sort = if (oldestFirst) "Oldest first" else "Newest first"
            Tip("$sort (click to switch)") {
                IconToggleButton(checked = oldestFirst, onCheckedChange = { oldestFirst = it }) {
                    Icon(Icons.AutoMirrored.Rounded.Sort, sort)
                }
            }
            CommonActions(model)
        },
        toolbar = { side ->
            Column(Modifier.fillMaxWidth().padding(side).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillField(
                    query,
                    { query = it },
                    "Search title, course or date (${Shortcuts.label("F")})",
                    Icons.Rounded.Search,
                    Modifier.focusRequester(search),
                    trailing = {
                        if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear search") }
                    },
                )
                SegmentedToggle(filters, filter, { it.label }, { filter = it }, Modifier.fillMaxWidth())
            }
        },
    ) { padding ->
        val empty: (@Composable () -> Unit)? =
            when {
                lectures.isEmpty() -> {
                    { Empty("Connect TUM Live in Settings to see your recordings here.", Icons.Rounded.VideoLibrary) }
                }
                shown.isEmpty() && tokens.isNotEmpty() -> {
                    { Empty("Nothing matches “${query.trim()}”.", Icons.Rounded.SearchOff) }
                }
                shown.isEmpty() && filter == LectureFilter.DOWNLOADED -> {
                    { Empty("Nothing saved yet. Download recordings from the player to watch them offline.", Icons.Rounded.OndemandVideo) }
                }
                shown.isEmpty() && filter == LectureFilter.TO_WATCH -> {
                    { Empty("All caught up.", Icons.Rounded.CheckCircle) }
                }
                shown.isEmpty() -> {
                    { Empty("No recordings here yet.", Icons.Rounded.OndemandVideo) }
                }
                else -> null
            }
        val weeks = byWeek(shown, oldestFirst)
        if (LocalWindowClass.current.twoPane) {
            // Wide: the courses as a list on the leading side, the recordings as a grid of cards filling the rest.
            val dir = LocalLayoutDirection.current
            val vertical = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())
            Row(
                Modifier.fillMaxSize().padding(start = padding.calculateStartPadding(dir), end = padding.calculateEndPadding(dir)),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                if (courses.size > 1) {
                    AppList(vertical, Modifier.width(COURSE_LIST).fillMaxHeight()) {
                        item(key = "coursesH") { Section("Courses") }
                        val entries = listOf<CourseView?>(null) + courses
                        group(entries, { it?.id ?: "all" }) { c, shapes ->
                            CourseListItem(
                                c,
                                if (c ==
                                    null
                                ) {
                                    lectures
                                } else {
                                    lectures.filter { it.courseId == c.id }
                                },
                                c?.id == course,
                                shapes,
                            ) {
                                nav.lectureCourse = c?.id
                            }
                        }
                    }
                }
                CardGrid(vertical, Modifier.weight(1f)) {
                    breakdown?.let { b ->
                        header("catchUp") {
                            Column {
                                Section("Behind by course")
                                CatchUpBreakdown(b, shorts, rate) { nav.lectureCourse = it }
                            }
                        }
                    }
                    if (resume.isNotEmpty()) {
                        header("resumeH") { Section("Continue watching", count = resume.size) }
                        items(resume, key = { "r" + it.id }) { l ->
                            LectureCard(model, l, all.firstOrNull { it.id == l.courseId }, numbers[l.id], Modifier.animateItem())
                        }
                    }
                    empty?.let { header("empty") { it() } }
                    weeks.forEach { (title, week) ->
                        header("w$title") { Section(title, count = week.size) }
                        items(week, key = { it.id }) { l ->
                            LectureCard(
                                model,
                                l,
                                all.firstOrNull { it.id == l.courseId },
                                numbers[l.id],
                                Modifier.animateItem(),
                                showCourse =
                                    course == null,
                            )
                        }
                    }
                }
            }
        } else {
            AppList(padding) {
                if (courses.size > 1) item(key = "courses") { CourseChips(courses, lectures, course) { nav.lectureCourse = it } }
                breakdown?.let { b ->
                    item(key = "catchUpH") { Section("Behind by course") }
                    item(key = "catchUp") { CatchUpBreakdown(b, shorts, rate) { nav.lectureCourse = it } }
                }
                if (resume.isNotEmpty()) {
                    item(key = "resumeH") { Section("Continue watching", count = resume.size) }
                    item(key = "resume") { LectureCarousel(model, resume, all, numbers) }
                }
                empty?.let { item(key = "empty") { it() } }
                weeks.forEach { (title, week) ->
                    item(key = "w$title") { Section(title, count = week.size) }
                    group(week, { it.id }) { l, shapes ->
                        LectureRow(model, l, all, shapes, number = numbers[l.id], showCourse = course == null)
                    }
                }
            }
        }
    }
}

/** Everything a search may hit: title, course name and short name, number, day and date. */
internal fun searchText(
    l: LectureView,
    courses: List<CourseView>,
    numbers: Map<String, Int>,
): String {
    val c = courses.firstOrNull { it.id == l.courseId }
    val day = l.source.start?.let { Fmt.local(it).date }
    return listOfNotNull(
        l.source.title,
        c?.title,
        c?.short,
        c?.code,
        l.source.courseName,
        numbers[l.id]?.let { "#$it" },
        day?.let { Fmt.day(it) },
        day?.let { Fmt.month(it) },
    ).joinToString(" ").lowercase()
}

/** Recordings by the week they were held in: "This week", "Last week", then "3.11. – 9.11.". */
private fun byWeek(
    list: List<LectureView>,
    oldestFirst: Boolean,
): List<Pair<String, List<LectureView>>> {
    val sorted = list.sortedBy { it.source.start ?: Long.MAX_VALUE }.let { if (oldestFirst) it else it.reversed() }
    val thisWeek = weekStart(Fmt.today())
    return sorted
        .groupBy { l -> l.source.start?.let { weekStart(Fmt.local(it).date) } }
        .map { (monday, items) ->
            val title =
                when {
                    monday == null -> "No date"
                    monday == thisWeek -> "This week"
                    monday.toEpochDays() == thisWeek.toEpochDays() - WEEK_DAYS -> "Last week"
                    else -> {
                        val sunday = LocalDate.fromEpochDays(monday.toEpochDays() + WEEK_DAYS - 1)
                        "${monday.day}.${monday.month.ordinal + 1}. – ${sunday.day}.${sunday.month.ordinal + 1}."
                    }
                }
            title to items
        }
}

private fun weekStart(d: LocalDate): LocalDate = LocalDate.fromEpochDays(d.toEpochDays() - d.dayOfWeek.ordinal)

/** Narrow panes: one chip per course, "All" first; scrolls sideways. */
@Composable
private fun CourseChips(
    courses: List<CourseView>,
    lectures: List<LectureView>,
    selected: String?,
    onSelect: (String?) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
        item(key = "all") { FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text("All") }) }
        items(courses, key = { it.id }) { c ->
            val open = lectures.count { it.courseId == c.id && !it.watched }
            FilterChip(
                selected = selected == c.id,
                onClick = { onSelect(if (selected == c.id) null else c.id) },
                label = { Text(if (open > 0) "${c.short} · $open" else c.short, maxLines = 1) },
            )
        }
    }
}

/** Wide panes: one course in the list beside the recordings, with how much is left. [c] null is "All courses". */
@Composable
private fun CourseListItem(
    c: CourseView?,
    lectures: List<LectureView>,
    selected: Boolean,
    shapes: ListItemShapes,
    onClick: () -> Unit,
) {
    val open = lectures.count { !it.watched }
    SegmentedListItem(
        selected = selected,
        onClick = onClick,
        shapes = shapes,
        colors = groupColors(),
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = {
            if (c == null) {
                ShapeIcon(
                    Icons.Rounded.VideoLibrary,
                    MaterialShapes.Cookie9Sided,
                    MaterialTheme.colorScheme.primaryContainer,
                    MaterialTheme.colorScheme.onPrimaryContainer,
                )
            } else {
                CourseMark(c.id, c.short, size = 40.dp)
            }
        },
        supportingContent = { Text(if (open > 0) "$open to watch · ${lectures.size}" else "${lectures.size}, all watched") },
    ) { Text(c?.title ?: "All courses", maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

private const val WEEK_DAYS = 7
private val COURSE_LIST = 300.dp
