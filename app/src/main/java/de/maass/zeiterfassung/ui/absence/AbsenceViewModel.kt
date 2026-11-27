package de.maass.zeiterfassung.ui.absence

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.maass.zeiterfassung.data.TimeTrackingRepository
import de.maass.zeiterfassung.domain.Absence
import de.maass.zeiterfassung.domain.AbsencePeriod
import de.maass.zeiterfassung.domain.AbsenceType
import de.maass.zeiterfassung.domain.VacationAllowance
import de.maass.zeiterfassung.domain.VacationCalculator
import de.maass.zeiterfassung.domain.VacationSummary
import de.maass.zeiterfassung.domain.countedDays
import de.maass.zeiterfassung.domain.groupAbsences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

data class PeriodItem(val period: AbsencePeriod, val days: Double)

data class AbsenceUiState(
    val loading: Boolean = true,
    val year: Int = LocalDate.now().year,
    val allowance: VacationAllowance? = null,
    val summary: VacationSummary? = null,
    val sickDays: Double = 0.0,
    val periods: List<PeriodItem> = emptyList(),
)

@HiltViewModel
class AbsenceViewModel @Inject constructor(
    private val repository: TimeTrackingRepository,
    private val clock: Clock,
) : ViewModel() {

    private val year = MutableStateFlow(LocalDate.now(clock).year)

    val state: StateFlow<AbsenceUiState> = combine(
        repository.data,
        repository.vacationAllowances,
        year,
    ) { data, allowances, year ->
        val calendar = data.workCalendar()
        val allowance = allowances.firstOrNull { it.year == year }
        val inYear = data.absences.filter { it.date.year == year }
        val periods = groupAbsences(inYear, calendar).map { PeriodItem(it, it.countedDays(calendar)) }
        AbsenceUiState(
            loading = false,
            year = year,
            allowance = allowance,
            summary = VacationCalculator(calendar).summary(year, allowance, data.absences, LocalDate.now(clock)),
            sickDays = periods.filter { it.period.type == AbsenceType.SICK }.sumOf { it.days },
            periods = periods.sortedByDescending { it.period.from },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AbsenceUiState())

    fun previousYear() = year.update { it - 1 }
    fun nextYear() = year.update { it + 1 }

    /** Workdays in the range, i.e. the days that will actually be stored. */
    suspend fun workdaysBetween(from: LocalDate, to: LocalDate): List<LocalDate> =
        repository.data.first().workCalendar().workdaysBetween(from, to)

    fun addAbsence(from: LocalDate, to: LocalDate, type: AbsenceType, fraction: Double) {
        viewModelScope.launch {
            repository.addAbsences(workdaysBetween(from, to), type, fraction)
        }
    }

    fun delete(absences: List<Absence>) {
        viewModelScope.launch { repository.deleteAbsences(absences) }
    }

    fun restore(absences: List<Absence>) {
        viewModelScope.launch { repository.restoreAbsences(absences) }
    }

    fun saveAllowance(days: Double, carryOver: Double) {
        viewModelScope.launch { repository.saveVacationAllowance(VacationAllowance(year.value, days, carryOver)) }
    }
}
