@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.uniplaner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.shared.model.ArtemisProgress
import app.uniplaner.shared.model.CourseView
import app.uniplaner.shared.model.DegreeProgress
import app.uniplaner.shared.model.GradeView
import app.uniplaner.ui.theme.Dimens

/** ECTS towards the degree, Artemis points per course, and the modules the user entered. */
@Composable
fun ProgressScreen(
    model: AppModel,
    onBack: () -> Unit,
) {
    val grades by model.grades.collectAsState()
    val courses by model.courses.collectAsState()
    val tasks by model.tasks.collectAsState()
    var editing by remember { mutableStateOf<GradeView?>(null) }
    var adding by remember { mutableStateOf(false) }
    val now = Fmt.now()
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
            item(key = "artemisH") { Section("Artemis this semester") }
            val withPoints = courses.mapNotNull { c -> ArtemisProgress.of(tasks.filter { it.courseId == c.id }, now)?.let { c to it } }
            if (withPoints.isEmpty()) item(key = "artemisE") { Empty("No Artemis exercises with points yet.") }
            group(withPoints, { "artemis-${it.first.id}" }) { (c, p), shapes ->
                SegmentedListItem(
                    shapes = shapes,
                    colors = groupColors(),
                    leadingContent = { CourseMark(c.id, c.short, size = 40.dp) },
                    supportingContent = {
                        Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(p.summary())
                            if (p.reachable > 0) LinearWavyProgressIndicator(progress = { p.share }, modifier = Modifier.fillMaxWidth())
                        }
                    },
                ) { Text(c.title) }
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
                    supportingContent = { Text(listOfNotNull(g.semester, "${g.ects.fmt()} ECTS").joinToString(" · ")) },
                    trailingContent = {
                        Text(
                            g.grade?.fmt(1) ?: "running",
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
                d.average?.let { "average ${it.fmt(2)} (weighted by ECTS)" },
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
                model.saveGrade(g?.id, title, ectsValue ?: 0.0, gradeValue.takeIf { grade.isNotBlank() }, semester, courseId)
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
        OutlinedTextField(
            semester,
            { semester = it },
            label = { Text("Semester, e.g. WiSe 26/27") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private const val TRACK_ALPHA = 0.2f
private const val BEST = 1.0
private const val WORST = 5.0
