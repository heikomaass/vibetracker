package de.maass.zeiterfassung.ui.day

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.maass.zeiterfassung.data.TimeTrackingRepository
import de.maass.zeiterfassung.domain.Absence
import de.maass.zeiterfassung.domain.AbsenceType
import de.maass.zeiterfassung.domain.WorkEntry
import de.maass.zeiterfassung.notification.TimerController
import de.maass.zeiterfassung.ui.entry.EntryDraft
import de.maass.zeiterfassung.ui.entry.EntryEditor
import de.maass.zeiterfassung.ui.navigation.Routes
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject

enum class AbsenceOption(val label: String, val type: AbsenceType?, val fraction: Double = 1.0) {
    NONE("Keine", null),
    VACATION("Urlaub", AbsenceType.VACATION),
    HALF_VACATION("½ Urlaub", AbsenceType.VACATION, 0.5),
    SICK("Krank", AbsenceType.SICK),
    OTHER("Sonstiges", AbsenceType.OTHER),
    ;

    companion object {
        fun of(absence: Absence?): AbsenceOption =
            entries.firstOrNull { it.type == absence?.type && it.fraction == (absence?.fraction ?: 1.0) } ?: NONE
    }
}

data class EntryItem(
    val entry: WorkEntry,
    val from: LocalTime,
    val to: LocalTime?,
    val endsNextDay: Boolean,
    val minutes: Int,
)

data class DayUiState(
    val loading: Boolean = true,
    val date: LocalDate = LocalDate.now(),
    val targetMinutes: Int = 0,
    val workedMinutes: Int = 0,
    val creditMinutes: Int = 0,
    val holidayName: String? = null,
    val absenceOption: AbsenceOption = AbsenceOption.NONE,
    val entries: List<EntryItem> = emptyList(),
) {
    val balanceMinutes: Int get() = workedMinutes + creditMinutes - targetMinutes
}

@HiltViewModel
class DayViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: TimeTrackingRepository,
    private val timer: TimerController,
    private val editor: EntryEditor,
    private val clock: Clock,
) : ViewModel() {

    val date: LocalDate = LocalDate.parse(checkNotNull(savedStateHandle.get<String>(Routes.DAY_ARG)))

    private val ticker = flow {
        while (true) {
            emit(clock.instant())
            delay(30_000)
        }
    }

    val state: StateFlow<DayUiState> = combine(repository.data, ticker) { data, now ->
        val zone = clock.zone
        val calc = data.calculator(zone)
        val day = calc.days(date, date, data.entries, data.absences, now).single()
        DayUiState(
            loading = false,
            date = date,
            targetMinutes = day.targetMinutes,
            workedMinutes = day.workedMinutes,
            creditMinutes = day.creditMinutes,
            holidayName = day.holiday?.name,
            absenceOption = AbsenceOption.of(day.absence),
            entries = data.entries.filter { calc.entryDate(it) == date }.map {
                val end = it.end?.atZone(zone)
                EntryItem(
                    entry = it,
                    from = it.start.atZone(zone).toLocalTime(),
                    to = end?.toLocalTime(),
                    endsNextDay = end != null && end.toLocalDate().isAfter(date),
                    minutes = calc.workedMinutes(it, now),
                )
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DayUiState(date = date))

    suspend fun newDraft(): EntryDraft = editor.newDraft(date)

    suspend fun save(draft: EntryDraft): String? = editor.save(date, draft)

    fun delete(entry: WorkEntry) {
        viewModelScope.launch {
            repository.deleteEntry(entry)
            timer.refreshNotification()
        }
    }

    fun restore(entry: WorkEntry) {
        viewModelScope.launch {
            repository.saveEntry(entry)
            timer.refreshNotification()
        }
    }

    fun setAbsence(option: AbsenceOption) {
        viewModelScope.launch { repository.setAbsence(date, option.type, option.fraction) }
    }
}
