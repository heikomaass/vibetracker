package de.maass.zeiterfassung.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class VacationCalculatorTest {

    private val calendar = WorkCalendar(listOf(PART_TIME), HolidayCalendar(FederalState.NW))
    private val calculator = VacationCalculator(calendar)
    private val allowance = VacationAllowance(year = 2026, days = 30.0, carryOver = 2.0)

    private fun vacation(date: String, fraction: Double = 1.0) =
        Absence(date = day(date), type = AbsenceType.VACATION, fraction = fraction)

    @Test
    fun thursdayCountsAsOneDay() {
        val summary = calculator.summary(2026, allowance, listOf(vacation("2026-03-12")), today = day("2026-06-01"))
        assertEquals(1.0, summary.taken, 0.0)
        assertEquals(31.0, summary.remaining, 0.0)
    }

    @Test
    fun halfDayAndPlannedDays() {
        val absences = listOf(
            vacation("2026-03-11", fraction = 0.5),
            vacation("2026-08-03"),
            vacation("2026-08-04"),
        )
        val summary = calculator.summary(2026, allowance, absences, today = day("2026-06-01"))
        assertEquals(0.5, summary.taken, 0.0)
        assertEquals(2.0, summary.planned, 0.0)
        assertEquals(29.5, summary.remaining, 0.0)
    }

    @Test
    fun holidaysWeekendsAndSickDaysDoNotConsumeVacation() {
        val absences = listOf(
            vacation("2026-04-06"), // Ostermontag
            vacation("2026-03-14"), // Saturday
            Absence(date = day("2026-03-10"), type = AbsenceType.SICK),
            vacation("2025-12-29"), // other year
        )
        val summary = calculator.summary(2026, allowance, absences, today = day("2026-12-31"))
        assertEquals(0.0, summary.taken, 0.0)
        assertEquals(32.0, summary.remaining, 0.0)
    }

    @Test
    fun vacationRangeSkipsWeekendsAndHolidays() {
        // Thu 2026-04-02 .. Tue 2026-04-07 contains Karfreitag, weekend, Ostermontag.
        val days = calendar.workdaysBetween(day("2026-04-02"), day("2026-04-07"))
        assertEquals(listOf(day("2026-04-02"), day("2026-04-07")), days)
    }
}
