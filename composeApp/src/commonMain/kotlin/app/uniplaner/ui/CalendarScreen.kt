package app.uniplaner.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.uniplaner.data.AppModel
import app.uniplaner.data.label
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** Week agenda: TUMonline events and task deadlines per day, Monday to Sunday. */
@Composable
fun CalendarScreen(
    model: AppModel,
    modifier: Modifier = Modifier,
) {
    val events by model.events.collectAsState()
    val tasks by model.tasks.collectAsState()
    val today = Fmt.today()
    val thisMonday = today.minus(today.dayOfWeek.ordinal, DateTimeUnit.DAY)
    var monday by rememberSaveable { mutableLongStateOf(thisMonday.toEpochDays()) }
    val start = LocalDate.fromEpochDays(monday)
    val days = (0 until DAYS).map { start.plus(it, DateTimeUnit.DAY) }
    val now = Fmt.now()

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { monday -= DAYS }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous week") }
                Text(
                    "${Fmt.day(days.first())} – ${Fmt.day(days.last())}",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { monday = thisMonday.toEpochDays() }, enabled = start != thisMonday) { Text("This week") }
                IconButton(onClick = { monday += DAYS }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next week") }
            }
        }
        for (day in days) {
            val from = Fmt.startOf(day)
            val to = Fmt.startOf(day.plus(1, DateTimeUnit.DAY))
            val dayEvents = events.filter { !it.hidden && it.source.start < to && it.source.end > from }.sortedBy { it.source.start }
            val dayTasks = tasks.filter { t -> t.due?.let { it in from until to } == true }.sortedBy { it.due }
            item(key = "h$day") { Section(if (day == today) "${Fmt.day(day)} · today" else Fmt.day(day)) }
            if (dayEvents.isEmpty() && dayTasks.isEmpty()) item(key = "e$day") { Empty("Free") }
            items(dayEvents, key = { "$day/${it.id}" }) { EventCard(it, now) }
            items(dayTasks, key = { "$day/${it.id}" }) { t ->
                ListItem(
                    overlineContent = { Text("Deadline ${t.due?.let(Fmt::time).orEmpty()} · ${t.origin.label}") },
                    supportingContent = t.courseName?.let { { Text(it) } },
                    modifier = Modifier.padding(horizontal = 4.dp),
                ) { Text(t.title) }
            }
        }
    }
}

private const val DAYS = 7
