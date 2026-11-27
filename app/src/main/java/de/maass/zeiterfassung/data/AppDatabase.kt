package de.maass.zeiterfassung.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        WorkEntryEntity::class,
        AbsenceEntity::class,
        WorkScheduleEntity::class,
        VacationAllowanceEntity::class,
        SettingsEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun workEntryDao(): WorkEntryDao
    abstract fun absenceDao(): AbsenceDao
    abstract fun workScheduleDao(): WorkScheduleDao
    abstract fun vacationAllowanceDao(): VacationAllowanceDao
    abstract fun settingsDao(): SettingsDao

    companion object {
        const val NAME = "zeiterfassung.db"
    }
}
