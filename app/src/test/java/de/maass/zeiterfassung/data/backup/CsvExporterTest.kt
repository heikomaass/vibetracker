package de.maass.zeiterfassung.data.backup

import de.maass.zeiterfassung.domain.Absence
import de.maass.zeiterfassung.domain.AbsenceType
import de.maass.zeiterfassung.domain.AppSettings
import de.maass.zeiterfassung.domain.FederalState
import de.maass.zeiterfassung.domain.PART_TIME
import de.maass.zeiterfassung.domain.TrackingData
import de.maass.zeiterfassung.domain.ZONE
import de.maass.zeiterfassung.domain.at
import de.maass.zeiterfassung.domain.day
import de.maass.zeiterfassung.domain.entry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvExporterTest {

    private val data = TrackingData(
        entries = listOf(
            entry("2026-11-16", "08:00", "12:00"),
            entry("2026-11-16", "12:30", "17:00", breakMinutes = 15).copy(note = "Release; Abnahme"),
        ),
        absences = listOf(Absence(date = day("2026-11-17"), type = AbsenceType.VACATION)),
        schedules = listOf(PART_TIME),
        settings = AppSettings(FederalState.HE, day("2026-11-16")),
    )

    private fun lines() = CsvExporter.export(data, day("2026-11-16"), day("2026-11-18"), ZONE, at("2026-11-18", "20:00"))
        .removePrefix("﻿").trimEnd().split("\r\n")

    @Test
    fun startsWithBomAndHeader() {
        val csv = CsvExporter.export(data, day("2026-11-16"), day("2026-11-16"), ZONE, at("2026-11-18", "20:00"))
        assertTrue(csv.startsWith("﻿Datum;Wochentag;Soll (h)"))
    }

    @Test
    fun dayRows() {
        val lines = lines()
        assertEquals(5, lines.size) // header, 3 days, total
        // 4:00 + 4:15 = 8:15 worked against 8:00 target
        assertEquals(
            "16.11.2026;Mo;8,00;8,25;0,00;0,25;;;08:00–12:00, 12:30–17:00 (15 min Pause);\"Release; Abnahme\"",
            lines[1],
        )
        assertEquals("17.11.2026;Di;8,00;0,00;8,00;0,00;Urlaub;;;", lines[2])
    }

    @Test
    fun totalRow() {
        assertEquals("Summe;;24,00;8,25;8,00;0,25;;;;", lines().last())
    }

    @Test
    fun hoursFormat() {
        assertEquals("7,50", CsvExporter.hours(450))
        assertEquals("-0,50", CsvExporter.hours(-30))
    }

    @Test
    fun firstDayIsEarliestData() {
        assertEquals(day("2026-11-16"), CsvExporter.firstDay(data, ZONE))
        assertEquals(day("2026-11-01"), CsvExporter.firstDay(data.copy(absences = data.absences + Absence(date = day("2026-11-01"), type = AbsenceType.SICK)), ZONE))
    }
}
