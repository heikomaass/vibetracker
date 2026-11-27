package de.maass.zeiterfassung.ui.overview

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.maass.zeiterfassung.R
import de.maass.zeiterfassung.ui.formatBalance
import de.maass.zeiterfassung.ui.formatDuration
import de.maass.zeiterfassung.ui.theme.LocalBalanceColors
import de.maass.zeiterfassung.ui.theme.ZeiterfassungTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ROW_DATE = DateTimeFormatter.ofPattern("EE dd.MM.", Locale.GERMAN)

@Composable
fun OverviewScreen(onOpenDay: (LocalDate) -> Unit, viewModel: OverviewViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    OverviewContent(
        state = state,
        onModeChange = viewModel::setMode,
        onPrevious = viewModel::previous,
        onNext = viewModel::next,
        onToday = viewModel::goToToday,
        onOpenDay = onOpenDay,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverviewContent(
    state: OverviewUiState,
    onModeChange: (PeriodMode) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Übersicht") },
                actions = { TextButton(onClick = onToday) { Text("Heute") } },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        PeriodMode.entries.forEachIndexed { index, mode ->
                            SegmentedButton(
                                selected = state.mode == mode,
                                onClick = { onModeChange(mode) },
                                shape = SegmentedButtonDefaults.itemShape(index, PeriodMode.entries.size),
                            ) { Text(if (mode == PeriodMode.WEEK) "Woche" else "Monat") }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onPrevious) {
                            Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = "Zurück")
                        }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(state.title, style = MaterialTheme.typography.titleLarge)
                            Text(
                                state.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = onNext) {
                            Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = "Weiter")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    SummaryCard(state)
                    Spacer(Modifier.height(16.dp))
                    HeaderRow()
                }
            }
            items(state.days, key = { it.date.toEpochDay() }) { day ->
                DayRowItem(day, onClick = { onOpenDay(day.date) })
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

@Composable
private fun SummaryCard(state: OverviewUiState) {
    Card(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SummaryValue("Ist", formatDuration(state.workedMinutes))
            SummaryValue("Gutschrift", formatDuration(state.creditMinutes))
            SummaryValue("Soll", formatDuration(state.targetMinutes))
            SummaryValue("Saldo", formatBalance(state.balanceMinutes), balanceColor(state.balanceMinutes))
        }
    }
}

@Composable
private fun SummaryValue(label: String, value: String, color: Color = Color.Unspecified) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, color = color)
    }
}

@Composable
private fun balanceColor(minutes: Int?): Color {
    val colors = LocalBalanceColors.current
    return when {
        minutes == null || minutes == 0 -> Color.Unspecified
        minutes > 0 -> colors.positive
        else -> colors.negative
    }
}

private val COLUMN_WIDTH = 64.dp

@Composable
private fun HeaderRow() {
    val style = MaterialTheme.typography.labelMedium
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text("Tag", Modifier.weight(1f), style = style, color = color)
        Text("Ist", Modifier.width(COLUMN_WIDTH), style = style, color = color)
        Text("Soll", Modifier.width(COLUMN_WIDTH), style = style, color = color)
        Text("Saldo", Modifier.width(COLUMN_WIDTH), style = style, color = color)
    }
}

@Composable
private fun DayRowItem(day: DayRow, onClick: () -> Unit) {
    val muted = day.targetMinutes == 0 && day.workedMinutes == 0
    val textColor = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified
    val weight = if (day.isToday) FontWeight.Bold else null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(ROW_DATE.format(day.date), color = textColor, fontWeight = weight)
            day.label?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Text(
            if (day.workedMinutes + day.creditMinutes > 0) formatDuration(day.workedMinutes + day.creditMinutes) else "–",
            Modifier.width(COLUMN_WIDTH),
            color = textColor,
        )
        Text(
            if (day.targetMinutes > 0) formatDuration(day.targetMinutes) else "–",
            Modifier.width(COLUMN_WIDTH),
            color = textColor,
        )
        Text(
            day.balanceMinutes?.takeIf { !muted }?.let(::formatBalance) ?: "",
            Modifier.width(COLUMN_WIDTH),
            color = balanceColor(day.balanceMinutes),
        )
    }
}

@PreviewLightDark
@Composable
private fun OverviewPreview() {
    val monday = LocalDate.of(2026, 11, 16)
    ZeiterfassungTheme(dynamicColor = false) {
        OverviewContent(
            state = OverviewUiState(
                loading = false,
                title = "KW 47",
                subtitle = "16.11. – 22.11.2026",
                days = (0L..6L).map { i ->
                    val target = listOf(480, 480, 480, 240, 240, 0, 0)[i.toInt()]
                    DayRow(
                        date = monday.plusDays(i),
                        workedMinutes = if (i < 3) target + 15 else 0,
                        targetMinutes = target,
                        creditMinutes = 0,
                        balanceMinutes = if (i < 3) 15 else null,
                        label = if (i == 1L) "Urlaub" else null,
                        isToday = i == 3L,
                    )
                },
                workedMinutes = 1485,
                targetMinutes = 1920,
                balanceMinutes = 45,
            ),
            onModeChange = {}, onPrevious = {}, onNext = {}, onToday = {}, onOpenDay = {},
        )
    }
}
