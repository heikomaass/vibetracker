package de.maass.zeiterfassung.location

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import dagger.hilt.android.qualifiers.ApplicationContext
import de.maass.zeiterfassung.data.OfficePreferences
import de.maass.zeiterfassung.data.TimeTrackingRepository
import de.maass.zeiterfassung.domain.ARRIVAL_DWELL
import kotlinx.coroutines.tasks.await
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

enum class GeofenceStatus {
    DISABLED, MISSING_PERMISSION, ACTIVE, FAILED,

    /** Not registered today: weekend, public holiday or full-day absence. */
    PAUSED,
}

/** Registers the office geofence with Play Services; events arrive in [GeofenceReceiver]. */
@Singleton
class OfficeGeofence @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: OfficePreferences,
    private val repository: TimeTrackingRepository,
    private val locationAccess: LocationAccess,
    private val clock: Clock,
) {
    private val client = LocationServices.getGeofencingClient(context)

    // Geofence intents must be mutable: Play Services adds the event to them.
    private val pendingIntent: PendingIntent by lazy {
        PendingIntent.getBroadcast(
            context, 0,
            Intent(context, GeofenceReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
    }

    /**
     * (Re-)registers or removes the geofence to match the settings. Safe to call often: the fence
     * is removed and added again, which resets its inside/outside state without firing an event.
     * On days without office (weekend, holiday, full-day absence) the fence is removed.
     */
    @Suppress("MissingPermission") // checked below
    suspend fun sync(): GeofenceStatus {
        val settings = preferences.current()
        val office = settings.location
        val today = LocalDate.now(clock)
        preferences.setFenceDay(today)
        if (!settings.enabled || office == null) {
            runCatching { client.removeGeofences(pendingIntent).await() }
            return GeofenceStatus.DISABLED
        }
        if (!repository.isOfficeDay(today)) {
            runCatching { client.removeGeofences(pendingIntent).await() }
            return GeofenceStatus.PAUSED
        }
        if (!locationAccess.hasFineLocation() || !locationAccess.hasBackgroundLocation()) {
            return GeofenceStatus.MISSING_PERMISSION
        }
        val fence = Geofence.Builder()
            .setRequestId(FENCE_ID)
            .setCircularRegion(office.latitude, office.longitude, office.radiusMeters.toFloat())
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_DWELL or Geofence.GEOFENCE_TRANSITION_EXIT)
            .setLoiteringDelay(ARRIVAL_DWELL.toMillis().toInt())
            .build()
        // No initial trigger: registering while in the office must not start the timer by itself.
        val request = GeofencingRequest.Builder()
            .setInitialTrigger(0)
            .addGeofence(fence)
            .build()
        return try {
            runCatching { client.removeGeofences(pendingIntent).await() }
            client.addGeofences(request, pendingIntent).await()
            GeofenceStatus.ACTIVE
        } catch (e: Exception) {
            preferences.log(clock.instant(), "Geofence konnte nicht registriert werden: ${e.message}")
            GeofenceStatus.FAILED
        }
    }

    /**
     * [sync] only if it hasn't run today. For process starts: those happen for every broadcast, and
     * re-registering each time would reset Play's dwell timer.
     */
    suspend fun syncIfNewDay() {
        if (preferences.fenceDay() != LocalDate.now(clock)) sync()
    }

    private companion object {
        const val FENCE_ID = "office"
    }
}
