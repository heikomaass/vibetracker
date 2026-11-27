package de.maass.zeiterfassung.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.maass.zeiterfassung.data.backup.BackupContent
import de.maass.zeiterfassung.domain.Absence
import de.maass.zeiterfassung.domain.AbsenceType
import de.maass.zeiterfassung.domain.AppSettings
import de.maass.zeiterfassung.domain.FederalState
import de.maass.zeiterfassung.domain.VacationAllowance
import de.maass.zeiterfassung.domain.WorkEntry
import de.maass.zeiterfassung.domain.WorkSchedule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class TimeTrackingRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: TimeTrackingRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = TimeTrackingRepository(db)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun initializeSeedsDefaultsOnce() = runTest {
        val today = LocalDate.of(2026, 11, 19)
        repository.initializeIfEmpty(today)
        repository.initializeIfEmpty(today.plusDays(1))

        val settings = repository.settings.first()
        assertEquals(FederalState.HE, settings.federalState)
        assertEquals(today, settings.balanceStart)
        val schedules = repository.schedules.first()
        assertEquals(1, schedules.size)
        assertEquals(32 * 60, schedules.single().weeklyMinutes)
        assertEquals(240, schedules.single().minutesFor(DayOfWeek.THURSDAY))
    }

    @Test
    fun startStopTruncatesToMinutesAndPreventsSecondTimer() = runTest {
        val first = repository.startTimer(Instant.parse("2026-11-19T07:00:42Z"))
        val second = repository.startTimer(Instant.parse("2026-11-19T07:05:00Z"))
        assertEquals(first.id, second.id)
        assertEquals(Instant.parse("2026-11-19T07:00:00Z"), first.start)

        val stopped = repository.stopTimer(Instant.parse("2026-11-19T11:30:59Z"))
        assertEquals(Instant.parse("2026-11-19T11:30:00Z"), stopped?.end)
        assertNull(repository.runningEntry())
        assertNull(repository.stopTimer(Instant.parse("2026-11-19T12:00:00Z")))
        assertEquals(1, repository.entries.first().size)
    }

    @Test
    fun absenceRoundTrip() = runTest {
        db.absenceDao().upsert(
            listOf(AbsenceEntity.from(Absence(date = LocalDate.of(2026, 12, 3), type = AbsenceType.VACATION, fraction = 0.5))),
        )
        val absence = repository.absences.first().single()
        assertEquals(AbsenceType.VACATION, absence.type)
        assertEquals(0.5, absence.fraction, 0.0)
    }

    @Test
    fun replaceAllSwapsEverything() = runTest {
        repository.initializeIfEmpty(LocalDate.of(2026, 11, 19))
        repository.startTimer(Instant.parse("2026-11-19T07:00:00Z"))
        repository.setAbsence(LocalDate.of(2026, 11, 20), AbsenceType.SICK)

        val backup = BackupContent(
            settings = AppSettings(FederalState.BY, LocalDate.of(2026, 1, 1), 90),
            schedules = listOf(WorkSchedule.of(LocalDate.of(2000, 1, 1), 300, 300, 300, 300, 300)),
            entries = listOf(
                WorkEntry(id = 42, start = Instant.parse("2026-01-05T08:00:00Z"), end = Instant.parse("2026-01-05T13:00:00Z")),
            ),
            absences = listOf(Absence(date = LocalDate.of(2026, 2, 2), type = AbsenceType.VACATION)),
            vacationAllowances = listOf(VacationAllowance(2026, 28.0)),
        )
        repository.replaceAll(backup)

        assertEquals(backup.settings, repository.settings.first())
        assertEquals(backup.schedules, repository.schedules.first())
        assertEquals(backup.entries.map { it.start }, repository.entries.first().map { it.start })
        assertNull(repository.runningEntry())
        assertEquals(backup.absences.map { it.date }, repository.absences.first().map { it.date })
        assertEquals(backup.vacationAllowances, repository.vacationAllowances.first())
    }
}
