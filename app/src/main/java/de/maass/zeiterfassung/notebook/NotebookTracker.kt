package de.maass.zeiterfassung.notebook

import de.maass.zeiterfassung.data.NotebookPreferences
import de.maass.zeiterfassung.data.OfficePreferences
import de.maass.zeiterfassung.data.TimeTrackingRepository
import de.maass.zeiterfassung.domain.NotebookAction
import de.maass.zeiterfassung.domain.decideNotebook
import de.maass.zeiterfassung.domain.normalizeNotebookEvents
import de.maass.zeiterfassung.domain.shouldPollNotebook
import de.maass.zeiterfassung.domain.trustedLastUnlocked
import de.maass.zeiterfassung.notification.TimerController
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Turns the notebook's lock/unlock messages (sent by tools/notebook-watch via ntfy) into timer
 * starts and stops. Runs every 15 minutes ([NotebookSyncWorker], only on workdays by day, see
 * [shouldPollNotebook]) and when the app is opened; the times come from the notebook, so a late
 * sync still records the right minutes.
 */
@Singleton
class NotebookTracker @Inject constructor(
    private val preferences: NotebookPreferences,
    private val log: OfficePreferences,
    private val client: NtfyClient,
    private val repository: TimeTrackingRepository,
    private val timer: TimerController,
    private val clock: Clock,
) {
    private val mutex = Mutex()

    /** For the background worker: skips the fetch at night and on free days (battery). */
    suspend fun syncInBackground(): Boolean {
        val settings = preferences.current()
        if (!settings.enabled) return true
        val notebookEntryRunning = settings.notebookEntryId != null &&
            repository.runningEntry()?.id == settings.notebookEntryId
        val poll = shouldPollNotebook(
            now = LocalTime.now(clock),
            isWorkday = repository.isOfficeDay(LocalDate.now(clock)),
            notebookEntryRunning = notebookEntryRunning,
        )
        return if (poll) sync() else true
    }

    /** Returns false if fetching failed (the worker then retries). */
    suspend fun sync(): Boolean = mutex.withLock {
        val settings = preferences.current()
        val topic = settings.topic
        if (!settings.enabled || topic == null || !isValidTopic(topic)) return true
        val now = clock.instant()

        val messages = try {
            client.poll(settings.server, topic, settings.since ?: sinceTimestamp(now))
        } catch (e: Exception) {
            val reason = e.message ?: e.javaClass.simpleName
            preferences.saveError(reason, now)
            log.log(now, "$PREFIX Abruf fehlgeschlagen ($reason)", replaceIfNewestStartsWith = "$PREFIX Abruf fehlgeschlagen")
            return false
        }
        if (messages.isEmpty()) {
            preferences.saveSync(null, settings.notebookEntryId, settings.stoppedEntryId, null, null, now)
            return true
        }

        val parsed = messages.associateWith { parseNotebookBody(it.body) }
        val unknown = parsed.filterValues { it == null }.keys.count { it.time > (settings.since?.toLongOrNull() ?: 0) + 60 }
        if (unknown > 0) log.log(now, "$PREFIX $unknown unbekannte Nachricht(en) übersprungen")
        // The overlapping poll returns messages again: only events newer than the last processed one count.
        val events = parsed.values.filterNotNull().filter { settings.lastEventTime == null || it.time > settings.lastEventTime }
        if (events.isEmpty()) {
            preferences.saveSync(nextSince(messages, settings.since), settings.notebookEntryId, settings.stoppedEntryId, null, null, now)
            return true
        }

        var notebookEntryId = settings.notebookEntryId
        var stoppedEntryId = settings.stoppedEntryId
        // After a long pause (weekend) lock events may have expired on the server: don't drop the next unlock as a repeat.
        val previousUnlocked = trustedLastUnlocked(settings.lastUnlocked, settings.lastSync, now)
        for (event in normalizeNotebookEvents(events, previousUnlocked)) {
            val label = if (event.unlocked) "entsperrt" else "gesperrt"
            val stopped = stoppedEntryId?.let { repository.entry(it) }
            when (val action = decideNotebook(event, repository.runningEntry(), notebookEntryId, repository.lastEnd(), stopped)) {
                is NotebookAction.Start -> {
                    val entry = timer.startAutomatically(action.at)
                    notebookEntryId = entry.id
                    stoppedEntryId = null
                    log.log(now, "$PREFIX $label um ${time(event.time)} → Erfassung ab ${time(entry.start)} gestartet")
                }
                is NotebookAction.Stop -> {
                    val entry = timer.stopAutomatically(action.at)
                    stoppedEntryId = entry?.id
                    notebookEntryId = null
                    log.log(now, "$PREFIX $label um ${time(event.time)} → Erfassung um ${entry?.end?.let(::time)} beendet")
                }
                is NotebookAction.Resume -> {
                    timer.undoAutoStop(action.entryId)
                    notebookEntryId = action.entryId
                    stoppedEntryId = null
                    log.log(now, "$PREFIX $label um ${time(event.time)} → kurze Sperre, Erfassung läuft weiter")
                }
                is NotebookAction.Ignore -> log.log(now, "$PREFIX $label um ${time(event.time)} ignoriert: ${action.reason}")
            }
        }

        val last = events.maxByOrNull { it.time }
        preferences.saveSync(nextSince(messages, settings.since), notebookEntryId, stoppedEntryId, last?.unlocked, last?.time, now)
        true
    }

    private fun time(instant: Instant) = TIME.format(instant.atZone(clock.zone))

    private companion object {
        const val PREFIX = "Notebook:"
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}
