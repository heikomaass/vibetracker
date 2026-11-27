package de.maass.zeiterfassung.domain

import java.time.Instant
import java.time.ZoneId

/** Everything needed for balance calculations, as one consistent snapshot. */
data class TrackingData(
    val entries: List<WorkEntry>,
    val absences: List<Absence>,
    val schedules: List<WorkSchedule>,
    val settings: AppSettings,
) {
    fun workCalendar() = WorkCalendar(schedules, HolidayCalendar(settings.federalState))

    fun calculator(zone: ZoneId) = BalanceCalculator(workCalendar(), zone)

    val runningEntry: WorkEntry? get() = entries.lastOrNull { it.end == null }
}

/** Returns the first entry in [others] whose time span overlaps [candidate]. Running entries extend to [now]. */
fun findOverlap(candidate: WorkEntry, others: List<WorkEntry>, now: Instant): WorkEntry? {
    val start = candidate.start
    val end = candidate.end ?: now
    return others.firstOrNull { other ->
        other.id != candidate.id && other.start < end && start < (other.end ?: now)
    }
}
