package de.maass.zeiterfassung.location

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import de.maass.zeiterfassung.notification.TimerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Geofences don't survive a reboot or app update; register again and restore the timer notification. */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {

    @Inject lateinit var geofence: OfficeGeofence
    @Inject lateinit var dayChangeAlarm: DayChangeAlarm
    @Inject lateinit var timer: TimerController

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                geofence.sync()
                dayChangeAlarm.schedule()
                timer.refreshNotification()
            } finally {
                pending.finish()
            }
        }
    }
}
