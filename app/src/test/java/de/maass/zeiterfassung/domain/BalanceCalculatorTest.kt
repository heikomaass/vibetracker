package de.maass.zeiterfassung.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class BalanceCalculatorTest {

    private fun calculator(vararg schedules: WorkSchedule = arrayOf(PART_TIME)) =
        BalanceCalculator(WorkCalendar(schedules.toList(), HolidayCalendar(FederalState.NW)), ZONE)

    // Mon 2026-03-09 .. Sun 2026-03-15, no holidays in NW.
    private val fullWeek = listOf(
        entry("2026-03-09", "08:00", "16:30", breakMinutes = 30),
        entry("2026-03-10", "08:00", "16:30", breakMinutes = 30),
        entry("2026-03-11", "08:00", "16:30", breakMinutes = 30),
        entry("2026-03-12", "08:00", "12:00"),
        entry("2026-03-13", "08:00", "12:00"),
    )

    @Test
    fun fullWeekWithoutAbsenceIsBalanced() {
        val days = calculator().days(day("2026-03-09"), day("2026-03-15"), fullWeek, emptyList())
        assertEquals(32 * 60, days.sumOf { it.targetMinutes })
        assertEquals(32 * 60, days.sumOf { it.workedMinutes })
        assertEquals(0, days.sumOf { it.balanceMinutes })
    }

    @Test
    fun vacationOnThursdayCreditsFourHours() {
        val entries = fullWeek.filterNot { calculatorEntryDate(it) == day("2026-03-12") }
        val absences = listOf(Absence(date = day("2026-03-12"), type = AbsenceType.VACATION))
        val days = calculator().days(day("2026-03-09"), day("2026-03-15"), entries, absences)

        assertEquals(240, days.single { it.date == day("2026-03-12") }.creditMinutes)
        assertEquals(0, days.sumOf { it.balanceMinutes })
    }

    @Test
    fun vacationOnMondayCreditsEightHours() {
        val absences = listOf(Absence(date = day("2026-03-09"), type = AbsenceType.VACATION))
        val monday = calculator().days(day("2026-03-09"), day("2026-03-09"), emptyList(), absences).single()
        assertEquals(480, monday.creditMinutes)
        assertEquals(0, monday.balanceMinutes)
    }

    @Test
    fun sickOnHolidayGivesNoCredit() {
        // Ostermontag 2026-04-06
        val absences = listOf(Absence(date = day("2026-04-06"), type = AbsenceType.SICK))
        val easterMonday = calculator().days(day("2026-04-06"), day("2026-04-06"), emptyList(), absences).single()
        assertEquals(0, easterMonday.targetMinutes)
        assertEquals(0, easterMonday.creditMinutes)
        assertEquals("Ostermontag", easterMonday.holiday?.name)
    }

    @Test
    fun halfVacationDayOnWednesday() {
        val absences = listOf(Absence(date = day("2026-03-11"), type = AbsenceType.VACATION, fraction = 0.5))
        val entries = listOf(entry("2026-03-11", "08:00", "12:00"))
        val wednesday = calculator().days(day("2026-03-11"), day("2026-03-11"), entries, absences).single()
        assertEquals(240, wednesday.creditMinutes)
        assertEquals(0, wednesday.balanceMinutes)
    }

    @Test
    fun scheduleChangeMidMonth() {
        val fullTime30 = WorkSchedule.of(
            day("2026-03-16"), monday = 360, tuesday = 360, wednesday = 360, thursday = 360, friday = 360,
        )
        val days = calculator(PART_TIME, fullTime30).days(day("2026-03-09"), day("2026-03-22"), emptyList(), emptyList())
        assertEquals((32 + 30) * 60, days.sumOf { it.targetMinutes })
        assertEquals(240, days.single { it.date == day("2026-03-12") }.targetMinutes)
        assertEquals(360, days.single { it.date == day("2026-03-19") }.targetMinutes)
    }

    @Test
    fun noTargetBeforeFirstSchedule() {
        val days = calculator().days(LocalDate.of(2025, 12, 29), LocalDate.of(2025, 12, 31), emptyList(), emptyList())
        assertEquals(0, days.sumOf { it.targetMinutes })
    }

    @Test
    fun entryAcrossMidnightCountsForStartDay() {
        val night = WorkEntry(start = at("2026-03-10", "22:00"), end = at("2026-03-11", "02:00"))
        val days = calculator().days(day("2026-03-10"), day("2026-03-11"), listOf(night), emptyList())
        assertEquals(240, days[0].workedMinutes)
        assertEquals(0, days[1].workedMinutes)
    }

    @Test
    fun secondsAreTruncatedToMinutes() {
        val e = WorkEntry(start = at("2026-03-10", "08:00:45"), end = at("2026-03-10", "12:30:10"))
        assertEquals(270, calculator().workedMinutes(e, at("2026-03-10", "13:00")))
    }

    @Test
    fun runningEntryCountsUntilNow() {
        val running = WorkEntry(start = at("2026-03-10", "08:00"), end = null)
        assertEquals(135, calculator().workedMinutes(running, at("2026-03-10", "10:15:59")))
    }

    @Test
    fun breakLongerThanEntryDoesNotGoNegative() {
        val e = entry("2026-03-10", "08:00", "08:10", breakMinutes = 30)
        assertEquals(0, calculator().workedMinutes(e, at("2026-03-10", "09:00")))
    }

    @Test
    fun totalIncludesInitialBalance() {
        val total = calculator().total(
            day("2026-03-09"), day("2026-03-15"), fullWeek, emptyList(), initialMinutes = 90,
        )
        assertEquals(90, total)
    }

    private fun calculatorEntryDate(e: WorkEntry) = calculator().entryDate(e)

    @Test
    fun currentIgnoresTodaysDeficitButCountsOvertime() {
        val calc = calculator()
        val start = day("2026-03-09")
        val monday = listOf(entry("2026-03-09", "08:00", "15:00")) // 7 h of 8 h
        assertEquals(0, calc.current(start, day("2026-03-09"), monday, emptyList(), now = at("2026-03-09", "15:00")))
        assertEquals(-60, calc.current(start, day("2026-03-10"), monday, emptyList(), now = at("2026-03-10", "07:00")))

        val longMonday = listOf(entry("2026-03-09", "08:00", "17:30")) // 9.5 h
        assertEquals(90, calc.current(start, day("2026-03-09"), longMonday, emptyList(), now = at("2026-03-09", "18:00")))
    }
}
