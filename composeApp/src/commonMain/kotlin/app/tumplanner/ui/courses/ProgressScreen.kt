@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.courses

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.tumplanner.data.AppModel
import app.tumplanner.shared.model.CourseView
import app.tumplanner.shared.model.DegreeProgress
import app.tumplanner.shared.model.GradeView
import app.tumplanner.shared.model.Grades
import app.tumplanner.shared.model.StudyView
import app.tumplanner.shared.model.StudyWeek
import app.tumplanner.shared.model.TargetPrefs
import app.tumplanner.ui.Fmt
import app.tumplanner.ui.components.AppPage
import app.tumplanner.ui.components.CourseMark
import app.tumplanner.ui.components.Empty
import app.tumplanner.ui.components.FormActions
import app.tumplanner.ui.components.FormSheet
import app.tumplanner.ui.components.Group
import app.tumplanner.ui.components.HeroCard
import app.tumplanner.ui.components.ListColumns
import app.tumplanner.ui.components.LocalWindowClass
import app.tumplanner.ui.components.PageAction
import app.tumplanner.ui.components.Section
import app.tumplanner.ui.components.group
import app.tumplanner.ui.components.groupColors
import app.tumplanner.ui.fmt
import app.tumplanner.ui.shell.LocalNavigator
import app.tumplanner.ui.theme.Dimens

/** ECTS towards the degree and the modules the user entered. */
@Composable
fun ProgressScreen(
    model: AppModel,
    onBack: () -> Unit,
) {
    val grades by model.grades.collectAsState()
    val courses by model.courses.collectAsState()
    val studies by model.studies.collectAsState()
    val tasks by model.tasks.collectAsState()
    val watchedDays by model.watchedDays.collectAsState()
    val prefs by model.prefs.collectAsState()
    var editing by remember { mutableStateOf<GradeView?>(null) }
    var adding by remember { mutableStateOf(false) }
    val degree = DegreeProgress.of(grades)
    AppPage(
        "Progress",
        subtitle = "B.Sc. Informatik",
        onBack = onBack,
        action = PageAction("Add module", Icons.Rounded.Add) { adding = true },
        maxWidth = if (LocalWindowClass.current.twoPane) null else Dimens.readable,
    ) { padding ->
        val overview: LazyListScope.() -> Unit = {
            item(key = "degree") { DegreeCard(degree) }
            item(key = "activityH") { Section("Activity") }
            item(key = "activity") { ActivityCard(remember(tasks, watchedDays, studies) { activityByDay(tasks, watchedDays, studies) }) }
            item(key = "studyH") { Section("Study time this week") }
            item(key = "study") { StudyCard(studies, grades, courses, prefs.targets) }
            if (degree.remainingEcts > 0 && degree.average != null) {
                item(key = "needH") { Section("What do I need?") }
                item(key = "need") { NeededCard(degree, prefs.targets.gradeGoal) }
            }
        }
        val modules: LazyListScope.() -> Unit = {
            item(key = "modulesH") { Section("Modules", count = grades.size.takeIf { it > 0 }) }
            item(key = "modulesHint") {
                Text(
                    "TUMonline sends no grades yet, so enter modules here: done with a grade, or running without one.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
                )
            }
            if (grades.isEmpty()) item(key = "modulesE") { Empty("No modules yet.", Icons.Rounded.School) }
            group(grades, { it.id }) { g, shapes ->
                SegmentedListItem(
                    onClick = { editing = g },
                    shapes = shapes,
                    colors = groupColors(),
                    verticalAlignment = Alignment.CenterVertically,
                    supportingContent = {
                        Text(
                            listOfNotNull(
                                g.semester,
                                "${g.ects.fmt()} ECTS",
                                g.grade?.takeIf { g.bonus && g.counted != it }?.let { "exam ${it.fmt(1)}, with bonus" },
                                "bonus".takeIf { g.bonus && g.grade == null },
                            ).joinToString(" · "),
                        )
                    },
                    trailingContent = {
                        Text(
                            g.counted?.fmt(1) ?: "running",
                            style =
                                if (g.grade !=
                                    null
                                ) {
                                    MaterialTheme.typography.headlineSmallEmphasized
                                } else {
                                    MaterialTheme.typography.labelLarge
                                },
                            color =
                                when {
                                    g.grade == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                    !g.passed -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.primary
                                },
                        )
                    },
                ) { Text(g.title) }
            }
        }
        // Wide: the progress beside the list of modules.
        ListColumns(
            padding,
            if (LocalWindowClass.current.twoPane) {
                listOf(overview, modules)
            } else {
                listOf({
                    overview()
                    modules()
                })
            },
        )
    }
    if (adding || editing != null) {
        GradeForm(model, editing, courses) {
            adding = false
            editing = null
        }
    }
}

@Composable
private fun DegreeCard(d: DegreeProgress) {
    val c = MaterialTheme.colorScheme
    HeroCard(
        c.tertiaryContainer,
        c.onTertiaryContainer,
        Modifier.padding(top = 8.dp),
        decoration = Icons.Rounded.EmojiEvents,
        shape = MaterialShapes.Sunny,
    ) {
        Text("Degree progress", style = MaterialTheme.typography.labelLargeEmphasized)
        Text("${d.passedEcts.fmt()} of ${d.target.fmt()} ECTS", style = MaterialTheme.typography.displaySmallEmphasized)
        LinearWavyProgressIndicator(
            progress = { (d.passedEcts / d.target).toFloat().coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            color = c.tertiary,
            trackColor = c.onTertiaryContainer.copy(alpha = TRACK_ALPHA),
        )
        val parts =
            listOfNotNull(
                d.average?.let { avg ->
                    "average ${d.officialAverage?.fmt(1)}" +
                        (if (avg.fmt(2) != d.officialAverage?.fmt(1)) " (${avg.fmt(2)} exactly)" else "")
                },
                d.plannedEcts.takeIf { it > 0 }?.let { "${it.fmt()} ECTS running" },
            )
        if (parts.isNotEmpty()) Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun GradeForm(
    model: AppModel,
    g: GradeView?,
    courses: List<CourseView>,
    onClose: () -> Unit,
) {
    var title by remember { mutableStateOf(g?.title.orEmpty()) }
    var ects by remember { mutableStateOf(g?.ects?.fmt().orEmpty()) }
    var grade by remember { mutableStateOf(g?.grade?.fmt(1).orEmpty()) }
    var semester by remember { mutableStateOf(g?.semester.orEmpty()) }
    var courseId by remember { mutableStateOf(g?.courseId) }
    var bonus by remember { mutableStateOf(g?.bonus == true) }
    val ectsValue = ects.replace(',', '.').toDoubleOrNull()
    val gradeValue = grade.replace(',', '.').toDoubleOrNull()
    val gradeOk = grade.isBlank() || (gradeValue != null && gradeValue in BEST..WORST)
    val ok = title.isNotBlank() && ectsValue != null && ectsValue >= 0 && gradeOk
    FormSheet(
        title = if (g == null) "Add module" else "Edit module",
        onDismiss = onClose,
        actions = {
            if (g != null) {
                TextButton(onClick = {
                    model.deleteGrade(g.id)
                    onClose()
                }) {
                    Icon(Icons.Rounded.Delete, null, Modifier.padding(end = 8.dp))
                    Text("Delete")
                }
                Spacer(Modifier.weight(1f))
            }
            FormActions(if (g == null) "Add module" else "Save", ok, onClose) {
                model.saveGrade(g?.id, title, ectsValue ?: 0.0, gradeValue.takeIf { grade.isNotBlank() }, semester, courseId, bonus)
                onClose()
            }
        },
    ) {
        if (courses.isNotEmpty()) {
            Text("Course", style = MaterialTheme.typography.titleSmallEmphasized)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                courses.forEach { c ->
                    FilterChip(
                        selected = courseId == c.id,
                        onClick = {
                            courseId = if (courseId == c.id) null else c.id
                            if (courseId != null && title.isBlank()) title = c.title
                        },
                        label = { Text(c.short) },
                    )
                }
            }
        }
        OutlinedTextField(title, { title = it }, label = { Text("Module") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            ects,
            { ects = it },
            label = { Text("ECTS") },
            singleLine = true,
            isError = ects.isNotBlank() && ectsValue == null,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            grade,
            { grade = it },
            label = { Text("Grade") },
            singleLine = true,
            isError = !gradeOk,
            supportingText = { Text("1.0 to 5.0; empty while it is still running") },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier.fillMaxWidth().toggleable(bonus, role = Role.Checkbox) { bonus = it },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = bonus, onCheckedChange = null)
            Column(Modifier.padding(start = 12.dp)) {
                Text("Grade bonus")
                val shown = gradeValue?.takeIf { bonus && it <= Grades.PASS_LIMIT }?.let { Grades.withBonus(it) }
                Text(
                    shown?.let { "Counts as ${it.fmt(1)}: one step better than the exam" }
                        ?: "Enter the exam's grade; a passed exam counts one step better",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        OutlinedTextField(
            semester,
            { semester = it },
            label = { Text("Semester, e.g. WiSe 26/27") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Time from the study timer this week per course, each against the weekly workload of its ECTS (from the running
 * module entered for it).
 */
@Composable
private fun StudyCard(
    studies: List<StudyView>,
    grades: List<GradeView>,
    courses: List<CourseView>,
    targets: TargetPrefs,
) {
    val nav = LocalNavigator.current
    val from = Fmt.startOf(Fmt.weekStartOf(Fmt.today()))
    val ects = grades.filter { it.grade == null && it.courseId != null }.associate { it.courseId!! to it.ects }
    val week = StudyWeek.of(studies, from, Long.MAX_VALUE, ects, targets.hoursPerEcts, targets.semesterWeeks, targets.perCourseMin)
    val byId = courses.associateBy { it.id }
    val rows = (week.minutes.keys + week.targets.keys).distinct().sortedByDescending { week.minutes[it] ?: 0 }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            if (studies.isEmpty()) {
                "Start the study timer from the header to track time per course."
            } else {
                "${Fmt.duration(week.total)} so far. 1 ECTS is about ${targets.hoursPerEcts} h of work, spread over " +
                    "${targets.semesterWeeks} weeks. Change this in Settings, Customize."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp),
        )
        if (studies.isEmpty()) {
            TextButton(onClick = { nav.timing = true }) { Text("Open the study timer") }
        }
        Group(rows) { id, shapes ->
            val min = week.minutes[id] ?: 0
            val target = id?.let(week.targets::get)
            val c = id?.let(byId::get)
            SegmentedListItem(
                shapes = shapes,
                colors = groupColors(),
                verticalAlignment = Alignment.CenterVertically,
                leadingContent = { c?.let { CourseMark(it.id, it.short, size = 40.dp) } },
                supportingContent = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(Fmt.duration(min) + (target?.let { " of about ${Fmt.duration(it)}" } ?: ""))
                        target?.let { t ->
                            LinearProgressIndicator(
                                progress = { (min.toFloat() / t).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                                drawStopIndicator = {},
                            )
                        }
                    }
                },
            ) { Text(c?.title ?: if (id == null) "No course" else "Course", maxLines = 1) }
        }
    }
}

/**
 * The average the remaining ECTS need for a final grade the user picks, under TUM's rule that only the first decimal
 * counts.
 */
@Composable
private fun NeededCard(
    d: DegreeProgress,
    defaultGoal: Double,
) {
    var goal by rememberSaveable(defaultGoal) { mutableStateOf(defaultGoal) }
    val needed = d.neededAverage(goal)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Final grade I want", style = MaterialTheme.typography.titleSmallEmphasized, modifier = Modifier.padding(start = 4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (GOALS + defaultGoal).distinct().sorted().forEach { g ->
                FilterChip(selected = g == goal, onClick = { goal = g }, label = { Text("${g.fmt(1)} or better") })
            }
        }
        val c = MaterialTheme.colorScheme
        val (text, color) =
            when {
                needed == null -> "Nothing left to earn." to c.onSurfaceVariant
                needed < Grades.BEST -> "Out of reach: even 1.0 in the remaining ${d.remainingEcts.fmt()} ECTS is not enough." to c.error
                needed > Grades.PASS_LIMIT -> "Any pass will do for the remaining ${d.remainingEcts.fmt()} ECTS." to c.primary
                else -> "Your remaining ${d.remainingEcts.fmt()} ECTS need an average better than ${needed.fmt(2)}." to c.onSurface
            }
        Text(text, style = MaterialTheme.typography.bodyLarge, color = color, modifier = Modifier.padding(start = 4.dp))
        Text(
            "TUM drops the decimals after the first: an average of 1.86 is a 1.8. Module weighting and dropped " +
                "modules are not counted in.",
            style = MaterialTheme.typography.bodySmall,
            color = c.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp),
        )
    }
}

private val GOALS = listOf(1.3, 1.5, 1.7, 2.0, 2.3, 2.5, 3.0)
private const val TRACK_ALPHA = 0.2f
private const val BEST = 1.0
private const val WORST = 5.0
