package app.uniplaner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.uniplaner.data.EventDraft
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** Button that shows [date] and opens a date picker. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateButton(
    date: LocalDate,
    onPick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = modifier) { Text("${Fmt.day(date)}${date.year}") }
    if (open) {
        // The picker works in UTC midnights.
        val state = rememberDatePickerState(initialSelectedDateMillis = date.toEpochDays() * DAY_MS)
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onPick(LocalDate.fromEpochDays(it / DAY_MS)) }
                    open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}

/** A time typed as text ("9:30"). Shows an error while it does not parse. */
@Composable
fun TimeField(
    label: String,
    text: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) = OutlinedTextField(
    value = text,
    onValueChange = onChange,
    label = { Text(label) },
    singleLine = true,
    isError = Fmt.parseTime(text) == null,
    modifier = modifier,
)

/** Create or edit an own event. [initial] null means a new event on [day]. */
@Composable
fun EventEditorDialog(
    initial: EventDraft?,
    day: LocalDate,
    onSave: (EventDraft) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by rememberSaveable { mutableStateOf(initial?.title.orEmpty()) }
    var location by rememberSaveable { mutableStateOf(initial?.location.orEmpty()) }
    var allDay by rememberSaveable { mutableStateOf(initial?.allDay == true) }
    var date by rememberSaveable { mutableStateOf((initial?.start?.let { Fmt.local(it).date } ?: day).toEpochDays()) }
    var from by rememberSaveable { mutableStateOf(initial?.start?.let { Fmt.clock(Fmt.minuteOfDay(it)) } ?: "10:00") }
    var to by rememberSaveable { mutableStateOf(initial?.end?.let { Fmt.clock(Fmt.minuteOfDay(it)) } ?: "11:00") }
    val d = LocalDate.fromEpochDays(date)
    val start = Fmt.parseTime(from)
    val end = Fmt.parseTime(to)
    val draft =
        when {
            title.isBlank() -> null
            allDay -> EventDraft(title, Fmt.startOf(d), Fmt.startOf(d.plus(1, DateTimeUnit.DAY)), true, location)
            start == null || end == null -> null
            // An end before the start means the event runs past midnight.
            else ->
                EventDraft(
                    title,
                    Fmt.at(d, start),
                    if (end > start) Fmt.at(d, end) else Fmt.at(d.plus(1, DateTimeUnit.DAY), end),
                    false,
                    location,
                )
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New event" else "Edit event") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                DateButton(d, { date = it.toEpochDays() }, Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Switch(allDay, { allDay = it })
                    Text("All day")
                }
                if (!allDay) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TimeField("From", from, { from = it }, Modifier.weight(1f))
                        TimeField("To", to, { to = it }, Modifier.weight(1f))
                    }
                }
                OutlinedTextField(
                    location,
                    { location = it },
                    label = { Text("Place") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { draft?.let(onSave) }, enabled = draft != null) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private const val DAY_MS = 86_400_000L
