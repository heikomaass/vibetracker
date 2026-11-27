package de.maass.zeiterfassung.ui.day

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.maass.zeiterfassung.R
import de.maass.zeiterfassung.domain.WorkEntry
import de.maass.zeiterfassung.ui.entry.EntryDraft
import de.maass.zeiterfassung.ui.entry.EntryEditorDialog
import de.maass.zeiterfassung.ui.formatBalance
import de.maass.zeiterfassung.ui.formatDuration
import de.maass.zeiterfassung.ui.theme.LocalBalanceColors
import de.maass.zeiterfassung.ui.theme.ZeiterfassungTheme
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TITLE_DATE = DateTimeFormatter.ofPattern("EEEE, d. MMMM yyyy", Locale.GERMAN)
private val TIME = DateTimeFormatter.ofPattern("HH:mm")

@Composable
fun DayScreen(onBack: () -> Unit, viewModel: DayViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Pair<EntryDraft, Boolean>?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    DayContent(
        state = state,
        snackbar = snackbar,
        onBack = onBack,
        onAdd = { scope.launch { editing = viewModel.newDraft() to false } },
        onEdit = { item ->
            editing = EntryDraft(
                id = item.entry.id,
                start = item.from,
                end = item.to,
                breakMinutes = item.entry.breakMinutes,
                note = item.entry.note.orEmpty(),
            ) to (item.entry.end == null)
        },
        onDelete = { entry ->
            viewModel.delete(entry)
            scope.launch {
                val result = snackbar.showSnackbar("Eintrag gelöscht", actionLabel = "Rückgängig")
                if (result == SnackbarResult.ActionPerformed) viewModel.restore(entry)
            }
        },
        onAbsence = viewModel::setAbsence,
    )

    editing?.let { (draft, running) ->
        EntryEditorDialog(
            initial = draft,
            isRunning = running,
            onDismiss = { editing = null },
            onSave = viewModel::save,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayContent(
    state: DayUiState,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (EntryItem) -> Unit,
    onDelete: (WorkEntry) -> Unit,
    onAbsence: (AbsenceOption) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(TITLE_DATE.format(state.date)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Zurück")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAdd,
                icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                text = { Text("Eintrag") },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            state.holidayName?.let {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) {
                    Text(
                        it,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Spacer(Modifier.height(12.dp))
            }

            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Value("Ist", formatDuration(state.workedMinutes))
                    Value("Gutschrift", formatDuration(state.creditMinutes))
                    Value("Soll", formatDuration(state.targetMinutes))
                    val colors = LocalBalanceColors.current
                    Value(
                        "Saldo",
                        formatBalance(state.balanceMinutes),
                        when {
                            state.balanceMinutes > 0 -> colors.positive
                            state.balanceMinutes < 0 -> colors.negative
                            else -> Color.Unspecified
                        },
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            Text("Abwesenheit", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AbsenceOption.entries.forEach { option ->
                    FilterChip(
                        selected = state.absenceOption == option,
                        onClick = { onAbsence(option) },
                        label = { Text(option.label) },
                    )
                }
            }
            if (state.absenceOption != AbsenceOption.NONE && state.targetMinutes == 0) {
                Text(
                    "An diesem Tag gibt es kein Soll, daher keine Gutschrift.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(24.dp))
            Text("Arbeitszeiten", style = MaterialTheme.typography.titleMedium)
            if (state.entries.isEmpty()) {
                Text(
                    "Keine Einträge.",
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            state.entries.forEachIndexed { index, item ->
                if (index > 0) HorizontalDivider()
                EntryRow(item, onClick = { onEdit(item) }, onDelete = { onDelete(item.entry) })
            }
            Spacer(Modifier.height(88.dp)) // keep last row clear of the FAB
        }
    }
}

@Composable
private fun Value(label: String, value: String, color: Color = Color.Unspecified) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, color = color)
    }
}

@Composable
private fun EntryRow(item: EntryItem, onClick: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            val to = when {
                item.to == null -> "läuft"
                item.endsNextDay -> "${TIME.format(item.to)} (+1 Tag)"
                else -> TIME.format(item.to)
            }
            Text("${TIME.format(item.from)} – $to")
            val details = listOfNotNull(
                item.entry.breakMinutes.takeIf { it > 0 }?.let { "Pause $it min" },
                item.entry.note,
            ).joinToString(" · ")
            if (details.isNotEmpty()) {
                Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(formatDuration(item.minutes) + " h")
        IconButton(onClick = onDelete) {
            Icon(painterResource(R.drawable.ic_delete), contentDescription = "Löschen")
        }
    }
}

@PreviewLightDark
@Composable
private fun DayPreview() {
    val date = LocalDate.of(2026, 11, 19)
    fun item(id: Long, from: LocalTime, to: LocalTime?, minutes: Int, breakMinutes: Int = 0) = EntryItem(
        entry = WorkEntry(id = id, start = Instant.EPOCH, end = to?.let { Instant.EPOCH }, breakMinutes = breakMinutes),
        from = from, to = to, endsNextDay = false, minutes = minutes,
    )
    ZeiterfassungTheme(dynamicColor = false) {
        DayContent(
            state = DayUiState(
                loading = false,
                date = date,
                targetMinutes = 240,
                workedMinutes = 270,
                entries = listOf(
                    item(1, LocalTime.of(8, 0), LocalTime.of(12, 30), 240, breakMinutes = 30),
                    item(2, LocalTime.of(13, 0), null, 30),
                ),
            ),
            snackbar = SnackbarHostState(),
            onBack = {}, onAdd = {}, onEdit = {}, onDelete = {}, onAbsence = {},
        )
    }
}
