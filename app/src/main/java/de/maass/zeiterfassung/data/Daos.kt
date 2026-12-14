package de.maass.zeiterfassung.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

@Dao
interface WorkEntryDao {
    @Query("DELETE FROM work_entry")
    suspend fun deleteAll()

    @Query("SELECT * FROM work_entry ORDER BY started_at")
    fun observeAll(): Flow<List<WorkEntryEntity>>

    @Query("SELECT * FROM work_entry WHERE ended_at IS NULL LIMIT 1")
    suspend fun getRunning(): WorkEntryEntity?

    @Query("SELECT * FROM work_entry WHERE id = :id")
    suspend fun getById(id: Long): WorkEntryEntity?

    @Query("SELECT MAX(ended_at) FROM work_entry")
    suspend fun lastEnd(): Instant?

    @Insert
    suspend fun insert(entry: WorkEntryEntity): Long

    @Update
    suspend fun update(entry: WorkEntryEntity)

    @Upsert
    suspend fun upsert(entry: WorkEntryEntity)

    @Delete
    suspend fun delete(entry: WorkEntryEntity)
}

@Dao
interface AbsenceDao {
    @Query("DELETE FROM absence")
    suspend fun deleteAll()

    @Query("SELECT * FROM absence ORDER BY date")
    fun observeAll(): Flow<List<AbsenceEntity>>

    @Upsert
    suspend fun upsert(absences: List<AbsenceEntity>)

    @Insert
    suspend fun insert(absence: AbsenceEntity): Long

    @Query("DELETE FROM absence WHERE date = :date")
    suspend fun deleteByDate(date: LocalDate)

    @Delete
    suspend fun delete(absence: AbsenceEntity)
}

@Dao
interface WorkScheduleDao {
    @Query("DELETE FROM work_schedule")
    suspend fun deleteAll()

    @Query("SELECT * FROM work_schedule ORDER BY valid_from")
    fun observeAll(): Flow<List<WorkScheduleEntity>>

    @Query("SELECT COUNT(*) FROM work_schedule")
    suspend fun count(): Int

    @Upsert
    suspend fun upsert(schedule: WorkScheduleEntity)

    @Delete
    suspend fun delete(schedule: WorkScheduleEntity)
}

@Dao
interface VacationAllowanceDao {
    @Query("DELETE FROM vacation_allowance")
    suspend fun deleteAll()

    @Query("SELECT * FROM vacation_allowance ORDER BY year")
    fun observeAll(): Flow<List<VacationAllowanceEntity>>

    @Upsert
    suspend fun upsert(allowance: VacationAllowanceEntity)
}

@Dao
interface SettingsDao {
    @Query("SELECT * FROM settings WHERE id = 0")
    fun observe(): Flow<SettingsEntity?>

    @Query("SELECT * FROM settings WHERE id = 0")
    suspend fun get(): SettingsEntity?

    @Upsert
    suspend fun upsert(settings: SettingsEntity)
}
