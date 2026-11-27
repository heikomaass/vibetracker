package de.maass.zeiterfassung.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.maass.zeiterfassung.data.ThemeSettings
import de.maass.zeiterfassung.data.TimeTrackingRepository
import de.maass.zeiterfassung.data.UiPreferences
import de.maass.zeiterfassung.data.backup.BackupContent
import de.maass.zeiterfassung.data.backup.DataTransfer
import de.maass.zeiterfassung.data.backup.InvalidBackupException
import de.maass.zeiterfassung.domain.AppSettings
import de.maass.zeiterfassung.domain.FederalState
import de.maass.zeiterfassung.domain.WorkSchedule
import de.maass.zeiterfassung.ui.count
import de.maass.zeiterfassung.ui.theme.ThemeMode
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

data class SettingsUiState(
    val loading: Boolean = true,
    val settings: AppSettings? = null,
    /** Newest first. */
    val schedules: List<WorkSchedule> = emptyList(),
    val theme: ThemeSettings = ThemeSettings(),
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: TimeTrackingRepository,
    private val uiPreferences: UiPreferences,
    private val dataTransfer: DataTransfer,
    private val clock: Clock,
) : ViewModel() {

    private val messageChannel = Channel<String>(Channel.BUFFERED)

    /** One-off feedback for the snackbar. */
    val messages = messageChannel.receiveAsFlow()

    private val pendingRestoreState = MutableStateFlow<BackupContent?>(null)

    /** A backup that was read and is waiting for confirmation. */
    val pendingRestore: StateFlow<BackupContent?> = pendingRestoreState.asStateFlow()

    val state: StateFlow<SettingsUiState> = combine(
        repository.settings,
        repository.schedules,
        uiPreferences.theme,
    ) { settings, schedules, theme ->
        SettingsUiState(
            loading = false,
            settings = settings,
            schedules = schedules.sortedByDescending { it.validFrom },
            theme = theme,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun setFederalState(state: FederalState) = updateSettings { it.copy(federalState = state) }
    fun setBalanceStart(date: LocalDate) = updateSettings { it.copy(balanceStart = date) }
    fun setInitialBalance(minutes: Int) = updateSettings { it.copy(initialBalanceMinutes = minutes) }

    private fun updateSettings(change: (AppSettings) -> AppSettings) {
        viewModelScope.launch { repository.saveSettings(change(repository.settings.first())) }
    }

    fun saveSchedule(original: WorkSchedule?, schedule: WorkSchedule) {
        viewModelScope.launch { repository.saveSchedule(original, schedule) }
    }

    fun deleteSchedule(schedule: WorkSchedule) {
        viewModelScope.launch { repository.deleteSchedule(schedule) }
    }

    /** Today's date for suggested file names. */
    fun today(): LocalDate = LocalDate.now(clock)

    fun exportCsv(uri: Uri) = transfer("Export fehlgeschlagen") {
        val days = dataTransfer.exportCsv(uri)
        "CSV mit $days Tagen exportiert"
    }

    fun exportBackup(uri: Uri) = transfer("Backup fehlgeschlagen") {
        val content = dataTransfer.exportBackup(uri)
        "Backup gespeichert (${count(content.entries.size, "Eintrag", "Einträge")}, " +
            "${count(content.absences.size, "Abwesenheitstag", "Abwesenheitstage")})"
    }

    fun readBackup(uri: Uri) = transfer("Backup konnte nicht gelesen werden") {
        pendingRestoreState.value = dataTransfer.readBackup(uri)
        null
    }

    fun confirmRestore() {
        val content = pendingRestoreState.value ?: return
        pendingRestoreState.value = null
        transfer("Wiederherstellen fehlgeschlagen") {
            dataTransfer.restore(content)
            "Backup wiederhergestellt"
        }
    }

    fun cancelRestore() {
        pendingRestoreState.value = null
    }

    private fun transfer(errorPrefix: String, action: suspend () -> String?) {
        viewModelScope.launch {
            val message = try {
                action()
            } catch (e: InvalidBackupException) {
                e.message
            } catch (e: Exception) {
                "$errorPrefix: ${e.message ?: e.javaClass.simpleName}"
            }
            message?.let { messageChannel.send(it) }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { uiPreferences.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { uiPreferences.setDynamicColor(enabled) }
    }
}
