package de.maass.zeiterfassung.ui.entry

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.maass.zeiterfassung.ui.parseTimeDigits
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val TIME = DateTimeFormatter.ofPattern("HH:mm")

@Composable
fun EntryEditorDialog(
    initial: EntryDraft,
    isRunning: Boolean,
    onDismiss: () -> Unit,
    onSave: suspend (EntryDraft) -> String?,
    title: String = if (initial.id == 0L) "Neuer Eintrag" else "Eintrag bearbeiten",
) {
    var start by remember { mutableStateOf(initial.start) }
    var end by remember { mutableStateOf(initial.end ?: LocalTime.now().withSecond(0).withNano(0)) }
    var stillRunning by remember { mutableStateOf(isRunning) }
    var breakText by remember { mutableStateOf(if (initial.breakMinutes > 0) initial.breakMinutes.toString() else "") }
    var note by remember { mutableStateOf(initial.note) }
    var error by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf<String?>(null) } // "start" or "end"
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TimeField("Beginn", start, Modifier.weight(1f)) { picking = "start" }
                    Spacer(Modifier.width(12.dp))
                    TimeField("Ende", if (stillRunning) null else end, Modifier.weight(1f)) {
                        stillRunning = false
                        picking = "end"
                    }
                }
                if (isRunning) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = stillRunning, onCheckedChange = { stillRunning = it })
                        Text("Läuft noch")
                    }
                }
                if (!stillRunning && end <= start) {
                    Text(
                        "Ende am Folgetag",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = breakText,
                    onValueChange = { breakText = it.filter(Char::isDigit).take(3) },
                    label = { Text("Pause (Minuten)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Notiz (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val draft = initial.copy(
                    start = start,
                    end = if (stillRunning) null else end,
                    breakMinutes = breakText.toIntOrNull() ?: 0,
                    note = note,
                )
                scope.launch {
                    error = onSave(draft)
                    if (error == null) onDismiss()
                }
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )

    picking?.let { which ->
        TimeInputDialog(
            title = if (which == "start") "Beginn" else "Ende",
            initial = if (which == "start") start else end,
            onDismiss = { picking = null },
            onConfirm = {
                if (which == "start") start = it else end = it
                picking = null
            },
        )
    }
}

@Composable
private fun TimeField(label: String, time: LocalTime?, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
            Text(time?.let(TIME::format) ?: "läuft", style = MaterialTheme.typography.titleMedium)
        }
    }
}

/**
 * Time entry as plain digits ("1325" shows as "13:25"). The old value starts selected, so typing
 * replaces it. Replaces Material's TimeInput, which drops the first minute digit after its
 * automatic jump from the hour field.
 */
@Composable
private fun TimeInputDialog(
    title: String,
    initial: LocalTime,
    onDismiss: () -> Unit,
    onConfirm: (LocalTime) -> Unit,
) {
    val initialDigits = "%02d%02d".format(initial.hour, initial.minute)
    var value by remember { mutableStateOf(TextFieldValue(initialDigits, TextRange(0, initialDigits.length))) }
    val time = parseTimeDigits(value.text)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { new ->
                    val digits = new.text.filter(Char::isDigit).take(4)
                    value = TextFieldValue(digits, TextRange(digits.length))
                },
                label = { Text("Uhrzeit") },
                placeholder = { Text("z. B. 13:25") },
                supportingText = {
                    if (time == null && value.text.isNotEmpty()) Text("Keine gültige Uhrzeit")
                },
                isError = time == null && value.text.isNotEmpty(),
                visualTransformation = TimeDigitsTransformation,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { time?.let(onConfirm) }),
                singleLine = true,
                textStyle = MaterialTheme.typography.headlineMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus),
            )
        },
        confirmButton = { TextButton(enabled = time != null, onClick = { time?.let(onConfirm) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

/** Shows "1325" as "13:25" (colon before the last two digits once there are three or more). */
private object TimeDigitsTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val digits = text.text
        if (digits.length < 3) return TransformedText(text, OffsetMapping.Identity)
        val colonAt = digits.length - 2
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = if (offset <= colonAt) offset else offset + 1
            override fun transformedToOriginal(offset: Int) = if (offset <= colonAt) offset else offset - 1
        }
        return TransformedText(AnnotatedString(digits.substring(0, colonAt) + ":" + digits.substring(colonAt)), mapping)
    }
}
