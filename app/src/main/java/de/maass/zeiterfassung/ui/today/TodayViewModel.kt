package de.maass.zeiterfassung.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.maass.zeiterfassung.data.TimeTrackingRepository
import de.maass.zeiterfassung.domain.AbsenceType
import de.maass.zeiterfassung.domain.WorkEntry
import de.maass.zeiterfassung.notification.TimerController
import de.maass.zeiterfassung.ui.entry.EntryDraft
import de.maass.zeiterfassung.ui.entry.EntryEditor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject

data class EntryRow(
    val entry: WorkEntry,
    val from: LocalTime,
    val to: LocalTime?,
    val breakMinutes: Int,
    val minutes: Int,
)

data class TodayUiState(
    val loading: Boolean = true,
    val today: LocalDate = LocalDate.now(),
    val runningSince: LocalTime? = null,
    val workedMinutes: Int = 0,
    val targetMinutes: Int = 0,
    val creditMinutes: Int = 0,
    val holidayName: String? = null,
    val absenceType: AbsenceType? = null,
    val weekBalanceMinutes: Int = 0,
    val totalBalanceMinutes: Int = 0,
    val entries: List<EntryRow> = emptyList(),
) {
    val isRunning: Boolean get() = runningSince != null
}

@HiltViewModel
class TodayViewModel @Inject constructor(
    private val repository: TimeTrackingRepository,
    private val timer: TimerController,
    private val editor: EntryEditor,
    private val clock: Clock,
) : ViewModel() {

    private val ticker = flow {
        while (true) {
            emit(clock.instant())
            delay(1_000)
        }
    }

    val state: StateFlow<TodayUiState> = combine(repository.data, ticker) { data, now ->
        val (entries, absences, _, settings) = data
        val zone = clock.zone
        val today = LocalDate.ofInstant(now, zone)
        val calc = data.calculator(zone)
        val day = calc.days(today, today, entries, absences, now).single()
        val weekStart = maxOf(today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), settings.balanceStart)
        val running = data.runningEntry

        TodayUiState(
            loading = false,
            today = today,
            runningSince = running?.start?.atZone(zone)?.toLocalTime(),
            workedMinutes = day.workedMinutes,
            targetMinutes = day.targetMinutes,
            creditMinutes = day.creditMinutes,
            holidayName = day.holiday?.name,
            absenceType = day.absence?.type,
            weekBalanceMinutes = calc.current(weekStart, today, entries, absences, now = now),
            totalBalanceMinutes = calc.current(
                settings.balanceStart, today, entries, absences, settings.initialBalanceMinutes, now,
            ),
            entries = entries.filter { calc.entryDate(it) == today }.map {
                EntryRow(
                    entry = it,
                    from = it.start.atZone(zone).toLocalTime(),
                    to = it.end?.atZone(zone)?.toLocalTime(),
                    breakMinutes = it.breakMinutes,
                    minutes = calc.workedMinutes(it, now),
                )
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUiState())

    fun toggleTimer() {
        viewModelScope.launch {
            if (state.value.isRunning) timer.stop() else timer.start()
        }
    }

    suspend fun newDraft(): EntryDraft = editor.newDraft(state.value.today)

    suspend fun save(draft: EntryDraft): String? = editor.save(state.value.today, draft)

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

    fun onNotificationPermissionResult() {
        viewModelScope.launch { timer.refreshNotification() }
    }
}
