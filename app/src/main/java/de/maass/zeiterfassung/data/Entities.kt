package de.maass.zeiterfassung.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import de.maass.zeiterfassung.domain.Absence
import de.maass.zeiterfassung.domain.AbsenceType
import de.maass.zeiterfassung.domain.AppSettings
import de.maass.zeiterfassung.domain.FederalState
import de.maass.zeiterfassung.domain.VacationAllowance
import de.maass.zeiterfassung.domain.WorkEntry
import de.maass.zeiterfassung.domain.WorkSchedule
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate

@Entity(tableName = "work_entry", indices = [Index("started_at")])
data class WorkEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "started_at") val startedAt: Instant,
    @ColumnInfo(name = "ended_at") val endedAt: Instant?,
    @ColumnInfo(name = "break_minutes") val breakMinutes: Int = 0,
    val note: String? = null,
) {
    fun toDomain() = WorkEntry(id, startedAt, endedAt, breakMinutes, note)

    companion object {
        fun from(e: WorkEntry) = WorkEntryEntity(e.id, e.start, e.end, e.breakMinutes, e.note)
    }
}

@Entity(tableName = "absence", indices = [Index("date", unique = true)])
data class AbsenceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: LocalDate,
    val type: AbsenceType,
    val fraction: Double,
) {
    fun toDomain() = Absence(id, date, type, fraction)

    companion object {
        fun from(a: Absence) = AbsenceEntity(a.id, a.date, a.type, a.fraction)
    }
}

@Entity(tableName = "work_schedule")
data class WorkScheduleEntity(
    @PrimaryKey @ColumnInfo(name = "valid_from") val validFrom: LocalDate,
    val monday: Int,
    val tuesday: Int,
    val wednesday: Int,
    val thursday: Int,
    val friday: Int,
    val saturday: Int,
    val sunday: Int,
) {
    fun toDomain() = WorkSchedule.of(validFrom, monday, tuesday, wednesday, thursday, friday, saturday, sunday)

    companion object {
        fun from(s: WorkSchedule) = WorkScheduleEntity(
            s.validFrom,
            s.minutesFor(DayOfWeek.MONDAY),
            s.minutesFor(DayOfWeek.TUESDAY),
            s.minutesFor(DayOfWeek.WEDNESDAY),
            s.minutesFor(DayOfWeek.THURSDAY),
            s.minutesFor(DayOfWeek.FRIDAY),
            s.minutesFor(DayOfWeek.SATURDAY),
            s.minutesFor(DayOfWeek.SUNDAY),
        )
    }
}

@Entity(tableName = "vacation_allowance")
data class VacationAllowanceEntity(
    @PrimaryKey val year: Int,
    val days: Double,
    @ColumnInfo(name = "carry_over") val carryOver: Double,
) {
    fun toDomain() = VacationAllowance(year, days, carryOver)

    companion object {
        fun from(v: VacationAllowance) = VacationAllowanceEntity(v.year, v.days, v.carryOver)
    }
}

/** Single-row table (id is always 0). */
@Entity(tableName = "settings")
data class SettingsEntity(
    @PrimaryKey val id: Int = 0,
    @ColumnInfo(name = "federal_state") val federalState: FederalState,
    @ColumnInfo(name = "balance_start") val balanceStart: LocalDate,
    @ColumnInfo(name = "initial_balance_minutes") val initialBalanceMinutes: Int,
) {
    fun toDomain() = AppSettings(federalState, balanceStart, initialBalanceMinutes)

    companion object {
        fun from(s: AppSettings) = SettingsEntity(0, s.federalState, s.balanceStart, s.initialBalanceMinutes)
    }
}
