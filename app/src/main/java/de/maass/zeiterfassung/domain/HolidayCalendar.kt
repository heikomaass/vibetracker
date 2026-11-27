package de.maass.zeiterfassung.domain

import java.time.LocalDate
import java.time.Month
import java.time.temporal.TemporalAdjusters

enum class FederalState(val displayName: String) {
    BW("Baden-Württemberg"),
    BY("Bayern"),
    BE("Berlin"),
    BB("Brandenburg"),
    HB("Bremen"),
    HH("Hamburg"),
    HE("Hessen"),
    MV("Mecklenburg-Vorpommern"),
    NI("Niedersachsen"),
    NW("Nordrhein-Westfalen"),
    RP("Rheinland-Pfalz"),
    SL("Saarland"),
    SN("Sachsen"),
    ST("Sachsen-Anhalt"),
    SH("Schleswig-Holstein"),
    TH("Thüringen"),
}

data class Holiday(val date: LocalDate, val name: String)

/**
 * Statewide public holidays in Germany, computed offline.
 * Holidays that only apply to parts of a state (e.g. Mariä Himmelfahrt in parts of
 * Bavaria, Augsburger Friedensfest) are not included.
 */
class HolidayCalendar(private val state: FederalState) {

    private val cache = mutableMapOf<Int, Map<LocalDate, Holiday>>()

    fun holidaysIn(year: Int): List<Holiday> = byDate(year).values.sortedBy { it.date }

    fun holidayOn(date: LocalDate): Holiday? = byDate(date.year)[date]

    fun isHoliday(date: LocalDate): Boolean = holidayOn(date) != null

    private fun byDate(year: Int): Map<LocalDate, Holiday> =
        cache.getOrPut(year) { compute(year).associateBy { it.date } }

    private fun compute(year: Int): List<Holiday> {
        val easter = easterSunday(year)
        val s = state
        return buildList {
            add(Holiday(LocalDate.of(year, 1, 1), "Neujahr"))
            if (s in setOf(FederalState.BW, FederalState.BY, FederalState.ST)) {
                add(Holiday(LocalDate.of(year, 1, 6), "Heilige Drei Könige"))
            }
            if ((s == FederalState.BE && year >= 2019) || (s == FederalState.MV && year >= 2023)) {
                add(Holiday(LocalDate.of(year, 3, 8), "Internationaler Frauentag"))
            }
            add(Holiday(easter.minusDays(2), "Karfreitag"))
            add(Holiday(easter.plusDays(1), "Ostermontag"))
            add(Holiday(LocalDate.of(year, 5, 1), "Tag der Arbeit"))
            if (s == FederalState.BE && (year == 2020 || year == 2025)) {
                add(Holiday(LocalDate.of(year, 5, 8), "Tag der Befreiung"))
            }
            add(Holiday(easter.plusDays(39), "Christi Himmelfahrt"))
            add(Holiday(easter.plusDays(50), "Pfingstmontag"))
            if (s in FRONLEICHNAM_STATES) {
                add(Holiday(easter.plusDays(60), "Fronleichnam"))
            }
            if (s == FederalState.SL) {
                add(Holiday(LocalDate.of(year, 8, 15), "Mariä Himmelfahrt"))
            }
            if (s == FederalState.TH && year >= 2019) {
                add(Holiday(LocalDate.of(year, 9, 20), "Weltkindertag"))
            }
            add(Holiday(LocalDate.of(year, 10, 3), "Tag der Deutschen Einheit"))
            if (hasReformationDay(year)) {
                add(Holiday(LocalDate.of(year, 10, 31), "Reformationstag"))
            }
            if (s in ALLERHEILIGEN_STATES) {
                add(Holiday(LocalDate.of(year, 11, 1), "Allerheiligen"))
            }
            if (s == FederalState.SN) {
                // Wednesday before 23 November.
                val bussUndBettag = LocalDate.of(year, Month.NOVEMBER, 22)
                    .with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.WEDNESDAY))
                add(Holiday(bussUndBettag, "Buß- und Bettag"))
            }
            add(Holiday(LocalDate.of(year, 12, 25), "1. Weihnachtstag"))
            add(Holiday(LocalDate.of(year, 12, 26), "2. Weihnachtstag"))
        }
    }

    private fun hasReformationDay(year: Int): Boolean = when {
        year == 2017 -> true // 500th anniversary, nationwide
        state in REFORMATION_STATES_SINCE_1990 -> true
        state in REFORMATION_STATES_SINCE_2018 -> year >= 2018
        else -> false
    }

    companion object {
        private val FRONLEICHNAM_STATES = setOf(
            FederalState.BW, FederalState.BY, FederalState.HE,
            FederalState.NW, FederalState.RP, FederalState.SL,
        )
        private val ALLERHEILIGEN_STATES = setOf(
            FederalState.BW, FederalState.BY, FederalState.NW, FederalState.RP, FederalState.SL,
        )
        private val REFORMATION_STATES_SINCE_1990 = setOf(
            FederalState.BB, FederalState.MV, FederalState.SN, FederalState.ST, FederalState.TH,
        )
        private val REFORMATION_STATES_SINCE_2018 = setOf(
            FederalState.HB, FederalState.HH, FederalState.NI, FederalState.SH,
        )

        /** Anonymous Gregorian algorithm (Meeus/Jones/Butcher). */
        fun easterSunday(year: Int): LocalDate {
            val a = year % 19
            val b = year / 100
            val c = year % 100
            val d = b / 4
            val e = b % 4
            val f = (b + 8) / 25
            val g = (b - f + 1) / 3
            val h = (19 * a + b - d - g + 15) % 30
            val i = c / 4
            val k = c % 4
            val l = (32 + 2 * e + 2 * i - h - k) % 7
            val m = (a + 11 * h + 22 * l) / 451
            val month = (h + l - 7 * m + 114) / 31
            val day = (h + l - 7 * m + 114) % 31 + 1
            return LocalDate.of(year, month, day)
        }
    }
}
