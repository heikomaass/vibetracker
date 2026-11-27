package de.maass.zeiterfassung.ui.absence

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.maass.zeiterfassung.domain.AbsenceType
import de.maass.zeiterfassung.domain.VacationAllowance
import de.maass.zeiterfassung.ui.common.toPickerDate
import de.maass.zeiterfassung.ui.common.toPickerMillis
import de.maass.zeiterfassung.ui.formatDays
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DATE = DateTimeFormatter.ofPattern("EE dd.MM.yyyy", Locale.GERMAN)

@Composable
fun AddAbsenceDialog(
    workdaysBetween: suspend (LocalDate, LocalDate) -> List<LocalDate>,
    onDismiss: () -> Unit,
    onSave: (from: LocalDate, to: LocalDate, type: AbsenceType, fraction: Double) -> Unit,
) {
    var type by remember { mutableStateOf(AbsenceType.VACATION) }
    var from by remember { mutableStateOf(LocalDate.now()) }
    var to by remember { mutableStateOf(LocalDate.now()) }
    var halfDay by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var workdays by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(from, to) { workdays = workdaysBetween(from, to).size }
    val singleDay = from == to
    val days = (workdays ?: 0) * if (halfDay && singleDay) 0.5 else 1.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Abwesenheit eintragen") },
        text = {
            Column {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AbsenceType.entries.forEach {
                        FilterChip(selected = type == it, onClick = { type = it }, label = { Text(it.label()) })
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Zeitraum", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (singleDay) DATE.format(from) else "${DATE.format(from)} – ${DATE.format(to)}")
                }
                if (singleDay) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = halfDay, onCheckedChange = { halfDay = it })
                        Text("Halber Tag")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    when (workdays) {
                        null -> ""
                        0 -> "In diesem Zeitraum gibt es keinen Arbeitstag."
                        else -> "${formatDays(days)} Arbeitstag${if (days == 1.0) "" else "e"}. " +
                            "Wochenenden, Feiertage und freie Tage werden übersprungen."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (workdays == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = (workdays ?: 0) > 0,
                onClick = { onSave(from, to, type, if (halfDay && singleDay) 0.5 else 1.0) },
            ) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )

    if (picking) {
        RangePickerDialog(
            initialFrom = from,
            initialTo = to,
            onDismiss = { picking = false },
            onConfirm = { start, end ->
                from = start
                to = end
                picking = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RangePickerDialog(
    initialFrom: LocalDate,
    initialTo: LocalDate,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate, LocalDate) -> Unit,
) {
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initialFrom.toPickerMillis(),
        initialSelectedEndDateMillis = initialTo.toPickerMillis(),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = state.selectedStartDateMillis != null,
                onClick = {
                    val start = state.selectedStartDateMillis!!.toPickerDate()
                    val end = state.selectedEndDateMillis?.toPickerDate() ?: start
                    onConfirm(start, end)
                },
            ) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    ) {
        DateRangePicker(state = state, modifier = Modifier.weight(1f))
    }
}

/** Parses "30", "2,5" or "2.5". */
private fun parseDays(text: String): Double? = text.replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }

@Composable
fun AllowanceDialog(
    year: Int,
    initial: VacationAllowance?,
    onDismiss: () -> Unit,
    onSave: (days: Double, carryOver: Double) -> Unit,
) {
    var daysText by remember { mutableStateOf(initial?.days?.let(::formatDays).orEmpty()) }
    var carryText by remember { mutableStateOf(initial?.carryOver?.takeIf { it > 0 }?.let(::formatDays).orEmpty()) }
    val days = parseDays(daysText)
    val carry = if (carryText.isBlank()) 0.0 else parseDays(carryText)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Urlaubsanspruch $year") },
        text = {
            Column {
                OutlinedTextField(
                    value = daysText,
                    onValueChange = { daysText = it },
                    label = { Text("Urlaubstage pro Jahr") },
                    isError = daysText.isNotBlank() && days == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = carryText,
                    onValueChange = { carryText = it },
                    label = { Text("Resturlaub aus ${year - 1}") },
                    isError = carry == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Urlaub wird in Tagen gezählt: Ein Donnerstag mit 4 h ist ein Urlaubstag.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = days != null && carry != null, onClick = { onSave(days!!, carry!!) }) {
                Text("Speichern")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
