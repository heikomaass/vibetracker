package de.maass.zeiterfassung.domain

import java.time.LocalDate

data class VacationSummary(
    val year: Int,
    val entitlement: Double,
    val taken: Double,
    val planned: Double,
) {
    val remaining: Double get() = entitlement - taken - planned
}

class VacationCalculator(private val calendar: WorkCalendar) {

    /**
     * Vacation is counted in days regardless of the day's hours (a 4 h Thursday is one day).
     * Vacation on a holiday or a day without target does not consume a day.
     */
    fun summary(
        year: Int,
        allowance: VacationAllowance?,
        absences: List<Absence>,
        today: LocalDate,
    ): VacationSummary {
        val counted = absences.filter {
            it.type == AbsenceType.VACATION && it.date.year == year && calendar.isWorkday(it.date)
        }
        val (past, future) = counted.partition { !it.date.isAfter(today) }
        return VacationSummary(
            year = year,
            entitlement = (allowance?.days ?: 0.0) + (allowance?.carryOver ?: 0.0),
            taken = past.sumOf { it.fraction },
            planned = future.sumOf { it.fraction },
        )
    }
}
