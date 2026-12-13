package de.maass.zeiterfassung.location

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import de.maass.zeiterfassung.domain.ARRIVAL_RECHECK_INTERVAL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Wakes the app for [AutoTracker.recheck]. Inexact on purpose (no exact-alarm permission needed);
 * in Doze Android may stretch the interval to several minutes.
 */
@Singleton
class ArrivalRecheckAlarm @Inject constructor(@ApplicationContext private val context: Context) {

    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    private val pendingIntent: PendingIntent
        get() = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, ArrivalRecheckReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun schedule() {
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + ARRIVAL_RECHECK_INTERVAL.toMillis(),
            pendingIntent,
        )
    }

    fun cancel() = alarmManager.cancel(pendingIntent)
}

@AndroidEntryPoint
class ArrivalRecheckReceiver : BroadcastReceiver() {

    @Inject lateinit var tracker: AutoTracker

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                tracker.recheck()
            } finally {
                pending.finish()
            }
        }
    }
}
