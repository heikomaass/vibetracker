package de.maass.zeiterfassung.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class NotebookRulesTest {

    private fun unlocked(time: String) = NotebookEvent(at("2026-12-16", time), unlocked = true)
    private fun locked(time: String) = NotebookEvent(at("2026-12-16", time), unlocked = false)

    @Test
    fun normalizeSortsAndDropsRepeats() {
        val events = listOf(locked("12:00"), unlocked("08:00"), locked("12:00:05"), unlocked("12:45"))
        assertEquals(listOf(unlocked("08:00"), locked("12:00"), unlocked("12:45")), normalizeNotebookEvents(events))
    }

    @Test
    fun shortLockIsSwallowed() {
        val events = listOf(unlocked("08:00"), locked("10:00"), unlocked("10:01:30"), locked("12:00"))
        assertEquals(listOf(unlocked("08:00"), locked("12:00")), normalizeNotebookEvents(events))
    }

    @Test
    fun trailingLockIsKept() {
        assertEquals(listOf(locked("10:00")), normalizeNotebookEvents(listOf(locked("10:00")), previousUnlocked = true))
    }

    @Test
    fun repeatOfPreviousStateIsDropped() {
        // already known as unlocked from the last sync
        assertEquals(emptyList<NotebookEvent>(), normalizeNotebookEvents(listOf(unlocked("09:00")), previousUnlocked = true))
    }

    @Test
    fun unlockStartsAtEventTime() {
        assertEquals(NotebookAction.Start(at("2026-12-16", "08:00")), decideNotebook(unlocked("08:00"), null, null, null))
    }

    @Test
    fun unlockNeverBeforeLastEntry() {
        val action = decideNotebook(unlocked("12:40"), null, null, lastEnd = at("2026-12-16", "12:45"))
        assertEquals(NotebookAction.Start(at("2026-12-16", "12:45")), action)
    }

    @Test
    fun unlockWhileRunningIsIgnored() {
        val office = WorkEntry(id = 5, start = at("2026-12-16", "08:00"), end = null)
        assertTrue(decideNotebook(unlocked("08:10"), office, null, null) is NotebookAction.Ignore)
    }

    @Test
    fun lockStopsOnlyOwnEntry() {
        val own = WorkEntry(id = 7, start = at("2026-12-16", "08:00"), end = null)
        assertEquals(NotebookAction.Stop(at("2026-12-16", "12:00")), decideNotebook(locked("12:00"), own, 7, null))

        val manual = WorkEntry(id = 8, start = at("2026-12-16", "08:00"), end = null)
        assertTrue(decideNotebook(locked("12:00"), manual, 7, null) is NotebookAction.Ignore)
        assertTrue(decideNotebook(locked("12:00"), null, 7, null) is NotebookAction.Ignore)
    }

    @Test
    fun stopNeverBeforeStart() {
        val own = WorkEntry(id = 7, start = at("2026-12-16", "12:45"), end = null)
        assertEquals(NotebookAction.Stop(at("2026-12-16", "12:45")), decideNotebook(locked("12:40"), own, 7, null))
    }

    @Test
    fun shortLockAcrossSyncsResumes() {
        val stopped = WorkEntry(id = 7, start = at("2026-12-16", "08:00"), end = at("2026-12-16", "10:00"))
        val resume = decideNotebook(unlocked("10:01"), null, null, lastEnd = stopped.end, stoppedNotebookEntry = stopped)
        assertEquals(NotebookAction.Resume(7), resume)
        // longer break: new entry
        val later = decideNotebook(unlocked("10:30"), null, null, lastEnd = stopped.end, stoppedNotebookEntry = stopped)
        assertEquals(NotebookAction.Start(at("2026-12-16", "10:30")), later)
        // another entry came in between (e.g. manual): new entry
        val other = decideNotebook(unlocked("10:01"), null, null, lastEnd = at("2026-12-16", "10:01"), stoppedNotebookEntry = stopped)
        assertTrue(other is NotebookAction.Start)
    }

    @Test
    fun pollsOnWorkdaysByDay() {
        assertTrue(shouldPollNotebook(LocalTime.of(6, 0), isWorkday = true, notebookEntryRunning = false))
        assertTrue(shouldPollNotebook(LocalTime.of(19, 59), isWorkday = true, notebookEntryRunning = false))
    }

    @Test
    fun noPollAtNight() {
        assertFalse(shouldPollNotebook(LocalTime.of(20, 0), isWorkday = true, notebookEntryRunning = false))
        assertFalse(shouldPollNotebook(LocalTime.of(3, 0), isWorkday = true, notebookEntryRunning = false))
        assertFalse(shouldPollNotebook(LocalTime.of(5, 59), isWorkday = true, notebookEntryRunning = false))
    }

    @Test
    fun noPollOnFreeDays() {
        assertFalse(shouldPollNotebook(LocalTime.of(10, 0), isWorkday = false, notebookEntryRunning = false))
    }

    @Test
    fun runningNotebookEntryKeepsPolling() {
        // working late or on a Saturday: the lock must still end the entry
        assertTrue(shouldPollNotebook(LocalTime.of(23, 30), isWorkday = true, notebookEntryRunning = true))
        assertTrue(shouldPollNotebook(LocalTime.of(14, 0), isWorkday = false, notebookEntryRunning = true))
    }

    @Test
    fun lastStateIsTrustedAfterShortGap() {
        val now = at("2026-12-16", "06:00")
        assertEquals(true, trustedLastUnlocked(true, at("2026-12-15", "20:00"), now))
    }

    @Test
    fun lastStateIsDroppedAfterLongGap() {
        // Friday evening → Monday morning: the lock may have expired on ntfy
        assertNull(trustedLastUnlocked(true, at("2026-12-11", "21:45"), at("2026-12-14", "06:00")))
        assertNull(trustedLastUnlocked(true, null, at("2026-12-14", "06:00")))
    }
}
