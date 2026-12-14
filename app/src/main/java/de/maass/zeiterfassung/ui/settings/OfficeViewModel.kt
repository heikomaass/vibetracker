package de.maass.zeiterfassung.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.maass.zeiterfassung.data.OfficeLogEntry
import de.maass.zeiterfassung.data.OfficePreferences
import de.maass.zeiterfassung.data.OfficeSettings
import de.maass.zeiterfassung.location.GeofenceStatus
import de.maass.zeiterfassung.location.LocationAccess
import de.maass.zeiterfassung.location.OfficeGeofence
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import javax.inject.Inject
import kotlin.math.roundToInt

data class OfficeUiState(
    val settings: OfficeSettings = OfficeSettings(),
    val log: List<OfficeLogEntry> = emptyList(),
    val hasFineLocation: Boolean = false,
    val hasBackgroundLocation: Boolean = false,
    val status: GeofenceStatus? = null,
    val measuring: Boolean = false,
    /** Result of the last "Hier ist mein Büro". */
    val measureResult: String? = null,
)

private data class Transient(
    val hasFine: Boolean,
    val hasBackground: Boolean,
    val status: GeofenceStatus?,
    val measuring: Boolean = false,
    val measureResult: String? = null,
)

@HiltViewModel
class OfficeViewModel @Inject constructor(
    private val preferences: OfficePreferences,
    private val locationAccess: LocationAccess,
    private val geofence: OfficeGeofence,
    private val clock: Clock,
) : ViewModel() {

    private val transient = MutableStateFlow(
        Transient(locationAccess.hasFineLocation(), locationAccess.hasBackgroundLocation(), status = null),
    )

    val state: StateFlow<OfficeUiState> = combine(preferences.settings, preferences.log, transient) { settings, log, t ->
        OfficeUiState(settings, log, t.hasFine, t.hasBackground, t.status, t.measuring, t.measureResult)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OfficeUiState())

    /** Re-checks permissions (e.g. back from system settings) and re-registers the geofence. */
    fun refresh() {
        transient.update { it.copy(hasFine = locationAccess.hasFineLocation(), hasBackground = locationAccess.hasBackgroundLocation()) }
        sync()
    }

    fun setOfficeHere() {
        if (transient.value.measuring) return
        transient.update { it.copy(measuring = true, measureResult = null) }
        viewModelScope.launch {
            val fix = locationAccess.bestLocation()
            val result = if (fix == null) {
                "Keine Position gefunden. Ist der Standort eingeschaltet? Am Fenster klappt es oft besser."
            } else {
                val accuracy = fix.accuracy.roundToInt()
                preferences.setLocation(fix.latitude, fix.longitude, accuracy)
                preferences.log(clock.instant(), "Büro-Standort festgelegt (Genauigkeit $accuracy m)")
                sync()
                if (accuracy > 30) "Gespeichert, aber ungenau (±$accuracy m). Am besten in Fensternähe noch einmal versuchen."
                else "Gespeichert (±$accuracy m)."
            }
            transient.update { it.copy(measuring = false, measureResult = result) }
        }
    }

    fun setRadius(meters: Int) {
        viewModelScope.launch {
            preferences.setRadius(meters)
            sync()
        }
    }

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setEnabled(enabled)
            preferences.log(clock.instant(), if (enabled) "Automatische Erfassung eingeschaltet" else "Automatische Erfassung ausgeschaltet")
            sync()
        }
    }

    fun clearLog() {
        viewModelScope.launch { preferences.clearLog() }
    }

    private fun sync() {
        viewModelScope.launch {
            val status = geofence.sync()
            transient.update { it.copy(status = status) }
        }
    }
}
