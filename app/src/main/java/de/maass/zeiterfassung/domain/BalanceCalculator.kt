package de.maass.zeiterfassung.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

data class DayBalance(
    val date: LocalDate,
    val targetMinutes: Int,
    val workedMinutes: Int,
    /** Minutes credited for vacation/sickness. */
    val creditMinutes: Int,
    val holiday: Holiday?,
    val absence: Absence?,
) {
    val balanceMinutes: Int get() = workedMinutes + creditMinutes - targetMinutes

    /**
     * What this day contributes to the running balance: nothing before [balanceStart] or in
     * the future, only overtime for [today] (see [BalanceCalculator.current]).
     */
    fun countedBalance(today: LocalDate, balanceStart: LocalDate): Int? = when {
        date.isBefore(balanceStart) || date.isAfter(today) -> null
        date == today -> balanceMinutes.coerceAtLeast(0)
        else -> balanceMinutes
    }
}

class BalanceCalculator(
    private val calendar: WorkCalendar,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {

    /** Net minutes of one entry, minute-precise. A running entry counts up to [now]. */
    fun workedMinutes(entry: WorkEntry, now: Instant): Int {
        val start = entry.start.truncatedTo(ChronoUnit.MINUTES)
        val end = (entry.end ?: now).truncatedTo(ChronoUnit.MINUTES)
        val gross = Duration.between(start, end).toMinutes().toInt()
        return (gross - entry.breakMinutes).coerceAtLeast(0)
    }

    /** Entries count towards the day on which they started (also across midnight). */
    fun entryDate(entry: WorkEntry): LocalDate = entry.start.atZone(zone).toLocalDate()

    /**
     * Daily balances for [from]..[to] (inclusive).
     * Absence credit equals the day's target times the absence fraction, so it is 0 on
     * holidays and days without target.
     */
    fun days(
        from: LocalDate,
        to: LocalDate,
        entries: List<WorkEntry>,
        absences: List<Absence>,
        now: Instant = Instant.now(),
    ): List<DayBalance> {
        val workedByDate = entries.groupBy(::entryDate)
            .mapValues { (_, list) -> list.sumOf { workedMinutes(it, now) } }
        val absenceByDate = absences.associateBy { it.date }

        return from.datesUntil(to.plusDays(1)).map { date ->
            val target = calendar.targetMinutes(date)
            val absence = absenceByDate[date]
            DayBalance(
                date = date,
                targetMinutes = target,
                workedMinutes = workedByDate[date] ?: 0,
                creditMinutes = absence?.let { (target * it.fraction).roundToInt() } ?: 0,
                holiday = calendar.holidayOn(date),
                absence = absence,
            )
        }.toList()
    }

    /** Overall balance from [from] through [until], plus a carried-over [initialMinutes]. */
    fun total(
        from: LocalDate,
        until: LocalDate,
        entries: List<WorkEntry>,
        absences: List<Absence>,
        initialMinutes: Int = 0,
        now: Instant = Instant.now(),
    ): Int {
        if (until.isBefore(from)) return initialMinutes
        return initialMinutes + days(from, until, entries, absences, now).sumOf { it.balanceMinutes }
    }

    /**
     * Balance as shown during the day: everything through yesterday, plus today's overtime.
     * Today's deficit only counts once the day is over, so the balance doesn't drop
     * to −8 h every morning.
     */
    fun current(
        from: LocalDate,
        today: LocalDate,
        entries: List<WorkEntry>,
        absences: List<Absence>,
        initialMinutes: Int = 0,
        now: Instant = Instant.now(),
    ): Int {
        val past = total(from, today.minusDays(1), entries, absences, initialMinutes, now)
        if (today.isBefore(from)) return past
        val todayBalance = days(today, today, entries, absences, now).single().balanceMinutes
        return past + todayBalance.coerceAtLeast(0)
    }
}
