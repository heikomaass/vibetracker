package de.maass.zeiterfassung.data.backup

import de.maass.zeiterfassung.domain.AbsenceType
import de.maass.zeiterfassung.domain.TrackingData
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * One row per day, formatted for German Excel/LibreOffice: semicolons, decimal comma,
 * UTF-8 with BOM so umlauts survive the import.
 */
object CsvExporter {

    private val DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val TIME = DateTimeFormatter.ofPattern("HH:mm")
    private const val BOM = "﻿"

    val HEADER = listOf(
        "Datum", "Wochentag", "Soll (h)", "Ist (h)", "Gutschrift (h)", "Saldo (h)",
        "Abwesenheit", "Feiertag", "Zeiten", "Notizen",
    )

    /** First day worth exporting: the earliest of balance start, first entry and first absence. */
    fun firstDay(data: TrackingData, zone: ZoneId): LocalDate = listOfNotNull(
        data.settings.balanceStart,
        data.entries.minOfOrNull { it.start }?.atZone(zone)?.toLocalDate(),
        data.absences.minOfOrNull { it.date },
    ).min()

    fun export(data: TrackingData, from: LocalDate, to: LocalDate, zone: ZoneId, now: Instant): String {
        val calc = data.calculator(zone)
        val today = LocalDate.ofInstant(now, zone)
        val entriesByDay = data.entries.sortedBy { it.start }.groupBy(calc::entryDate)
        val days = calc.days(from, to, data.entries, data.absences, now)

        val rows = days.map { day ->
            val entries = entriesByDay[day.date].orEmpty()
            listOf(
                DATE.format(day.date),
                day.date.dayOfWeek.getDisplayName(TextStyle.SHORT_STANDALONE, Locale.GERMAN).removeSuffix("."),
                hours(day.targetMinutes),
                hours(day.workedMinutes),
                hours(day.creditMinutes),
                day.countedBalance(today, data.settings.balanceStart)?.let(::hours).orEmpty(),
                day.absence?.let { absenceLabel(it.type, it.fraction) }.orEmpty(),
                day.holiday?.name.orEmpty(),
                entries.joinToString(", ") { e ->
                    val start = TIME.format(e.start.atZone(zone))
                    val end = e.end?.let { TIME.format(it.atZone(zone)) } ?: "läuft"
                    val pause = if (e.breakMinutes > 0) " (${e.breakMinutes} min Pause)" else ""
                    "$start–$end$pause"
                },
                entries.mapNotNull { it.note }.joinToString(", "),
            )
        }
        val total = listOf(
            "Summe", "",
            hours(days.sumOf { it.targetMinutes }),
            hours(days.sumOf { it.workedMinutes }),
            hours(days.sumOf { it.creditMinutes }),
            hours(days.sumOf { it.countedBalance(today, data.settings.balanceStart) ?: 0 }),
            "", "", "", "",
        )
        return BOM + (listOf(HEADER) + rows + listOf(total)).joinToString("\r\n", postfix = "\r\n") { row ->
            row.joinToString(";", transform = ::escape)
        }
    }

    /** 450 → "7,50", -30 → "-0,50". */
    fun hours(minutes: Int): String = "%.2f".format(Locale.GERMAN, minutes / 60.0)

    private fun absenceLabel(type: AbsenceType, fraction: Double): String {
        val label = when (type) {
            AbsenceType.VACATION -> "Urlaub"
            AbsenceType.SICK -> "Krank"
            AbsenceType.OTHER -> "Sonstiges"
        }
        return if (fraction < 1.0) "½ $label" else label
    }

    private fun escape(field: String): String =
        if (field.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) "\"" + field.replace("\"", "\"\"") + "\""
        else field
}
