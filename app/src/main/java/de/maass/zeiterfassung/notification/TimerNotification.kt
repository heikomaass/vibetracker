package de.maass.zeiterfassung.notification

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import de.maass.zeiterfassung.MainActivity
import de.maass.zeiterfassung.R
import de.maass.zeiterfassung.domain.WorkEntry
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Ongoing notification while the timer runs. The system renders the elapsed time
 * (chronometer), so no foreground service is needed.
 */
@Singleton
class TimerNotification @Inject constructor(@ApplicationContext private val context: Context) {

    private val manager = NotificationManagerCompat.from(context)

    fun createChannel() {
        val channel = NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
            .setName("Laufende Zeiterfassung")
            .setShowBadge(false)
            .build()
        manager.createNotificationChannel(channel)
        val auto = NotificationChannelCompat.Builder(AUTO_CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
            .setName("Automatische Erfassung")
            .setDescription("Hinweise, wenn die Erfassung beim Verlassen des Büros beendet wurde")
            .build()
        manager.createNotificationChannel(auto)
    }

    /** [autoStartedEntryId]: set when started by office arrival; adds an undo action. */
    fun show(start: Instant, autoStartedEntryId: Long? = null) {
        if (!canPost()) return
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getBroadcast(
            context, 1,
            Intent(context, StopTimerReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val since = TIME.format(start.atZone(ZoneId.systemDefault()))
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle("Arbeitszeit läuft")
            .setContentText(
                if (autoStartedEntryId != null) "Seit $since Uhr – automatisch gestartet (im Büro angekommen)"
                else "Seit $since Uhr",
            )
            .setWhen(start.toEpochMilli())
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setContentIntent(open)
            .addAction(0, "Stopp", stop)
            .apply {
                if (autoStartedEntryId != null) {
                    addAction(0, "Rückgängig", AutoUndoReceiver.intent(context, AutoUndoReceiver.ACTION_UNDO_START, autoStartedEntryId))
                }
            }
            .setRequestPromotedOngoing(true)
            .build()
        @Suppress("MissingPermission") // checked in canPost()
        manager.notify(NOTIFICATION_ID, notification)
    }

    fun cancel() = manager.cancel(NOTIFICATION_ID)

    /** Notice after the timer was stopped because the office was left. */
    fun showAutoStopped(entry: WorkEntry) {
        if (!canPost() || entry.end == null) return
        val end = TIME.format(entry.end.atZone(ZoneId.systemDefault()))
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, AUTO_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle("Erfassung um $end Uhr beendet")
            .setContentText("Büro verlassen")
            .setContentIntent(open)
            .setAutoCancel(true)
            .setTimeoutAfter(AUTO_STOP_NOTICE_TIMEOUT_MILLIS)
            .addAction(0, "Rückgängig", AutoUndoReceiver.intent(context, AutoUndoReceiver.ACTION_UNDO_STOP, entry.id))
            .build()
        @Suppress("MissingPermission") // checked in canPost()
        manager.notify(AUTO_STOP_NOTIFICATION_ID, notification)
    }

    fun cancelAutoStopped() = manager.cancel(AUTO_STOP_NOTIFICATION_ID)

    private fun canPost(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    companion object {
        private const val CHANNEL_ID = "timer"
        private const val AUTO_CHANNEL_ID = "auto"
        private const val NOTIFICATION_ID = 1
        private const val AUTO_STOP_NOTIFICATION_ID = 2
        private const val AUTO_STOP_NOTICE_TIMEOUT_MILLIS = 3 * 60 * 60 * 1000L
        private val TIME = DateTimeFormatter.ofPattern("HH:mm")
    }
}
