package de.maass.zeiterfassung.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.maass.zeiterfassung.data.backup.BackupContent
import de.maass.zeiterfassung.domain.FederalState
import de.maass.zeiterfassung.domain.WorkSchedule
import de.maass.zeiterfassung.ui.common.SingleDatePickerDialog
import de.maass.zeiterfassung.ui.count
import de.maass.zeiterfassung.ui.formatBalance
import de.maass.zeiterfassung.ui.formatDuration
import de.maass.zeiterfassung.ui.parseBalance
import de.maass.zeiterfassung.ui.parseDuration
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val DATE = DateTimeFormatter.ofPattern("EE dd.MM.yyyy", java.util.Locale.GERMAN)
private const val MAX_DAY_MINUTES = 24 * 60

/**
 * Edits a schedule version. The first (oldest) version always applies "from the beginning",
 * so its start date isn't editable.
 */
@Composable
fun ScheduleDialog(
    original: WorkSchedule?,
    isFirst: Boolean,
    template: WorkSchedule?,
    onDismiss: () -> Unit,
    onSave: (WorkSchedule) -> Unit,
) {
    var validFrom by remember { mutableStateOf(original?.validFrom ?: LocalDate.now()) }
    val texts = remember {
        mutableStateListOf(*DayOfWeek.entries.map { day ->
            template?.minutesFor(day)?.takeIf { it > 0 }?.let(::formatDuration).orEmpty()
        }.toTypedArray())
    }
    var pickingDate by remember { mutableStateOf(false) }
    val minutes = texts.map { text -> parseDuration(text)?.takeIf { it <= MAX_DAY_MINUTES } }
    val valid = minutes.all { it != null }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (original == null) "Neue Sollzeit" else "Sollzeit bearbeiten") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (isFirst) {
                    Text("Gilt von Anfang an", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text("Gültig ab", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = { pickingDate = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(DATE.format(validFrom))
                    }
                }
                Spacer(Modifier.height(8.dp))
                DayOfWeek.entries.forEachIndexed { index, day ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                        Text(day.short(), modifier = Modifier.width(48.dp))
                        OutlinedTextField(
                            value = texts[index],
                            onValueChange = { texts[index] = it },
                            placeholder = { Text("frei") },
                            isError = minutes[index] == null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    if (valid) "Summe: ${formatDuration(minutes.sumOf { it ?: 0 })} h pro Woche"
                    else "Bitte Stunden als 8, 7,5 oder 7:30 eingeben.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (valid) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                onSave(WorkSchedule(validFrom, DayOfWeek.entries.mapIndexed { i, day -> day to (minutes[i] ?: 0) }.toMap()))
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )

    if (pickingDate) {
        SingleDatePickerDialog(
            initial = validFrom,
            onDismiss = { pickingDate = false },
            onConfirm = {
                validFrom = it
                pickingDate = false
            },
        )
    }
}

@Composable
fun FederalStateDialog(
    selected: FederalState,
    onDismiss: () -> Unit,
    onSelect: (FederalState) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bundesland") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                FederalState.entries.forEach { state ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(state) },
                    ) {
                        RadioButton(selected = state == selected, onClick = { onSelect(state) })
                        Text(state.displayName)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}

@Composable
fun InitialBalanceDialog(
    initialMinutes: Int,
    balanceStart: LocalDate,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit,
) {
    var text by remember { mutableStateOf(if (initialMinutes == 0) "" else formatBalance(initialMinutes)) }
    val minutes = parseBalance(text)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Anfangssaldo") },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Stunden, z. B. 12:30 oder -3,5") },
                    isError = minutes == null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Überstunden (+) oder Minusstunden (−) vor dem " +
                        "${balanceStart.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))}, " +
                        "z. B. der Stand aus deiner bisherigen App.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = minutes != null, onClick = { minutes?.let(onSave) }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
fun RestoreDialog(content: BackupContent, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val exported = content.exportedAt?.let {
        " vom " + DateTimeFormatter.ofPattern("dd.MM.yyyy, HH:mm 'Uhr'").format(it.atZone(java.time.ZoneId.systemDefault()))
    }.orEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Backup wiederherstellen?") },
        text = {
            Text(
                "Backup$exported:\n" +
                    "• ${count(content.entries.size, "Eintrag", "Einträge")}\n" +
                    "• ${count(content.absences.size, "Abwesenheitstag", "Abwesenheitstage")}\n" +
                    "• ${count(content.schedules.size, "Sollzeit", "Sollzeiten")}\n\n" +
                    "Alle aktuellen Daten in der App werden dabei ersetzt. Das lässt sich nicht rückgängig machen – " +
                    "erstelle vorher ggf. ein Backup der aktuellen Daten.",
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Ersetzen") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
