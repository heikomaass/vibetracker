package de.maass.zeiterfassung.data

import androidx.room.withTransaction
import de.maass.zeiterfassung.data.backup.BackupContent
import de.maass.zeiterfassung.domain.Absence
import de.maass.zeiterfassung.domain.AbsenceType
import de.maass.zeiterfassung.domain.AppSettings
import de.maass.zeiterfassung.domain.FederalState
import de.maass.zeiterfassung.domain.TrackingData
import de.maass.zeiterfassung.domain.VacationAllowance
import de.maass.zeiterfassung.domain.WorkEntry
import de.maass.zeiterfassung.domain.WorkSchedule
import de.maass.zeiterfassung.domain.isOfficeDay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TimeTrackingRepository @Inject constructor(private val db: AppDatabase) {

    private val entryDao = db.workEntryDao()
    private val absenceDao = db.absenceDao()
    private val scheduleDao = db.workScheduleDao()
    private val vacationDao = db.vacationAllowanceDao()
    private val settingsDao = db.settingsDao()

    val entries: Flow<List<WorkEntry>> = entryDao.observeAll().map { list -> list.map { it.toDomain() } }
    val absences: Flow<List<Absence>> = absenceDao.observeAll().map { list -> list.map { it.toDomain() } }
    val schedules: Flow<List<WorkSchedule>> = scheduleDao.observeAll().map { list -> list.map { it.toDomain() } }
    val vacationAllowances: Flow<List<VacationAllowance>> =
        vacationDao.observeAll().map { list -> list.map { it.toDomain() } }
    val settings: Flow<AppSettings> = settingsDao.observe().filterNotNull().map { it.toDomain() }

    val data: Flow<TrackingData> = combine(entries, absences, schedules, settings, ::TrackingData)

    /** Seeds defaults on first launch: Hessen, 32 h (Mon–Wed 8 h, Thu/Fri 4 h), balance starting today. */
    suspend fun initializeIfEmpty(today: LocalDate) = db.withTransaction {
        if (settingsDao.get() == null) {
            settingsDao.upsert(SettingsEntity.from(AppSettings(FederalState.HE, balanceStart = today)))
        }
        if (scheduleDao.count() == 0) {
            scheduleDao.upsert(WorkScheduleEntity.from(DEFAULT_SCHEDULE))
        }
    }

    suspend fun runningEntry(): WorkEntry? = entryDao.getRunning()?.toDomain()

    suspend fun entry(id: Long): WorkEntry? = entryDao.getById(id)?.toDomain()

    /** Whether the office is watched on [date]: a workday without full-day absence. */
    suspend fun isOfficeDay(date: LocalDate): Boolean {
        val snapshot = data.first()
        return isOfficeDay(date, snapshot.workCalendar(), snapshot.absences)
    }

    /** End of the most recently finished entry. */
    suspend fun lastEnd(): Instant? = entryDao.lastEnd()

    /** Starts the timer unless one is already running. Returns the running entry. */
    suspend fun startTimer(now: Instant): WorkEntry = db.withTransaction {
        entryDao.getRunning()?.toDomain() ?: run {
            val entry = WorkEntry(start = now.truncatedTo(ChronoUnit.MINUTES), end = null)
            entry.copy(id = entryDao.insert(WorkEntryEntity.from(entry)))
        }
    }

    /** Stops the running timer. Returns the finished entry, or null if none was running. */
    suspend fun stopTimer(now: Instant): WorkEntry? = db.withTransaction {
        val running = entryDao.getRunning() ?: return@withTransaction null
        val end = maxOf(now.truncatedTo(ChronoUnit.MINUTES), running.startedAt)
        running.copy(endedAt = end).also { entryDao.update(it) }.toDomain()
    }

    suspend fun saveEntry(entry: WorkEntry) {
        val normalized = entry.copy(
            start = entry.start.truncatedTo(ChronoUnit.MINUTES),
            end = entry.end?.truncatedTo(ChronoUnit.MINUTES),
        )
        // Upsert also re-inserts a deleted entry with its old id (undo).
        entryDao.upsert(WorkEntryEntity.from(normalized))
    }

    suspend fun deleteEntry(entry: WorkEntry) = entryDao.delete(WorkEntryEntity.from(entry))

    /** Sets the same absence on all [dates], replacing what was there. */
    suspend fun addAbsences(dates: List<LocalDate>, type: AbsenceType, fraction: Double = 1.0) = db.withTransaction {
        dates.forEach { absenceDao.deleteByDate(it) }
        absenceDao.upsert(dates.map { AbsenceEntity.from(Absence(date = it, type = type, fraction = fraction)) })
    }

    suspend fun deleteAbsences(absences: List<Absence>) = db.withTransaction {
        absences.forEach { absenceDao.deleteByDate(it.date) }
    }

    /** Re-inserts deleted absences with their old ids (undo). */
    suspend fun restoreAbsences(absences: List<Absence>) = absenceDao.upsert(absences.map(AbsenceEntity::from))

    suspend fun saveSettings(settings: AppSettings) = settingsDao.upsert(SettingsEntity.from(settings))

    /** Saves [schedule]; if [original] started on another date, that version is replaced. */
    suspend fun saveSchedule(original: WorkSchedule?, schedule: WorkSchedule) = db.withTransaction {
        if (original != null && original.validFrom != schedule.validFrom) {
            scheduleDao.delete(WorkScheduleEntity.from(original))
        }
        scheduleDao.upsert(WorkScheduleEntity.from(schedule))
    }

    suspend fun deleteSchedule(schedule: WorkSchedule) = scheduleDao.delete(WorkScheduleEntity.from(schedule))

    /** Replaces all tracking data with [content] (backup restore). */
    suspend fun replaceAll(content: BackupContent) = db.withTransaction {
        entryDao.deleteAll()
        absenceDao.deleteAll()
        scheduleDao.deleteAll()
        vacationDao.deleteAll()
        settingsDao.upsert(SettingsEntity.from(content.settings))
        content.schedules.forEach { scheduleDao.upsert(WorkScheduleEntity.from(it)) }
        content.entries.forEach { entryDao.insert(WorkEntryEntity.from(it.copy(id = 0))) }
        absenceDao.upsert(content.absences.map { AbsenceEntity.from(it.copy(id = 0)) })
        content.vacationAllowances.forEach { vacationDao.upsert(VacationAllowanceEntity.from(it)) }
    }

    suspend fun saveVacationAllowance(allowance: VacationAllowance) =
        vacationDao.upsert(VacationAllowanceEntity.from(allowance))

    /** Replaces the absence on [date]; [type] null removes it. */
    suspend fun setAbsence(date: LocalDate, type: AbsenceType?, fraction: Double = 1.0) = db.withTransaction {
        absenceDao.deleteByDate(date)
        if (type != null) absenceDao.insert(AbsenceEntity.from(Absence(date = date, type = type, fraction = fraction)))
    }

    companion object {
        /** "Valid since ever", so moving the balance start date back still finds a schedule. */
        val DEFAULT_SCHEDULE = WorkSchedule.of(
            LocalDate.of(2000, 1, 1),
            monday = 480, tuesday = 480, wednesday = 480, thursday = 240, friday = 240,
        )
    }
}
