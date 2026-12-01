@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.tumplanner.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.tumplanner.shared.model.Reminders

/**
 * A number setting: the value between minus and plus buttons, moving by [step] inside [range]. [format] says it the
 * way the user reads it ("25 min", "9:00").
 */
@Composable
fun StepperRow(
    label: String,
    value: Int,
    onChange: (Int) -> Unit,
    range: IntRange,
    shapes: ListItemShapes,
    step: Int = 1,
    hint: String? = null,
    format: (Int) -> String = { it.toString() },
) {
    val haptics = rememberHaptics()

    fun move(by: Int) {
        val next = (value + by).coerceIn(range)
        if (next != value) {
            haptics.tick()
            onChange(next)
        }
    }
    SegmentedListItem(
        shapes = shapes,
        colors = groupColors(),
        verticalAlignment = Alignment.CenterVertically,
        supportingContent = hint?.let { { Text(it) } },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilledTonalIconButton(onClick = { move(-step) }, enabled = value > range.first, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Remove, "Less")
                }
                Text(
                    format(value),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.widthIn(min = 64.dp).semantics { contentDescription = "$label: ${format(value)}" },
                    textAlign = TextAlign.Center,
                )
                FilledTonalIconButton(onClick = { move(step) }, enabled = value < range.last, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Add, "More")
                }
            }
        },
    ) { Text(label) }
}

/**
 * A short list of minute values the user keeps (timer presets, estimate chips): each as a chip to remove, and one to
 * add another. At least one always stays.
 */
@Composable
fun MinuteListEditor(
    values: List<Int>,
    onChange: (List<Int>) -> Unit,
    max: Int,
    maxCount: Int,
    format: (Int) -> String,
    addTitle: String,
) {
    var adding by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        values.forEach { v ->
            InputChip(
                selected = false,
                onClick = { if (values.size > 1) onChange(values - v) },
                enabled = values.size > 1,
                label = { Text(format(v)) },
                trailingIcon = { Icon(Icons.Rounded.Close, "Remove ${format(v)}", Modifier.size(18.dp)) },
            )
        }
        if (values.size < maxCount) {
            AssistChip(
                onClick = { adding = true },
                label = { Text("Add") },
                leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) },
            )
        }
    }
    if (adding) {
        NumberDialog(addTitle, "Minutes", 1..max, onDismiss = { adding = false }) { onChange(values + it) }
    }
}

/** Asks for a whole number in [range]; OK stays off until the input is one. */
@Composable
fun NumberDialog(
    title: String,
    label: String,
    range: IntRange,
    initial: Int? = null,
    units: List<Pair<String, Int>> = emptyList(),
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit,
) {
    var text by remember { mutableStateOf(initial?.toString().orEmpty()) }
    var unit by remember { mutableStateOf(units.firstOrNull()) }
    val value =
        text
            .trim()
            .toIntOrNull()
            ?.let { it * (unit?.second ?: 1) }
            ?.takeIf { it in range }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    text,
                    { text = it.filter(Char::isDigit).take(MAX_DIGITS) },
                    label = { Text(label) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = text.isNotEmpty() && value == null,
                    modifier = Modifier.fillMaxWidth(),
                )
                unit?.let { u -> SegmentedToggle(units, u, { it.first }, { unit = it }, Modifier.fillMaxWidth()) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                value?.let(onPick)
                onDismiss()
            }, enabled = value != null) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * Reminder times before a deadline: the usual ones and any the user added as chips to tick, and one to add a time of
 * their own. With [keepOne], the last chosen one cannot be unticked.
 */
@Composable
fun ReminderChips(
    chosen: List<Int>,
    onChange: (List<Int>) -> Unit,
    keepOne: Boolean,
    modifier: Modifier = Modifier,
) {
    var adding by remember { mutableStateOf(false) }
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        (Reminders.OPTIONS_MIN + chosen).distinct().sortedDescending().forEach { off ->
            val on = off in chosen
            FilterChip(
                selected = on,
                enabled = !on || !keepOne || chosen.size > 1,
                onClick = { onChange(if (on) chosen - off else chosen + off) },
                label = { Text(Reminders.span(off)) },
            )
        }
        AssistChip(onClick = {
            adding = true
        }, label = { Text("Other time") }, leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) })
    }
    if (adding) {
        NumberDialog(
            "Remind before the deadline",
            "How long before",
            1..Reminders.MAX_OFFSET_MIN,
            units = REMINDER_UNITS,
            onDismiss = { adding = false },
        ) { if (it !in chosen) onChange(chosen + it) }
    }
}

private val REMINDER_UNITS = listOf("Minutes" to 1, "Hours" to 60, "Days" to 24 * 60)
private const val MAX_DIGITS = 5

/** Small label above a group of controls inside a settings card. */
@Composable
fun SettingLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(text, style = MaterialTheme.typography.titleSmallEmphasized, modifier = modifier.padding(start = 4.dp, top = 4.dp))
}
