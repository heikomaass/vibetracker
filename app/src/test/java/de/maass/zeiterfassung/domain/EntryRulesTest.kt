package de.maass.zeiterfassung.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EntryRulesTest {

    private val morning = entry("2026-03-10", "08:00", "12:00").copy(id = 1)

    @Test
    fun adjacentEntriesDoNotOverlap() {
        val afternoon = entry("2026-03-10", "12:00", "16:00").copy(id = 2)
        assertNull(findOverlap(afternoon, listOf(morning), now = at("2026-03-10", "18:00")))
    }

    @Test
    fun overlappingEntryIsFound() {
        val late = entry("2026-03-10", "11:30", "14:00").copy(id = 2)
        assertEquals(morning, findOverlap(late, listOf(morning), now = at("2026-03-10", "18:00")))
    }

    @Test
    fun entryDoesNotOverlapItself() {
        val edited = morning.copy(end = at("2026-03-10", "12:30"))
        assertNull(findOverlap(edited, listOf(morning), now = at("2026-03-10", "18:00")))
    }

    @Test
    fun runningEntryExtendsToNow() {
        val running = WorkEntry(id = 3, start = at("2026-03-10", "13:00"), end = null)
        val manual = entry("2026-03-10", "14:00", "15:00")
        assertEquals(running, findOverlap(manual, listOf(running), now = at("2026-03-10", "14:30")))
        assertNull(findOverlap(manual, listOf(running), now = at("2026-03-10", "13:30")))
    }

    @Test
    fun countedBalance() {
        val start = day("2026-03-09")
        val today = day("2026-03-11")
        fun dayBalance(date: String, worked: Int) = DayBalance(day(date), 480, worked, 0, null, null)

        assertNull(dayBalance("2026-03-08", 0).countedBalance(today, start)) // before balance start
        assertEquals(-60, dayBalance("2026-03-10", 420).countedBalance(today, start))
        assertEquals(0, dayBalance("2026-03-11", 300).countedBalance(today, start)) // today, deficit ignored
        assertEquals(30, dayBalance("2026-03-11", 510).countedBalance(today, start)) // today, overtime counts
        assertNull(dayBalance("2026-03-12", 0).countedBalance(today, start)) // future
    }
}
