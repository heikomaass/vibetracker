package de.maass.zeiterfassung.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import de.maass.zeiterfassung.domain.OfficeLocation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

data class OfficeSettings(
    val enabled: Boolean = false,
    val location: OfficeLocation? = null,
    /** Accuracy of the fix the office was set with, for display. */
    val setupAccuracyMeters: Int? = null,
)

data class OfficeLogEntry(val time: Instant, val message: String)

private val Context.officeDataStore by preferencesDataStore(name = "office_preferences")

/**
 * Office location for automatic tracking plus a short event log for calibrating the radius.
 * Kept out of Room and the backup on purpose: positions are device-specific.
 */
@Singleton
class OfficePreferences @Inject constructor(@ApplicationContext context: Context) {

    private val store = context.officeDataStore

    val settings: Flow<OfficeSettings> = store.data.map { prefs ->
        val lat = prefs[LATITUDE]
        val lon = prefs[LONGITUDE]
        OfficeSettings(
            enabled = prefs[ENABLED] ?: false,
            location = if (lat != null && lon != null) OfficeLocation(lat, lon, prefs[RADIUS] ?: DEFAULT_RADIUS) else null,
            setupAccuracyMeters = prefs[SETUP_ACCURACY],
        )
    }

    val log: Flow<List<OfficeLogEntry>> = store.data.map { prefs -> decodeLog(prefs[LOG]) }

    suspend fun current(): OfficeSettings = settings.first()

    suspend fun setLocation(latitude: Double, longitude: Double, accuracyMeters: Int) {
        store.edit {
            it[LATITUDE] = latitude
            it[LONGITUDE] = longitude
            it[SETUP_ACCURACY] = accuracyMeters
        }
    }

    suspend fun setRadius(meters: Int) {
        store.edit { it[RADIUS] = meters }
    }

    /** Until when rejected arrivals are re-checked periodically; null = not watching. */
    suspend fun arrivalWatchUntil(): Instant? = store.data.first()[ARRIVAL_WATCH_UNTIL]?.let(Instant::ofEpochMilli)

    /** When the re-check last found us still outside. */
    suspend fun lastOutsideCheck(): Instant? = store.data.first()[LAST_OUTSIDE_CHECK]?.let(Instant::ofEpochMilli)

    /** First of a run of inside checks, waiting for confirmation. */
    suspend fun firstInsideCheck(): Instant? = store.data.first()[FIRST_INSIDE_CHECK]?.let(Instant::ofEpochMilli)

    suspend fun setArrivalWatch(until: Instant?, lastOutsideCheck: Instant?, firstInsideCheck: Instant? = null) {
        store.edit {
            it.putOrRemove(ARRIVAL_WATCH_UNTIL, until)
            it.putOrRemove(LAST_OUTSIDE_CHECK, lastOutsideCheck)
            it.putOrRemove(FIRST_INSIDE_CHECK, firstInsideCheck)
        }
    }

    private fun MutablePreferences.putOrRemove(key: Preferences.Key<Long>, value: Instant?) {
        if (value == null) remove(key) else this[key] = value.toEpochMilli()
    }

    /** Day the geofence was last registered or removed for. */
    suspend fun fenceDay(): LocalDate? = store.data.first()[FENCE_DAY]?.let(LocalDate::parse)

    suspend fun setFenceDay(day: LocalDate) {
        store.edit { it[FENCE_DAY] = day.toString() }
    }

    suspend fun setEnabled(enabled: Boolean) {
        store.edit { it[ENABLED] = enabled }
    }

    /**
     * Adds to the log, keeping the newest [MAX_LOG] entries. With [replaceIfNewestStartsWith], a
     * repeated message replaces the newest entry instead of piling up.
     */
    suspend fun log(time: Instant, message: String, replaceIfNewestStartsWith: String? = null) {
        store.edit { prefs ->
            val old = decodeLog(prefs[LOG])
            val keep = if (replaceIfNewestStartsWith != null && old.firstOrNull()?.message?.startsWith(replaceIfNewestStartsWith) == true) {
                old.drop(1)
            } else {
                old
            }
            val entries = (listOf(OfficeLogEntry(time, message)) + keep).take(MAX_LOG)
            prefs[LOG] = json.encodeToString(ListSerializer(LogDto.serializer()), entries.map { LogDto(it.time.toEpochMilli(), it.message) })
        }
    }

    suspend fun clearLog() {
        store.edit { it.remove(LOG) }
    }

    private fun decodeLog(text: String?): List<OfficeLogEntry> = text?.let {
        runCatching { json.decodeFromString(ListSerializer(LogDto.serializer()), it) }.getOrNull()
    }.orEmpty().map { OfficeLogEntry(Instant.ofEpochMilli(it.time), it.message) }

    @Serializable
    private data class LogDto(val time: Long, val message: String)

    companion object {
        const val DEFAULT_RADIUS = 50
        private const val MAX_LOG = 50
        private val json = Json { ignoreUnknownKeys = true }
        private val ENABLED = booleanPreferencesKey("enabled")
        private val LATITUDE = doublePreferencesKey("latitude")
        private val LONGITUDE = doublePreferencesKey("longitude")
        private val RADIUS = intPreferencesKey("radius")
        private val SETUP_ACCURACY = intPreferencesKey("setup_accuracy")
        private val LOG = stringPreferencesKey("log")
        private val ARRIVAL_WATCH_UNTIL = longPreferencesKey("arrival_watch_until")
        private val LAST_OUTSIDE_CHECK = longPreferencesKey("last_outside_check")
        private val FIRST_INSIDE_CHECK = longPreferencesKey("first_inside_check")
        private val FENCE_DAY = stringPreferencesKey("fence_day")
    }
}
