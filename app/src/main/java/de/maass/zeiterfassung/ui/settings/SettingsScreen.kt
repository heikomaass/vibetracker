package de.maass.zeiterfassung.ui.settings

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.maass.zeiterfassung.R
import de.maass.zeiterfassung.data.ThemeSettings
import de.maass.zeiterfassung.domain.AppSettings
import de.maass.zeiterfassung.domain.FederalState
import de.maass.zeiterfassung.domain.WorkSchedule
import de.maass.zeiterfassung.ui.common.SingleDatePickerDialog
import de.maass.zeiterfassung.ui.formatBalance
import de.maass.zeiterfassung.ui.formatDuration
import de.maass.zeiterfassung.ui.theme.ThemeMode
import de.maass.zeiterfassung.ui.theme.ZeiterfassungTheme
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy")

private sealed interface SettingsDialog {
    data class Schedule(val original: WorkSchedule?) : SettingsDialog
    data class DeleteSchedule(val schedule: WorkSchedule) : SettingsDialog
    data object FederalStateChoice : SettingsDialog
    data object BalanceStart : SettingsDialog
    data object InitialBalance : SettingsDialog
}

@Composable
fun SettingsScreen(viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pendingRestore by viewModel.pendingRestore.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<SettingsDialog?>(null) }
    val close = { dialog = null }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(it) } }

    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let(viewModel::exportCsv)
    }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(viewModel::exportBackup)
    }
    // Any file type: cloud providers don't always label JSON as such; the content is validated anyway.
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::readBackup)
    }

    SettingsContent(
        state = state,
        onEditSchedule = { dialog = SettingsDialog.Schedule(it) },
        onDeleteSchedule = { dialog = SettingsDialog.DeleteSchedule(it) },
        onFederalState = { dialog = SettingsDialog.FederalStateChoice },
        onBalanceStart = { dialog = SettingsDialog.BalanceStart },
        onInitialBalance = { dialog = SettingsDialog.InitialBalance },
        onThemeMode = viewModel::setThemeMode,
        onDynamicColor = viewModel::setDynamicColor,
        onExportCsv = { csvLauncher.launch("zeiterfassung_${viewModel.today()}.csv") },
        onExportBackup = { backupLauncher.launch("zeiterfassung_backup_${viewModel.today()}.json") },
        onRestoreBackup = { restoreLauncher.launch(arrayOf("*/*")) },
        snackbar = snackbar,
        officeSection = { OfficeSection() },
        notebookSection = { NotebookSection() },
        automationLog = { AutomationLog() },
    )

    pendingRestore?.let { content ->
        RestoreDialog(content = content, onConfirm = viewModel::confirmRestore, onDismiss = viewModel::cancelRestore)
    }

    val settings = state.settings ?: return
    when (val d = dialog) {
        is SettingsDialog.Schedule -> ScheduleDialog(
            original = d.original,
            isFirst = d.original != null && d.original == state.schedules.lastOrNull(),
            template = d.original ?: state.schedules.firstOrNull(),
            onDismiss = close,
            onSave = { schedule ->
                viewModel.saveSchedule(d.original, schedule)
                close()
            },
        )
        is SettingsDialog.DeleteSchedule -> AlertDialog(
            onDismissRequest = close,
            title = { Text("Sollzeit löschen?") },
            text = {
                Text(
                    "Die Sollzeit ab ${DATE.format(d.schedule.validFrom)} wird gelöscht. " +
                        "Für diese Zeit gilt dann die vorherige Sollzeit, und die Salden werden neu berechnet.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteSchedule(d.schedule)
                    close()
                }) { Text("Löschen") }
            },
            dismissButton = { TextButton(onClick = close) { Text("Abbrechen") } },
        )
        SettingsDialog.FederalStateChoice -> FederalStateDialog(
            selected = settings.federalState,
            onDismiss = close,
            onSelect = {
                viewModel.setFederalState(it)
                close()
            },
        )
        SettingsDialog.BalanceStart -> SingleDatePickerDialog(
            initial = settings.balanceStart,
            onDismiss = close,
            onConfirm = {
                viewModel.setBalanceStart(it)
                close()
            },
        )
        SettingsDialog.InitialBalance -> InitialBalanceDialog(
            initialMinutes = settings.initialBalanceMinutes,
            balanceStart = settings.balanceStart,
            onDismiss = close,
            onSave = {
                viewModel.setInitialBalance(it)
                close()
            },
        )
        null -> Unit
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    state: SettingsUiState,
    onEditSchedule: (WorkSchedule?) -> Unit,
    onDeleteSchedule: (WorkSchedule) -> Unit,
    onFederalState: () -> Unit,
    onBalanceStart: () -> Unit,
    onInitialBalance: () -> Unit,
    onThemeMode: (ThemeMode) -> Unit,
    onDynamicColor: (Boolean) -> Unit,
    onExportCsv: () -> Unit,
    onExportBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    snackbar: SnackbarHostState,
    officeSection: @Composable () -> Unit = {},
    notebookSection: @Composable () -> Unit = {},
    automationLog: @Composable () -> Unit = {},
) {
    Scaffold(
        topBar = { TopAppBar(title = { Text("Einstellungen") }) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            SectionTitle("Sollzeit")
            Column(Modifier.padding(horizontal = 16.dp)) {
                state.schedules.forEachIndexed { index, schedule ->
                    ScheduleCard(
                        schedule = schedule,
                        isFirst = index == state.schedules.lastIndex,
                        canDelete = state.schedules.size > 1,
                        onClick = { onEditSchedule(schedule) },
                        onDelete = { onDeleteSchedule(schedule) },
                    )
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedButton(onClick = { onEditSchedule(null) }) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Neue Sollzeit ab Datum")
                }
                Text(
                    "Ändern sich deine Stunden, lege eine neue Sollzeit mit Startdatum an. " +
                        "So bleiben die Salden der Vergangenheit unverändert.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            state.settings?.let { settings ->
                SectionTitle("Feiertage")
                ListItem(
                    headlineContent = { Text("Bundesland") },
                    supportingContent = { Text(settings.federalState.displayName) },
                    modifier = Modifier.clickable(onClick = onFederalState),
                )

                SectionTitle("Saldo")
                ListItem(
                    headlineContent = { Text("Saldo zählt ab") },
                    supportingContent = { Text(DATE.format(settings.balanceStart)) },
                    modifier = Modifier.clickable(onClick = onBalanceStart),
                )
                ListItem(
                    headlineContent = { Text("Anfangssaldo") },
                    supportingContent = {
                        Text("${formatBalance(settings.initialBalanceMinutes)} h – Übertrag aus der Zeit davor")
                    },
                    modifier = Modifier.clickable(onClick = onInitialBalance),
                )
            }

            SectionTitle("Automatische Erfassung (Büro)")
            officeSection()

            SectionTitle("Automatische Erfassung (Homeoffice)")
            notebookSection()
            automationLog()

            SectionTitle("Darstellung")
            SingleChoiceSegmentedButtonRow(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                val modes = listOf(ThemeMode.SYSTEM to "System", ThemeMode.LIGHT to "Hell", ThemeMode.DARK to "Dunkel")
                modes.forEachIndexed { index, (mode, label) ->
                    SegmentedButton(
                        selected = state.theme.mode == mode,
                        onClick = { onThemeMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                    ) { Text(label) }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ListItem(
                    headlineContent = { Text("Farben vom Hintergrundbild") },
                    supportingContent = { Text("Material You") },
                    trailingContent = {
                        Switch(checked = state.theme.dynamicColor, onCheckedChange = onDynamicColor)
                    },
                    modifier = Modifier.clickable { onDynamicColor(!state.theme.dynamicColor) },
                )
            }

            SectionTitle("Daten")
            ListItem(
                headlineContent = { Text("CSV exportieren") },
                supportingContent = { Text("Tagesübersicht für Excel oder LibreOffice") },
                modifier = Modifier.clickable(onClick = onExportCsv),
            )
            ListItem(
                headlineContent = { Text("Backup erstellen") },
                supportingContent = { Text("Alle Daten als Datei sichern, z. B. in Google Drive") },
                modifier = Modifier.clickable(onClick = onExportBackup),
            )
            ListItem(
                headlineContent = { Text("Backup wiederherstellen") },
                supportingContent = { Text("Ersetzt alle aktuellen Daten durch die aus dem Backup") },
                modifier = Modifier.clickable(onClick = onRestoreBackup),
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
    )
}

fun DayOfWeek.short(): String = getDisplayName(TextStyle.SHORT_STANDALONE, Locale.GERMAN).removeSuffix(".")

@Composable
private fun ScheduleCard(
    schedule: WorkSchedule,
    isFirst: Boolean,
    canDelete: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (isFirst) "Von Anfang an" else "Ab ${DATE.format(schedule.validFrom)}",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    DayOfWeek.entries
                        .filter { schedule.minutesFor(it) > 0 }
                        .joinToString(" · ") { "${it.short()} ${formatDuration(schedule.minutesFor(it))}" },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "${formatDuration(schedule.weeklyMinutes)} h pro Woche",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (canDelete) {
                IconButton(onClick = onDelete) {
                    Icon(painterResource(R.drawable.ic_delete), contentDescription = "Löschen")
                }
            } else {
                Spacer(Modifier.width(16.dp))
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun SettingsPreview() {
    ZeiterfassungTheme(dynamicColor = false) {
        SettingsContent(
            state = SettingsUiState(
                loading = false,
                settings = AppSettings(FederalState.HE, LocalDate.of(2026, 11, 19), 150),
                schedules = listOf(
                    WorkSchedule.of(LocalDate.of(2027, 3, 1), 420, 420, 420, 240, 180),
                    WorkSchedule.of(LocalDate.of(2000, 1, 1), 480, 480, 480, 240, 240),
                ),
                theme = ThemeSettings(),
            ),
            onEditSchedule = {}, onDeleteSchedule = {}, onFederalState = {}, onBalanceStart = {},
            onInitialBalance = {}, onThemeMode = {}, onDynamicColor = {},
            onExportCsv = {}, onExportBackup = {}, onRestoreBackup = {}, snackbar = SnackbarHostState(),
        )
    }
}
