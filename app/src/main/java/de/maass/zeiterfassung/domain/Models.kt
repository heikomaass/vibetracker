package de.maass.zeiterfassung.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate

/** A block of working time. [end] is null while the timer is running. */
data class WorkEntry(
    val id: Long = 0,
    val start: Instant,
    val end: Instant?,
    val breakMinutes: Int = 0,
    val note: String? = null,
)

enum class AbsenceType { VACATION, SICK, OTHER }

data class Absence(
    val id: Long = 0,
    val date: LocalDate,
    val type: AbsenceType,
    /** 1.0 for a full day, 0.5 for a half day. */
    val fraction: Double = 1.0,
) {
    init {
        require(fraction == 1.0 || fraction == 0.5) { "fraction must be 1.0 or 0.5, was $fraction" }
    }
}

/** Target minutes per weekday, valid from [validFrom] until the next schedule starts. */
data class WorkSchedule(
    val validFrom: LocalDate,
    val targetMinutes: Map<DayOfWeek, Int>,
) {
    fun minutesFor(day: DayOfWeek): Int = targetMinutes[day] ?: 0

    val weeklyMinutes: Int get() = DayOfWeek.entries.sumOf(::minutesFor)

    companion object {
        fun of(
            validFrom: LocalDate,
            monday: Int, tuesday: Int, wednesday: Int, thursday: Int, friday: Int,
            saturday: Int = 0, sunday: Int = 0,
        ) = WorkSchedule(
            validFrom,
            mapOf(
                DayOfWeek.MONDAY to monday,
                DayOfWeek.TUESDAY to tuesday,
                DayOfWeek.WEDNESDAY to wednesday,
                DayOfWeek.THURSDAY to thursday,
                DayOfWeek.FRIDAY to friday,
                DayOfWeek.SATURDAY to saturday,
                DayOfWeek.SUNDAY to sunday,
            ),
        )
    }
}

data class VacationAllowance(
    val year: Int,
    val days: Double,
    val carryOver: Double = 0.0,
)

data class AppSettings(
    val federalState: FederalState,
    /** First day that counts towards the overall balance. */
    val balanceStart: LocalDate,
    /** Balance carried over from before [balanceStart], e.g. from another app. */
    val initialBalanceMinutes: Int = 0,
)
