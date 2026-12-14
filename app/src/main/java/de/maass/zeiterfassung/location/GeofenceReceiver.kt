package de.maass.zeiterfassung.location

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofenceStatusCodes
import com.google.android.gms.location.GeofencingEvent
import dagger.hilt.android.AndroidEntryPoint
import de.maass.zeiterfassung.data.OfficePreferences
import de.maass.zeiterfassung.domain.OfficeTransition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Instant
import javax.inject.Inject

/** Receives office geofence transitions from Play Services. */
@AndroidEntryPoint
class GeofenceReceiver : BroadcastReceiver() {

    @Inject lateinit var tracker: AutoTracker
    @Inject lateinit var preferences: OfficePreferences
    @Inject lateinit var clock: Clock

    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (event.hasError()) {
                    val reason = GeofenceStatusCodes.getStatusCodeString(event.errorCode)
                    preferences.log(clock.instant(), "Geofence-Fehler: $reason (Standort ausgeschaltet?)")
                    return@launch
                }
                val transition = when (event.geofenceTransition) {
                    Geofence.GEOFENCE_TRANSITION_DWELL -> OfficeTransition.ARRIVED
                    Geofence.GEOFENCE_TRANSITION_EXIT -> OfficeTransition.LEFT
                    else -> return@launch
                }
                val time = event.triggeringLocation?.time?.let(Instant::ofEpochMilli) ?: clock.instant()
                tracker.handle(transition, time)
            } finally {
                pending.finish()
            }
        }
    }
}
