package de.maass.zeiterfassung.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.maass.zeiterfassung.data.NotebookPreferences
import de.maass.zeiterfassung.data.NotebookSettings
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val TIME = DateTimeFormatter.ofPattern("dd.MM. HH:mm")

/** Settings for automatic tracking via the work notebook (Mac → ntfy → app). */
@Composable
fun NotebookSection(viewModel: NotebookViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings = state.settings
    val context = LocalContext.current
    var editServer by remember { mutableStateOf(false) }
    var confirmNewTopic by remember { mutableStateOf(false) }

    Column(Modifier.padding(horizontal = 16.dp)) {
        Text(
            "Startet die Erfassung, wenn du dein Arbeitsnotebook (Mac) entsperrst, und beendet sie beim Sperren, " +
                "Zuklappen oder Ruhezustand. Dafür läuft auf dem Mac das kleine Programm „notebook-watch“ " +
                "(siehe README). Die App holt die Ereignisse etwa alle 15 Minuten ab, die Uhrzeiten stammen vom Mac.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    ListItem(
        headlineContent = { Text("Über das Notebook erfassen") },
        supportingContent = { Text(status(settings)) },
        trailingContent = { Switch(checked = settings.enabled, onCheckedChange = viewModel::setEnabled) },
    )

    val topic = settings.topic ?: return
    ListItem(
        headlineContent = { Text("Server") },
        supportingContent = { Text(settings.server) },
        modifier = Modifier.clickable { editServer = true },
    )
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text("Einrichtung auf dem Mac (im Ordner tools/notebook-watch):", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(4.dp))
        val command = installCommand(topic, settings.server)
        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small) {
            SelectionContainer {
                Text(
                    command,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(8.dp).fillMaxWidth(),
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { copy(context, command) }) { Text("Befehl kopieren") }
            TextButton(onClick = { confirmNewTopic = true }) { Text("Neues Thema") }
        }
        Text(
            "Das Thema ist zufällig und wirkt wie ein Passwort: Wer es kennt, kann die Ereignisse lesen und senden. " +
                "Übertragen wird nur „gesperrt/entsperrt“ mit Uhrzeit.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (settings.enabled) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = viewModel::syncNow, enabled = !state.syncing) { Text("Jetzt abrufen") }
                if (state.syncing) {
                    Spacer(Modifier.width(12.dp))
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }
        }
    }

    if (editServer) {
        ServerDialog(
            server = settings.server,
            onConfirm = {
                viewModel.setServer(it)
                editServer = false
            },
            onDismiss = { editServer = false },
        )
    }
    if (confirmNewTopic) {
        AlertDialog(
            onDismissRequest = { confirmNewTopic = false },
            title = { Text("Neues Thema erzeugen?") },
            text = { Text("Das bisherige Thema funktioniert dann nicht mehr. notebook-watch muss auf dem Mac mit dem neuen Befehl neu eingerichtet werden.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.newTopic()
                    confirmNewTopic = false
                }) { Text("Erzeugen") }
            },
            dismissButton = { TextButton(onClick = { confirmNewTopic = false }) { Text("Abbrechen") } },
        )
    }
}

private fun status(settings: NotebookSettings): String {
    if (!settings.enabled) return "Aus"
    settings.lastError?.let { return "Abruf fehlgeschlagen: $it" }
    val last = settings.lastEventTime?.let {
        val state = if (settings.lastUnlocked == true) "entsperrt" else "gesperrt"
        "Zuletzt $state am ${TIME.format(it.atZone(ZoneId.systemDefault()))}"
    } ?: "Noch keine Meldung vom Notebook"
    val synced = settings.lastSync?.let { " · abgerufen ${TIME.format(it.atZone(ZoneId.systemDefault()))}" } ?: ""
    return last + synced
}

fun installCommand(topic: String, server: String): String =
    if (server == NotebookPreferences.DEFAULT_SERVER) "./install.sh $topic" else "./install.sh $topic $server"

private fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("notebook-watch", text))
    Toast.makeText(context, "Kopiert", Toast.LENGTH_SHORT).show()
}

@Composable
private fun ServerDialog(server: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(server) }
    val valid = Regex("https?://[^\\s/]+(/.*)?").matches(text.trim())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ntfy-Server") },
        text = {
            Column {
                Text(
                    "Standard ist der öffentliche Dienst ntfy.sh. Ein eigener ntfy-Server geht genauso.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    isError = !valid,
                    singleLine = true,
                    placeholder = { Text(NotebookPreferences.DEFAULT_SERVER) },
                )
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onConfirm(text) }) { Text("Speichern") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
