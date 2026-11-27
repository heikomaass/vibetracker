package de.maass.zeiterfassung.data.backup

import de.maass.zeiterfassung.domain.Absence
import de.maass.zeiterfassung.domain.AbsenceType
import de.maass.zeiterfassung.domain.AppSettings
import de.maass.zeiterfassung.domain.FederalState
import de.maass.zeiterfassung.domain.PART_TIME
import de.maass.zeiterfassung.domain.VacationAllowance
import de.maass.zeiterfassung.domain.WorkEntry
import de.maass.zeiterfassung.domain.at
import de.maass.zeiterfassung.domain.day
import de.maass.zeiterfassung.domain.entry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class BackupCodecTest {

    private val content = BackupContent(
        settings = AppSettings(FederalState.HE, day("2026-11-19"), initialBalanceMinutes = -90),
        schedules = listOf(PART_TIME),
        entries = listOf(
            entry("2026-11-19", "08:00", "12:00", breakMinutes = 15).copy(note = "Kunde \"A\"; Meeting"),
            WorkEntry(start = at("2026-11-20", "08:00"), end = null),
        ),
        absences = listOf(Absence(date = day("2026-11-23"), type = AbsenceType.VACATION, fraction = 0.5)),
        vacationAllowances = listOf(VacationAllowance(2026, 30.0, 2.5)),
    )
    private val exportedAt = Instant.parse("2026-11-19T17:00:00Z")

    @Test
    fun roundTrip() {
        val decoded = BackupCodec.decode(BackupCodec.encode(content, exportedAt))
        assertEquals(content.copy(exportedAt = exportedAt), decoded)
    }

    @Test
    fun fileIsReadableJson() {
        val text = BackupCodec.encode(content, exportedAt)
        assertTrue(text.contains("\"format\": \"zeiterfassung-backup\""))
        assertTrue(text.contains("\"balanceStart\": \"2026-11-19\""))
    }

    @Test
    fun rejectsOtherFiles() {
        assertThrows(InvalidBackupException::class.java) { BackupCodec.decode("hello") }
        assertThrows(InvalidBackupException::class.java) { BackupCodec.decode("""{"foo": 1}""") }
    }

    @Test
    fun rejectsNewerVersion() {
        val newer = BackupCodec.encode(content, exportedAt).replace("\"version\": 1", "\"version\": 99")
        val e = assertThrows(InvalidBackupException::class.java) { BackupCodec.decode(newer) }
        assertTrue(e.message!!.contains("neueren"))
    }

    @Test
    fun rejectsInvalidValues() {
        val broken = BackupCodec.encode(content, exportedAt).replace("\"HE\"", "\"XX\"")
        assertThrows(InvalidBackupException::class.java) { BackupCodec.decode(broken) }
    }
}
