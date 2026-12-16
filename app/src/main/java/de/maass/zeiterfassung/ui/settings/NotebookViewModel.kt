package de.maass.zeiterfassung.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import de.maass.zeiterfassung.data.NotebookPreferences
import de.maass.zeiterfassung.data.NotebookSettings
import de.maass.zeiterfassung.data.OfficePreferences
import de.maass.zeiterfassung.notebook.NotebookSyncWorker
import de.maass.zeiterfassung.notebook.NotebookTracker
import de.maass.zeiterfassung.notebook.randomTopic
import de.maass.zeiterfassung.notebook.sinceTimestamp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import javax.inject.Inject

data class NotebookUiState(
    val settings: NotebookSettings = NotebookSettings(),
    val syncing: Boolean = false,
)

@HiltViewModel
class NotebookViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: NotebookPreferences,
    private val tracker: NotebookTracker,
    private val log: OfficePreferences,
    private val clock: Clock,
) : ViewModel() {

    private val syncing = MutableStateFlow(false)

    val state: StateFlow<NotebookUiState> = combine(preferences.settings, syncing, ::NotebookUiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NotebookUiState())

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val now = clock.instant()
            val settings = preferences.current()
            if (enabled && settings.topic == null) {
                preferences.setConnection(settings.server, randomTopic(), sinceTimestamp(now))
            }
            // Only what happens from now on: no replay of events from while it was switched off.
            preferences.setEnabled(enabled, since = if (enabled) sinceTimestamp(now) else null)
            log.log(now, if (enabled) "Notebook: Erfassung eingeschaltet" else "Notebook: Erfassung ausgeschaltet")
            NotebookSyncWorker.schedule(context, enabled)
        }
    }

    /** A new topic: the old one stops working, notebook-watch must be installed again with the new one. */
    fun newTopic() {
        viewModelScope.launch {
            val settings = preferences.current()
            preferences.setConnection(settings.server, randomTopic(), sinceTimestamp(clock.instant()))
        }
    }

    fun setServer(server: String) {
        viewModelScope.launch {
            val settings = preferences.current()
            preferences.setConnection(server.trim().trimEnd('/'), settings.topic ?: randomTopic(), sinceTimestamp(clock.instant()))
        }
    }

    fun syncNow() {
        if (syncing.value) return
        syncing.value = true
        viewModelScope.launch {
            try {
                tracker.sync()
            } finally {
                syncing.value = false
            }
        }
    }
}
