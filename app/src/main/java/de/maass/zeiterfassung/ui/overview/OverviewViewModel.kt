package de.maass.zeiterfassung.ui.overview

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.maass.zeiterfassung.data.TimeTrackingRepository
import de.maass.zeiterfassung.domain.AbsenceType
import de.maass.zeiterfassung.domain.DayBalance
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import javax.inject.Inject

enum class PeriodMode { WEEK, MONTH }

data class DayRow(
    val date: LocalDate,
    val workedMinutes: Int,
    val targetMinutes: Int,
    val creditMinutes: Int,
    /** Null when the day doesn't count (future or before the balance start). */
    val balanceMinutes: Int?,
    val label: String?,
    val isToday: Boolean,
)

data class OverviewUiState(
    val loading: Boolean = true,
    val mode: PeriodMode = PeriodMode.WEEK,
    val title: String = "",
    val subtitle: String = "",
    val days: List<DayRow> = emptyList(),
    val workedMinutes: Int = 0,
    val targetMinutes: Int = 0,
    val creditMinutes: Int = 0,
    val balanceMinutes: Int = 0,
)

private data class Period(val mode: PeriodMode, val anchor: LocalDate) {
    val start: LocalDate = when (mode) {
        PeriodMode.WEEK -> anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        PeriodMode.MONTH -> anchor.withDayOfMonth(1)
    }
    val end: LocalDate = when (mode) {
        PeriodMode.WEEK -> start.plusDays(6)
        PeriodMode.MONTH -> anchor.with(TemporalAdjusters.lastDayOfMonth())
    }

    fun shift(direction: Long) = copy(
        anchor = when (mode) {
            PeriodMode.WEEK -> anchor.plusWeeks(direction)
            PeriodMode.MONTH -> anchor.plusMonths(direction)
        },
    )
}

private val MONTH_TITLE = DateTimeFormatter.ofPattern("LLLL yyyy", Locale.GERMAN)
private val SHORT_DATE = DateTimeFormatter.ofPattern("dd.MM.")
private val FULL_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy")

fun dayLabel(day: DayBalance): String? {
    val absence = day.absence?.let {
        val half = if (it.fraction < 1.0) "½ " else ""
        when (it.type) {
            AbsenceType.VACATION -> "${half}Urlaub"
            AbsenceType.SICK -> "${half}Krank"
            AbsenceType.OTHER -> "${half}Abwesend"
        }
    }
    return listOfNotNull(day.holiday?.name, absence).joinToString(" · ").ifEmpty { null }
}

@HiltViewModel
class OverviewViewModel @Inject constructor(
    repository: TimeTrackingRepository,
    private val clock: Clock,
) : ViewModel() {

    private val period = MutableStateFlow(Period(PeriodMode.WEEK, LocalDate.now(clock)))

    private val ticker = flow {
        while (true) {
            emit(clock.instant())
            delay(30_000)
        }
    }

    val state: StateFlow<OverviewUiState> = combine(repository.data, period, ticker) { data, period, now ->
        val zone = clock.zone
        val today = LocalDate.ofInstant(now, zone)
        val balanceStart = data.settings.balanceStart
        val days = data.calculator(zone).days(period.start, period.end, data.entries, data.absences, now)
        val rows = days.map {
            DayRow(
                date = it.date,
                workedMinutes = it.workedMinutes,
                targetMinutes = it.targetMinutes,
                creditMinutes = it.creditMinutes,
                balanceMinutes = it.countedBalance(today, balanceStart),
                label = dayLabel(it),
                isToday = it.date == today,
            )
        }
        OverviewUiState(
            loading = false,
            mode = period.mode,
            title = when (period.mode) {
                PeriodMode.WEEK -> "KW ${period.start.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}"
                PeriodMode.MONTH -> MONTH_TITLE.format(period.start)
            },
            subtitle = "${SHORT_DATE.format(period.start)} – ${FULL_DATE.format(period.end)}",
            days = rows,
            workedMinutes = rows.sumOf { it.workedMinutes },
            targetMinutes = rows.sumOf { it.targetMinutes },
            creditMinutes = rows.sumOf { it.creditMinutes },
            balanceMinutes = rows.sumOf { it.balanceMinutes ?: 0 },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OverviewUiState())

    fun setMode(mode: PeriodMode) = period.update { it.copy(mode = mode) }
    fun previous() = period.update { it.shift(-1) }
    fun next() = period.update { it.shift(1) }
    fun goToToday() = period.update { it.copy(anchor = LocalDate.now(clock)) }
}
