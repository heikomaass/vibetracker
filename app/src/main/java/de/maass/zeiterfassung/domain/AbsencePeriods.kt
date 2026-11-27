package de.maass.zeiterfassung.domain

import java.time.LocalDate

/** Consecutive absence days of the same kind, e.g. a two-week vacation. */
data class AbsencePeriod(
    val type: AbsenceType,
    val fraction: Double,
    val absences: List<Absence>,
) {
    val from: LocalDate get() = absences.first().date
    val to: LocalDate get() = absences.last().date
}

/**
 * Groups absences into periods. Two absences belong together when they have the same type and
 * fraction and there is no workday between them (weekends and holidays don't break a period).
 */
fun groupAbsences(absences: List<Absence>, calendar: WorkCalendar): List<AbsencePeriod> {
    val periods = mutableListOf<MutableList<Absence>>()
    for (absence in absences.sortedBy { it.date }) {
        val current = periods.lastOrNull()
        val previous = current?.last()
        val continues = previous != null &&
            previous.type == absence.type &&
            previous.fraction == absence.fraction &&
            previous.date.plusDays(1).datesUntil(absence.date).noneMatch(calendar::isWorkday)
        if (continues) current.add(absence) else periods.add(mutableListOf(absence))
    }
    return periods.map { AbsencePeriod(it.first().type, it.first().fraction, it) }
}

/** Days this period counts as (fractions summed, only days with a target). */
fun AbsencePeriod.countedDays(calendar: WorkCalendar): Double =
    absences.filter { calendar.isWorkday(it.date) }.sumOf { it.fraction }
