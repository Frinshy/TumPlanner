@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.tumplanner.data.EventDraft
import app.tumplanner.ui.Fmt
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** Button that shows [date] and opens the date picker. */
@Composable
fun DateButton(
    date: LocalDate,
    onPick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = modifier) {
        Icon(Icons.Rounded.CalendarMonth, null, Modifier.padding(end = 8.dp))
        Text("${Fmt.day(date)}${date.year}", maxLines = 1)
    }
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

/**
 * Button that shows a time ([minutes] after midnight) and opens the time picker: the dial on phones, typed input on
 * wider windows where a keyboard is at hand.
 */
@Composable
fun TimeButton(
    label: String,
    minutes: Int,
    onPick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = modifier) {
        Icon(Icons.Rounded.AccessTime, null, Modifier.padding(end = 8.dp))
        Text(Fmt.clock(minutes), maxLines = 1)
    }
    if (open) {
        val state = rememberTimePickerState(minutes / HOUR, minutes % HOUR, is24Hour = !Fmt.hour12)
        TimePickerDialog(
            onDismissRequest = { open = false },
            title = { Text(label) },
            confirmButton = {
                TextButton(onClick = {
                    onPick(state.hour * HOUR + state.minute)
                    open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        ) {
            if (LocalWindowClass.current.compact) TimePicker(state) else TimeInput(state)
        }
    }
}

/** Create or edit an own event. [initial] null means a new event on [day]. */
@Composable
fun EventEditorSheet(
    initial: EventDraft?,
    day: LocalDate,
    onSave: (EventDraft) -> Unit,
    onDismiss: () -> Unit,
    /** New events only: offers a repeat, and gets every occurrence when one is picked. */
    onSaveSeries: ((List<EventDraft>) -> Unit)? = null,
) {
    var title by rememberSaveable { mutableStateOf(initial?.title.orEmpty()) }
    var everyWeeks by rememberSaveable { mutableIntStateOf(0) }
    var until by rememberSaveable { mutableStateOf<Long?>(null) }
    var location by rememberSaveable { mutableStateOf(initial?.location.orEmpty()) }
    var allDay by rememberSaveable { mutableStateOf(initial?.allDay == true) }
    var date by rememberSaveable { mutableStateOf((initial?.start?.let { Fmt.local(it).date } ?: day).toEpochDays()) }
    var from by rememberSaveable { mutableIntStateOf(initial?.start?.let(Fmt::minuteOfDay) ?: DEFAULT_START) }
    var to by rememberSaveable { mutableIntStateOf(initial?.end?.let(Fmt::minuteOfDay) ?: (DEFAULT_START + HOUR)) }
    val d = LocalDate.fromEpochDays(date)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (initial == null) runCatching { focus.requestFocus() } }

    fun on(day: LocalDate): EventDraft? =
        when {
            title.isBlank() -> null
            allDay -> EventDraft(title, Fmt.startOf(day), Fmt.startOf(day.plus(1, DateTimeUnit.DAY)), true, location)
            // An end before the start means the event runs past midnight.
            else ->
                EventDraft(
                    title,
                    Fmt.at(day, from),
                    if (to > from) Fmt.at(day, to) else Fmt.at(day.plus(1, DateTimeUnit.DAY), to),
                    false,
                    location,
                )
        }
    val draft = on(d)
    val last = until?.let { LocalDate.fromEpochDays(it) } ?: d.plus(DEFAULT_REPEAT_WEEKS * WEEK, DateTimeUnit.DAY)
    val series =
        if (everyWeeks > 0 && draft != null) {
            repeatDays(d, last, everyWeeks).mapNotNull(::on)
        } else {
            emptyList()
        }
    FormSheet(
        title = if (initial == null) "New event" else "Edit event",
        onDismiss = onDismiss,
        actions = {
            val label =
                when {
                    initial != null -> "Save"
                    series.size > 1 -> "Add ${series.size} events"
                    else -> "Add event"
                }
            FormActions(label, draft != null, onDismiss) {
                if (series.size > 1 && onSaveSeries != null) onSaveSeries(series) else draft?.let(onSave)
            }
        },
    ) {
        OutlinedTextField(
            title,
            { title = it },
            label = { Text("Title") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
        )
        SwitchRow("All day", allDay, { allDay = it }, ListItemDefaults.segmentedShapes(0, 1))
        DateButton(d, { date = it.toEpochDays() }, Modifier.fillMaxWidth())
        if (!allDay) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TimeButton("Starts", from, {
                    // Moving the start keeps the length.
                    val length = (to - from).let { if (it > 0) it else HOUR }
                    from = it
                    to = (it + length) % DAY_MIN
                }, Modifier.weight(1f))
                TimeButton("Ends", to, { to = it }, Modifier.weight(1f))
            }
        }
        OutlinedTextField(location, { location = it }, label = { Text("Place") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        if (initial == null && onSaveSeries != null) {
            Text("Repeat", style = MaterialTheme.typography.titleSmallEmphasized)
            SegmentedToggle(REPEATS, everyWeeks, ::repeatLabel, { everyWeeks = it }, Modifier.fillMaxWidth())
            if (everyWeeks > 0) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Until", Modifier.padding(start = 4.dp))
                    DateButton(last, { until = it.toEpochDays() }, Modifier.weight(1f))
                }
                Text(
                    "${series.size} events. Each one can be changed or deleted on its own later.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** [first], then every [everyWeeks] weeks up to and including [until]; at most [MAX_REPEATS] days. */
internal fun repeatDays(
    first: LocalDate,
    until: LocalDate,
    everyWeeks: Int,
): List<LocalDate> =
    generateSequence(first) { it.plus(everyWeeks * WEEK, DateTimeUnit.DAY) }
        .takeWhile { it <= until }
        .take(MAX_REPEATS)
        .toList()

private fun repeatLabel(weeks: Int) =
    when (weeks) {
        0 -> "Never"
        1 -> "Weekly"
        else -> "Every $weeks weeks"
    }

private val REPEATS = listOf(0, 1, 2)
private const val DEFAULT_REPEAT_WEEKS = 12
private const val MAX_REPEATS = 60

/** A new own task: title, and optionally when it is due. */
@Composable
fun NewTaskSheet(
    onAdd: (String, Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by rememberSaveable { mutableStateOf("") }
    var day by rememberSaveable { mutableStateOf<Long?>(null) }
    var time by rememberSaveable { mutableIntStateOf(END_OF_DAY) }
    val today = Fmt.today()
    val date = day?.let { LocalDate.fromEpochDays(it) }
    val ok = title.isNotBlank()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val submit = {
        if (ok) {
            onAdd(title, date?.let { Fmt.at(it, time) })
            onDismiss()
        }
    }
    FormSheet(title = "New task", onDismiss = onDismiss, actions = { FormActions("Add task", ok, onDismiss, submit) }) {
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("What needs doing?") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
        )
        Text("Due", style = MaterialTheme.typography.titleSmallEmphasized)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = date == null, onClick = { day = null }, label = { Text("No date") })
            FilterChip(selected = date == today, onClick = { day = today.toEpochDays() }, label = { Text("Today") })
            val tomorrow = today.plus(1, DateTimeUnit.DAY)
            FilterChip(selected = date == tomorrow, onClick = { day = tomorrow.toEpochDays() }, label = { Text("Tomorrow") })
            val week = today.plus(WEEK, DateTimeUnit.DAY)
            FilterChip(selected = date == week, onClick = { day = week.toEpochDays() }, label = { Text("In a week") })
        }
        if (date != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DateButton(date, { day = it.toEpochDays() }, Modifier.weight(1f))
                TimeButton("Due at", time, { time = it }, Modifier.weight(1f))
            }
        }
    }
}

private const val DAY_MS = 86_400_000L
private const val WEEK = 7
private const val HOUR = 60
private const val DAY_MIN = 24 * HOUR
private const val DEFAULT_START = 10 * HOUR
internal const val END_OF_DAY = 23 * 60 + 59
