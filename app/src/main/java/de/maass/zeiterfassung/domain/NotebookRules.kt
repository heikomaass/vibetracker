package de.maass.zeiterfassung.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalTime

/** The work notebook was unlocked ([unlocked] = true) or locked/put to sleep at [time]. */
data class NotebookEvent(val time: Instant, val unlocked: Boolean)

/** A lock shorter than this (e.g. a quick coffee) doesn't split the entry. */
val MIN_LOCK_GAP: Duration = Duration.ofMinutes(2)

/**
 * Sorts events, drops repeats of the same state (lock and sleep both report "locked") and removes
 * short locks: a lock followed by an unlock within [MIN_LOCK_GAP] is dropped together with that
 * unlock. A lock at the end is kept, since we don't know yet how long it lasts.
 */
fun normalizeNotebookEvents(events: List<NotebookEvent>, previousUnlocked: Boolean? = null): List<NotebookEvent> {
    val result = mutableListOf<NotebookEvent>()
    var state = previousUnlocked
    for (event in events.sortedBy { it.time }) {
        if (event.unlocked == state) continue
        val last = result.lastOrNull()
        if (event.unlocked && last != null && !last.unlocked && Duration.between(last.time, event.time) < MIN_LOCK_GAP) {
            result.removeAt(result.lastIndex) // short lock: as if it never happened
        } else {
            result += event
        }
        state = event.unlocked
    }
    return result
}

sealed interface NotebookAction {
    data class Start(val at: Instant) : NotebookAction
    data class Stop(val at: Instant) : NotebookAction

    /** Continue the notebook entry [entryId] that was stopped by a short lock seen in an earlier sync. */
    data class Resume(val entryId: Long) : NotebookAction
    data class Ignore(val reason: String) : NotebookAction
}

/**
 * - Unlocked and nothing running: start at the unlock time, never before the last entry ended.
 *   If the last entry is the notebook's own and ended less than [MIN_LOCK_GAP] ago, continue it
 *   instead (short lock split across two syncs).
 * - Locked: stop only an entry the notebook started itself ([notebookEntryId]); manual or office
 *   entries are left alone.
 */
fun decideNotebook(
    event: NotebookEvent,
    running: WorkEntry?,
    notebookEntryId: Long?,
    lastEnd: Instant?,
    stoppedNotebookEntry: WorkEntry? = null,
): NotebookAction =
    if (event.unlocked) {
        val stoppedEnd = stoppedNotebookEntry?.end
        when {
            running != null -> NotebookAction.Ignore("Erfassung läuft bereits")
            stoppedEnd != null && stoppedEnd == lastEnd && Duration.between(stoppedEnd, event.time) < MIN_LOCK_GAP ->
                NotebookAction.Resume(stoppedNotebookEntry.id)
            lastEnd != null && event.time < lastEnd -> NotebookAction.Start(lastEnd)
            else -> NotebookAction.Start(event.time)
        }
    } else {
        when {
            running == null -> NotebookAction.Ignore("keine laufende Erfassung")
            running.id != notebookEntryId -> NotebookAction.Ignore("Erfassung wurde nicht vom Notebook gestartet")
            else -> NotebookAction.Stop(maxOf(event.time, running.start))
        }
    }

/** Background polling window on workdays (battery): no fetches at night. */
val NOTEBOOK_POLL_FROM: LocalTime = LocalTime.of(6, 0)
val NOTEBOOK_POLL_UNTIL: LocalTime = LocalTime.of(20, 0)

/**
 * How long ntfy.sh keeps messages. After a longer gap between fetches, events may be missing, so the
 * last known lock state is no longer trusted.
 */
val NTFY_RETENTION: Duration = Duration.ofHours(12)

/**
 * Whether the background worker should fetch now. Only on workdays ([isWorkday]: target > 0, no
 * full-day absence) between [NOTEBOOK_POLL_FROM] and [NOTEBOOK_POLL_UNTIL]. While an entry started
 * by the notebook is running, it always fetches, so the lock that ends it isn't missed (working late,
 * Friday evening). Events at night are fetched in the morning: they stay on the server long enough,
 * and the entries get the times from the notebook anyway.
 */
fun shouldPollNotebook(now: LocalTime, isWorkday: Boolean, notebookEntryRunning: Boolean): Boolean =
    notebookEntryRunning || (isWorkday && now >= NOTEBOOK_POLL_FROM && now < NOTEBOOK_POLL_UNTIL)

/** The last known lock state, or null if the previous fetch is too long ago to rely on it. */
fun trustedLastUnlocked(lastUnlocked: Boolean?, lastSync: Instant?, now: Instant): Boolean? =
    lastUnlocked?.takeIf { lastSync != null && Duration.between(lastSync, now) < NTFY_RETENTION }
