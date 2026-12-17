package de.maass.zeiterfassung.location

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Wakes the app once per night to register or pause the office geofence for the new day
 * (workday vs. weekend, holiday or vacation). Not exact: anything before the morning is fine,
 * so no exact-alarm permission is needed.
 */
@Singleton
class DayChangeAlarm @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clock: Clock,
) {
    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    fun schedule() {
        val next = LocalDate.now(clock).plusDays(1).atTime(0, 5).atZone(clock.zone).toInstant()
        val pendingIntent = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, DayChangeReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        alarmManager.setWindow(AlarmManager.RTC_WAKEUP, next.toEpochMilli(), WINDOW.toMillis(), pendingIntent)
    }

    private companion object {
        val WINDOW: Duration = Duration.ofHours(3)
    }
}

@AndroidEntryPoint
class DayChangeReceiver : BroadcastReceiver() {

    @Inject lateinit var geofence: OfficeGeofence
    @Inject lateinit var alarm: DayChangeAlarm

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                geofence.sync()
                alarm.schedule()
            } finally {
                pending.finish()
            }
        }
    }
}
