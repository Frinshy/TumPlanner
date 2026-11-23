package app.uniplaner.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.shared.model.ArtemisProgress
import app.uniplaner.shared.model.CourseView
import app.uniplaner.shared.model.DegreeProgress
import app.uniplaner.shared.model.GradeView

/** F7: ECTS towards the degree, Artemis points per course, and the modules the user entered. */
@Composable
fun ProgressScreen(
    model: AppModel,
    modifier: Modifier,
) {
    val grades by model.grades.collectAsState()
    val courses by model.courses.collectAsState()
    val tasks by model.tasks.collectAsState()
    var editing by remember { mutableStateOf<GradeView?>(null) }
    var adding by remember { mutableStateOf(false) }
    val now = Fmt.now()
    val degree = DegreeProgress.of(grades)
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { DegreeCard(degree) }
        item { Section("Artemis this semester") }
        val withPoints = courses.mapNotNull { c -> ArtemisProgress.of(tasks.filter { it.courseId == c.id }, now)?.let { c to it } }
        if (withPoints.isEmpty()) item { Empty("No Artemis exercises with points yet.") }
        items(withPoints, key = { "artemis-${it.first.id}" }) { (c, p) ->
            ListItem(supportingContent = { Text(p.summary()) }) { Text(c.title) }
        }
        item { Section("Modules") }
        item {
            Text(
                "TUMonline sends no grades yet, so enter modules here: done with a grade, or running without one.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        items(grades, key = { it.id }) { g ->
            ListItem(
                modifier = Modifier.clickable { editing = g },
                supportingContent = {
                    Text(listOfNotNull(g.semester, "${g.ects.fmt()} ECTS").joinToString(" · "))
                },
                trailingContent = {
                    Text(
                        g.grade?.let { it.fmt(1) } ?: "running",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (g.grade != null && !g.passed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                },
            ) { Text(g.title) }
        }
        item {
            Button(onClick = { adding = true }, modifier = Modifier.padding(16.dp)) { Text("Add module") }
        }
    }
    if (adding || editing != null) {
        GradeDialog(model, editing, courses) {
            adding = false
            editing = null
        }
    }
}

@Composable
private fun DegreeCard(d: DegreeProgress) {
    Card(Modifier.fillMaxWidth().padding(16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("B.Sc. Informatik", style = MaterialTheme.typography.titleMedium)
            Text("${d.passedEcts.fmt()} of ${d.target.fmt()} ECTS", style = MaterialTheme.typography.headlineSmall)
            LinearProgressIndicator(progress = { (d.passedEcts / d.target).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            val parts =
                listOfNotNull(
                    d.average?.let { "average ${it.fmt(2)} (weighted by ECTS)" },
                    d.plannedEcts.takeIf { it > 0 }?.let { "${it.fmt()} ECTS running" },
                )
            if (parts.isNotEmpty()) Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** "34.5 of 50 points so far (69 %) · 30 still open · bonus 2". */
fun ArtemisProgress.summary(): String =
    listOfNotNull(
        if (reachable > 0) "${earned.fmt()} of ${reachable.fmt()} points so far (${percent?.fmt()} %)" else "nothing graded yet",
        open.takeIf { it > 0 }?.let { "${it.fmt()} still open" },
        bonus.takeIf { it > 0 }?.let { "bonus ${it.fmt()}" },
    ).joinToString(" · ")

@Composable
private fun GradeDialog(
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
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (g == null) "Add module" else "Edit module") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (courses.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                OutlinedTextField(title, { title = it }, label = { Text("Module") }, singleLine = true)
                OutlinedTextField(
                    ects,
                    { ects = it },
                    label = { Text("ECTS") },
                    singleLine = true,
                    isError =
                        ects.isNotBlank() && ectsValue == null,
                )
                OutlinedTextField(
                    grade,
                    { grade = it },
                    label = { Text("Grade") },
                    singleLine = true,
                    isError = !gradeOk,
                    supportingText = { Text("1.0 to 5.0; empty while it is still running") },
                )
                OutlinedTextField(semester, { semester = it }, label = { Text("Semester, e.g. WiSe 26/27") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(enabled = ok, onClick = {
                model.saveGrade(g?.id, title, ectsValue ?: 0.0, gradeValue.takeIf { grade.isNotBlank() }, semester, courseId)
                onClose()
            }) { Text("Save") }
        },
        dismissButton = {
            if (g != null) {
                TextButton(onClick = {
                    model.deleteGrade(g.id)
                    onClose()
                }) { Text("Delete") }
            }
            TextButton(onClick = onClose) { Text("Cancel") }
        },
    )
}

/** Up to [decimals] decimals, without trailing zeros unless [decimals] are asked for in full (grades: "1.0"). */
internal fun Double.fmt(decimals: Int = -1): String {
    if (decimals >= 0) {
        var f = 1.0
        repeat(decimals) { f *= TEN }
        val r = kotlin.math.round(this * f).toLong()
        if (decimals == 0) return r.toString()
        val whole = r / f.toLong()
        val frac = (kotlin.math.abs(r) % f.toLong()).toString().padStart(decimals, '0')
        return "$whole.$frac"
    }
    val r = kotlin.math.round(this * TEN) / TEN
    return if (r == kotlin.math.floor(r)) r.toLong().toString() else r.toString()
}

private const val TEN = 10.0
private const val BEST = 1.0
private const val WORST = 5.0
