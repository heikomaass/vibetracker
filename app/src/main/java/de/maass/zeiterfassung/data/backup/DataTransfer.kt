package de.maass.zeiterfassung.data.backup

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import de.maass.zeiterfassung.data.TimeTrackingRepository
import de.maass.zeiterfassung.notification.TimerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** Reads and writes export/backup files at user-chosen locations (Storage Access Framework). */
@Singleton
class DataTransfer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: TimeTrackingRepository,
    private val timer: TimerController,
    private val clock: Clock,
) {
    /** Writes the day-by-day CSV up to today. Returns the number of exported days. */
    suspend fun exportCsv(uri: Uri): Int {
        val data = repository.data.first()
        val zone = clock.zone
        val from = CsvExporter.firstDay(data, zone)
        val to = LocalDate.now(clock)
        write(uri, CsvExporter.export(data, from, to, zone, clock.instant()))
        return from.datesUntil(to.plusDays(1)).count().toInt()
    }

    suspend fun exportBackup(uri: Uri): BackupContent {
        val data = repository.data.first()
        val content = BackupContent(
            settings = data.settings,
            schedules = data.schedules,
            entries = data.entries,
            absences = data.absences,
            vacationAllowances = repository.vacationAllowances.first(),
        )
        write(uri, BackupCodec.encode(content, clock.instant()))
        return content
    }

    /** Reads and validates a backup without changing anything. */
    suspend fun readBackup(uri: Uri): BackupContent = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
            ?: throw IOException("Die Datei konnte nicht geöffnet werden.")
        BackupCodec.decode(text)
    }

    suspend fun restore(content: BackupContent) {
        repository.replaceAll(content)
        timer.refreshNotification()
    }

    private suspend fun write(uri: Uri, text: String) = withContext(Dispatchers.IO) {
        // "wt" truncates when overwriting an existing file.
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) }
            ?: throw IOException("Die Datei konnte nicht geschrieben werden.")
    }
}
