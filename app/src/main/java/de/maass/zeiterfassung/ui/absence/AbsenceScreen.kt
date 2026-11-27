package de.maass.zeiterfassung.ui.absence

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.maass.zeiterfassung.R
import de.maass.zeiterfassung.domain.Absence
import de.maass.zeiterfassung.domain.AbsencePeriod
import de.maass.zeiterfassung.domain.AbsenceType
import de.maass.zeiterfassung.domain.VacationAllowance
import de.maass.zeiterfassung.domain.VacationSummary
import de.maass.zeiterfassung.ui.formatDays
import de.maass.zeiterfassung.ui.theme.LocalBalanceColors
import de.maass.zeiterfassung.ui.theme.ZeiterfassungTheme
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SHORT = DateTimeFormatter.ofPattern("EE dd.MM.", Locale.GERMAN)
private val LONG = DateTimeFormatter.ofPattern("EE dd.MM.yyyy", Locale.GERMAN)

fun AbsenceType.label(): String = when (this) {
    AbsenceType.VACATION -> "Urlaub"
    AbsenceType.SICK -> "Krank"
    AbsenceType.OTHER -> "Sonstiges"
}

@Composable
fun AbsenceScreen(viewModel: AbsenceViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var editingAllowance by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    AbsenceContent(
        state = state,
        snackbar = snackbar,
        onPreviousYear = viewModel::previousYear,
        onNextYear = viewModel::nextYear,
        onAdd = { adding = true },
        onEditAllowance = { editingAllowance = true },
        onDelete = { absences ->
            viewModel.delete(absences)
            scope.launch {
                val result = snackbar.showSnackbar("Abwesenheit gelöscht", actionLabel = "Rückgängig")
                if (result == SnackbarResult.ActionPerformed) viewModel.restore(absences)
            }
        },
    )

    if (adding) {
        AddAbsenceDialog(
            workdaysBetween = viewModel::workdaysBetween,
            onDismiss = { adding = false },
            onSave = { from, to, type, fraction ->
                viewModel.addAbsence(from, to, type, fraction)
                adding = false
            },
        )
    }
    if (editingAllowance) {
        AllowanceDialog(
            year = state.year,
            initial = state.allowance,
            onDismiss = { editingAllowance = false },
            onSave = { days, carryOver ->
                viewModel.saveAllowance(days, carryOver)
                editingAllowance = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AbsenceContent(
    state: AbsenceUiState,
    snackbar: SnackbarHostState,
    onPreviousYear: () -> Unit,
    onNextYear: () -> Unit,
    onAdd: () -> Unit,
    onEditAllowance: () -> Unit,
    onDelete: (List<Absence>) -> Unit,
) {
    Scaffold(
        topBar = { TopAppBar(title = { Text("Abwesenheit") }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAdd,
                icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                text = { Text("Abwesenheit") },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onPreviousYear) {
                            Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = "Vorheriges Jahr")
                        }
                        Text(
                            state.year.toString(),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                        IconButton(onClick = onNextYear) {
                            Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = "Nächstes Jahr")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    VacationCard(state.year, state.allowance, state.summary, onEditAllowance)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Krankheitstage ${state.year}: ${formatDays(state.sickDays)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    Text("Einträge", style = MaterialTheme.typography.titleMedium)
                    if (state.periods.isEmpty() && !state.loading) {
                        Text(
                            "Keine Abwesenheiten in ${state.year}.",
                            modifier = Modifier.padding(vertical = 12.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            items(state.periods, key = { it.period.absences.first().date.toEpochDay() }) { item ->
                PeriodRow(item, onDelete = { onDelete(item.period.absences) })
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            }
            item { Spacer(Modifier.height(88.dp)) } // keep last row clear of the FAB
        }
    }
}

@Composable
private fun VacationCard(year: Int, allowance: VacationAllowance?, summary: VacationSummary?, onEdit: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Urlaubskonto", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = onEdit) {
                    Icon(painterResource(R.drawable.ic_edit), contentDescription = "Urlaubsanspruch bearbeiten")
                }
            }
            if (allowance == null) {
                Text(
                    "Für $year ist noch kein Urlaubsanspruch festgelegt.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = onEdit) { Text("Anspruch festlegen") }
            }
            if (summary != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Value("Anspruch", formatDays(summary.entitlement))
                    Value("Genommen", formatDays(summary.taken))
                    Value("Geplant", formatDays(summary.planned))
                    val colors = LocalBalanceColors.current
                    Value(
                        "Rest",
                        formatDays(summary.remaining),
                        if (summary.remaining < 0) colors.negative else MaterialTheme.colorScheme.primary,
                    )
                }
                if (allowance != null && allowance.carryOver > 0) {
                    Text(
                        "inkl. ${formatDays(allowance.carryOver)} Tage Resturlaub aus ${year - 1}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun Value(label: String, value: String, color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge, color = color, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun PeriodRow(item: PeriodItem, onDelete: () -> Unit) {
    val period = item.period
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            val half = if (period.fraction < 1.0) "½ " else ""
            Text(half + period.type.label())
            Text(
                if (period.from == period.to) LONG.format(period.from)
                else "${SHORT.format(period.from)} – ${LONG.format(period.to)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(formatDays(item.days) + if (item.days == 1.0) " Tag" else " Tage")
        IconButton(onClick = onDelete) {
            Icon(painterResource(R.drawable.ic_delete), contentDescription = "Löschen")
        }
    }
}

@PreviewLightDark
@Composable
private fun AbsencePreview() {
    fun period(type: AbsenceType, vararg dates: String) =
        AbsencePeriod(type, 1.0, dates.map { Absence(date = LocalDate.parse(it), type = type) })
    ZeiterfassungTheme(dynamicColor = false) {
        AbsenceContent(
            state = AbsenceUiState(
                loading = false,
                year = 2026,
                allowance = VacationAllowance(2026, 30.0, 2.0),
                summary = VacationSummary(2026, 32.0, 12.0, 3.0),
                sickDays = 2.0,
                periods = listOf(
                    PeriodItem(period(AbsenceType.VACATION, "2026-12-28", "2026-12-29", "2026-12-30"), 3.0),
                    PeriodItem(period(AbsenceType.SICK, "2026-03-10", "2026-03-11"), 2.0),
                ),
            ),
            snackbar = SnackbarHostState(),
            onPreviousYear = {}, onNextYear = {}, onAdd = {}, onEditAllowance = {}, onDelete = {},
        )
    }
}
