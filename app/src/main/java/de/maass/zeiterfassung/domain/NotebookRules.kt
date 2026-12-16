package de.maass.zeiterfassung.domain

import java.time.Duration
import java.time.Instant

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
