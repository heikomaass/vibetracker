package de.maass.zeiterfassung.data.backup

import de.maass.zeiterfassung.domain.Absence
import de.maass.zeiterfassung.domain.AbsenceType
import de.maass.zeiterfassung.domain.AppSettings
import de.maass.zeiterfassung.domain.FederalState
import de.maass.zeiterfassung.domain.VacationAllowance
import de.maass.zeiterfassung.domain.WorkEntry
import de.maass.zeiterfassung.domain.WorkSchedule
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate

/** Everything a backup contains. Ids are not part of it; they are regenerated on restore. */
data class BackupContent(
    val settings: AppSettings,
    val schedules: List<WorkSchedule>,
    val entries: List<WorkEntry>,
    val absences: List<Absence>,
    val vacationAllowances: List<VacationAllowance>,
    val exportedAt: Instant? = null,
)

class InvalidBackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** JSON backup format (version 1). Dates are ISO-8601 strings so the file stays readable. */
object BackupCodec {
    const val FORMAT = "zeiterfassung-backup"
    const val VERSION = 1

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(content: BackupContent, exportedAt: Instant): String = json.encodeToString(
        BackupFile.serializer(),
        BackupFile(
            exportedAt = exportedAt.toString(),
            settings = content.settings.let {
                SettingsDto(it.federalState.name, it.balanceStart.toString(), it.initialBalanceMinutes)
            },
            schedules = content.schedules.map { s ->
                ScheduleDto(
                    s.validFrom.toString(),
                    s.minutesFor(DayOfWeek.MONDAY), s.minutesFor(DayOfWeek.TUESDAY), s.minutesFor(DayOfWeek.WEDNESDAY),
                    s.minutesFor(DayOfWeek.THURSDAY), s.minutesFor(DayOfWeek.FRIDAY),
                    s.minutesFor(DayOfWeek.SATURDAY), s.minutesFor(DayOfWeek.SUNDAY),
                )
            },
            entries = content.entries.map { EntryDto(it.start.toString(), it.end?.toString(), it.breakMinutes, it.note) },
            absences = content.absences.map { AbsenceDto(it.date.toString(), it.type.name, it.fraction) },
            vacationAllowances = content.vacationAllowances.map { AllowanceDto(it.year, it.days, it.carryOver) },
        ),
    )

    /** Parses and validates a backup. Throws [InvalidBackupException] with a user-facing message. */
    fun decode(text: String): BackupContent {
        val file = try {
            json.decodeFromString(BackupFile.serializer(), text)
        } catch (e: Exception) {
            throw InvalidBackupException("Die Datei ist kein gültiges Zeiterfassung-Backup.", e)
        }
        if (file.format != FORMAT) throw InvalidBackupException("Die Datei ist kein Zeiterfassung-Backup.")
        if (file.version > VERSION) {
            throw InvalidBackupException("Das Backup stammt aus einer neueren App-Version (Format ${file.version}).")
        }
        return try {
            BackupContent(
                settings = AppSettings(
                    FederalState.valueOf(file.settings.federalState),
                    LocalDate.parse(file.settings.balanceStart),
                    file.settings.initialBalanceMinutes,
                ),
                schedules = file.schedules.map {
                    WorkSchedule.of(
                        LocalDate.parse(it.validFrom),
                        it.monday, it.tuesday, it.wednesday, it.thursday, it.friday, it.saturday, it.sunday,
                    )
                },
                entries = file.entries.map {
                    WorkEntry(start = Instant.parse(it.start), end = it.end?.let(Instant::parse), breakMinutes = it.breakMinutes, note = it.note)
                },
                absences = file.absences.map { Absence(date = LocalDate.parse(it.date), type = AbsenceType.valueOf(it.type), fraction = it.fraction) },
                vacationAllowances = file.vacationAllowances.map { VacationAllowance(it.year, it.days, it.carryOver) },
                exportedAt = runCatching { Instant.parse(file.exportedAt) }.getOrNull(),
            ).also {
                if (it.schedules.isEmpty()) throw InvalidBackupException("Das Backup enthält keine Sollzeit.")
            }
        } catch (e: InvalidBackupException) {
            throw e
        } catch (e: Exception) {
            throw InvalidBackupException("Das Backup enthält ungültige Werte: ${e.message}", e)
        }
    }
}

@Serializable
private data class BackupFile(
    val format: String = BackupCodec.FORMAT,
    val version: Int = BackupCodec.VERSION,
    val exportedAt: String,
    val settings: SettingsDto,
    val schedules: List<ScheduleDto>,
    val entries: List<EntryDto>,
    val absences: List<AbsenceDto>,
    val vacationAllowances: List<AllowanceDto> = emptyList(),
)

@Serializable
private data class SettingsDto(val federalState: String, val balanceStart: String, val initialBalanceMinutes: Int = 0)

@Serializable
private data class ScheduleDto(
    val validFrom: String,
    val monday: Int, val tuesday: Int, val wednesday: Int, val thursday: Int, val friday: Int,
    val saturday: Int = 0, val sunday: Int = 0,
)

@Serializable
private data class EntryDto(val start: String, val end: String? = null, val breakMinutes: Int = 0, val note: String? = null)

@Serializable
private data class AbsenceDto(val date: String, val type: String, val fraction: Double = 1.0)

@Serializable
private data class AllowanceDto(val year: Int, val days: Double, val carryOver: Double = 0.0)
