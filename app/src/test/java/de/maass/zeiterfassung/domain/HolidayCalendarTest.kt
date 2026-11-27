package de.maass.zeiterfassung.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HolidayCalendarTest {

    @Test
    fun easterSunday() {
        mapOf(
            2000 to "2000-04-23",
            2019 to "2019-04-21",
            2024 to "2024-03-31",
            2025 to "2025-04-20",
            2026 to "2026-04-05",
            2027 to "2027-03-28",
        ).forEach { (year, expected) ->
            assertEquals("Easter $year", day(expected), HolidayCalendar.easterSunday(year))
        }
    }

    @Test
    fun movableHolidays2026() {
        val nw = HolidayCalendar(FederalState.NW)
        assertEquals("Karfreitag", nw.holidayOn(day("2026-04-03"))?.name)
        assertEquals("Ostermontag", nw.holidayOn(day("2026-04-06"))?.name)
        assertEquals("Christi Himmelfahrt", nw.holidayOn(day("2026-05-14"))?.name)
        assertEquals("Pfingstmontag", nw.holidayOn(day("2026-05-25"))?.name)
        assertEquals("Fronleichnam", nw.holidayOn(day("2026-06-04"))?.name)
    }

    @Test
    fun holidayCountPerState2026() {
        assertEquals(11, HolidayCalendar(FederalState.NW).holidaysIn(2026).size)
        assertEquals(12, HolidayCalendar(FederalState.BY).holidaysIn(2026).size)
        assertEquals(11, HolidayCalendar(FederalState.SN).holidaysIn(2026).size)
        assertEquals(10, HolidayCalendar(FederalState.BE).holidaysIn(2026).size)
        assertEquals(10, HolidayCalendar(FederalState.HH).holidaysIn(2026).size)
    }

    @Test
    fun hessen2026() {
        val he = HolidayCalendar(FederalState.HE)
        assertEquals(
            listOf(
                "2026-01-01", "2026-04-03", "2026-04-06", "2026-05-01", "2026-05-14",
                "2026-05-25", "2026-06-04", "2026-10-03", "2026-12-25", "2026-12-26",
            ).map(::day),
            he.holidaysIn(2026).map { it.date },
        )
        assertFalse(he.isHoliday(day("2026-10-31"))) // no Reformationstag
        assertFalse(he.isHoliday(day("2026-11-01"))) // no Allerheiligen
    }

    @Test
    fun stateSpecificHolidays() {
        assertTrue(HolidayCalendar(FederalState.SN).isHoliday(day("2026-11-18"))) // Buß- und Bettag
        assertTrue(HolidayCalendar(FederalState.SN).isHoliday(day("2025-11-19")))
        assertFalse(HolidayCalendar(FederalState.NW).isHoliday(day("2026-11-18")))

        assertTrue(HolidayCalendar(FederalState.BE).isHoliday(day("2026-03-08"))) // Frauentag
        assertFalse(HolidayCalendar(FederalState.BE).isHoliday(day("2018-03-08")))
        assertTrue(HolidayCalendar(FederalState.MV).isHoliday(day("2023-03-08")))
        assertFalse(HolidayCalendar(FederalState.MV).isHoliday(day("2022-03-08")))

        assertTrue(HolidayCalendar(FederalState.NI).isHoliday(day("2026-10-31"))) // Reformationstag
        assertFalse(HolidayCalendar(FederalState.NI).isHoliday(day("2016-10-31")))
        assertTrue(HolidayCalendar(FederalState.NW).isHoliday(day("2017-10-31"))) // nationwide 2017
        assertFalse(HolidayCalendar(FederalState.NW).isHoliday(day("2026-10-31")))

        assertTrue(HolidayCalendar(FederalState.TH).isHoliday(day("2026-09-20"))) // Weltkindertag
        assertTrue(HolidayCalendar(FederalState.SL).isHoliday(day("2026-08-15"))) // Mariä Himmelfahrt
        assertFalse(HolidayCalendar(FederalState.BY).isHoliday(day("2026-08-15"))) // only parts of BY
        assertTrue(HolidayCalendar(FederalState.BW).isHoliday(day("2026-01-06")))
        assertFalse(HolidayCalendar(FederalState.HE).isHoliday(day("2026-01-06")))
    }
}
