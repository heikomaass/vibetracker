package de.maass.zeiterfassung.notification

import de.maass.zeiterfassung.data.TimeTrackingRepository
import de.maass.zeiterfassung.domain.WorkEntry
import java.time.Clock
import java.time.Instant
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

    /** Starts at [at] (office arrival); the notification offers to undo it. */
    suspend fun startAutomatically(at: Instant): WorkEntry {
        val entry = repository.startTimer(at)
        notification.show(entry.start, autoStartedEntryId = entry.id)
        return entry
    }

    /** Stops at [at] (left the office) and posts a notice with undo. */
    suspend fun stopAutomatically(at: Instant): WorkEntry? {
        val entry = repository.stopTimer(at) ?: return null
        notification.cancel()
        notification.showAutoStopped(entry)
        return entry
    }

    /** Removes an automatically started entry, if it is still running. */
    suspend fun undoAutoStart(entryId: Long) {
        repository.entry(entryId)?.takeIf { it.end == null }?.let { repository.deleteEntry(it) }
        refreshNotification()
    }

    /** Continues an automatically stopped entry, unless another one is running by now. */
    suspend fun undoAutoStop(entryId: Long) {
        notification.cancelAutoStopped()
        val entry = repository.entry(entryId)
        if (entry != null && repository.runningEntry() == null) repository.saveEntry(entry.copy(end = null))
        refreshNotification()
    }

    /** Re-posts the notification, e.g. after a reboot or when the permission was just granted. */
    suspend fun refreshNotification() {
        val running = repository.runningEntry()
        if (running != null) notification.show(running.start) else notification.cancel()
    }
}
