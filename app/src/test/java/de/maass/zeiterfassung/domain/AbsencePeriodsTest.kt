package de.maass.zeiterfassung.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class AbsencePeriodsTest {

    private val calendar = WorkCalendar(listOf(PART_TIME), HolidayCalendar(FederalState.HE))

    private fun absences(type: AbsenceType, vararg dates: String, fraction: Double = 1.0) =
        dates.map { Absence(date = day(it), type = type, fraction = fraction) }

    @Test
    fun weekendAndHolidaysDoNotSplitAPeriod() {
        // Thu 2026-04-02, (Karfreitag, weekend, Ostermontag), Tue 2026-04-07, Wed 2026-04-08
        val vacation = absences(AbsenceType.VACATION, "2026-04-02", "2026-04-07", "2026-04-08")
        val periods = groupAbsences(vacation, calendar)
        assertEquals(1, periods.size)
        assertEquals(day("2026-04-02"), periods.single().from)
        assertEquals(day("2026-04-08"), periods.single().to)
        assertEquals(3.0, periods.single().countedDays(calendar), 0.0)
    }

    @Test
    fun missingWorkdaySplitsPeriods() {
        val vacation = absences(AbsenceType.VACATION, "2026-03-09", "2026-03-11")
        assertEquals(2, groupAbsences(vacation, calendar).size)
    }

    @Test
    fun differentTypesOrFractionsSplitPeriods() {
        val mixed = absences(AbsenceType.VACATION, "2026-03-09") +
            absences(AbsenceType.SICK, "2026-03-10") +
            absences(AbsenceType.SICK, "2026-03-11", fraction = 0.5)
        val periods = groupAbsences(mixed.shuffled(), calendar)
        assertEquals(listOf(AbsenceType.VACATION, AbsenceType.SICK, AbsenceType.SICK), periods.map { it.type })
        assertEquals(0.5, periods.last().countedDays(calendar), 0.0)
    }
}
