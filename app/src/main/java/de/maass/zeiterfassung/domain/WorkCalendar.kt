package de.maass.zeiterfassung.domain

import java.time.LocalDate

/** Combines the versioned work schedules with public holidays to answer "how much must I work on this day?". */
class WorkCalendar(
    schedules: List<WorkSchedule>,
    private val holidays: HolidayCalendar,
) {
    private val schedules = schedules.sortedBy { it.validFrom }

    fun scheduleFor(date: LocalDate): WorkSchedule? = schedules.lastOrNull { !it.validFrom.isAfter(date) }

    fun holidayOn(date: LocalDate): Holiday? = holidays.holidayOn(date)

    /** Target minutes for [date]: 0 on public holidays and before the first schedule. */
    fun targetMinutes(date: LocalDate): Int {
        if (holidays.isHoliday(date)) return 0
        return scheduleFor(date)?.minutesFor(date.dayOfWeek) ?: 0
    }

    fun isWorkday(date: LocalDate): Boolean = targetMinutes(date) > 0

    /** Workdays in [from]..[to] (inclusive), e.g. to expand a vacation range into single days. */
    fun workdaysBetween(from: LocalDate, to: LocalDate): List<LocalDate> =
        from.datesUntil(to.plusDays(1)).filter(::isWorkday).toList()
}
