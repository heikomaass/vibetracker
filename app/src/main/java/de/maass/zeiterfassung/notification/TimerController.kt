package de.maass.zeiterfassung.notification

import de.maass.zeiterfassung.data.TimeTrackingRepository
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/** Starts/stops the timer and keeps the ongoing notification in sync. */
@Singleton
class TimerController @Inject constructor(
    private val repository: TimeTrackingRepository,
    private val notification: TimerNotification,
    private val clock: Clock,
) {
    suspend fun start() {
        val entry = repository.startTimer(clock.instant())
        notification.show(entry.start)
    }

    suspend fun stop() {
        repository.stopTimer(clock.instant())
        notification.cancel()
    }

    /** Re-posts the notification, e.g. after a reboot or when the permission was just granted. */
    suspend fun refreshNotification() {
        val running = repository.runningEntry()
        if (running != null) notification.show(running.start) else notification.cancel()
    }
}
