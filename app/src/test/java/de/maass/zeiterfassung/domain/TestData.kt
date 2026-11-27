package de.maass.zeiterfassung.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

val ZONE: ZoneId = ZoneId.of("Europe/Berlin")

/** 32 h part time: Mon–Wed 8 h, Thu/Fri 4 h. */
val PART_TIME = WorkSchedule.of(
    LocalDate.of(2026, 1, 1),
    monday = 480, tuesday = 480, wednesday = 480, thursday = 240, friday = 240,
)

fun at(date: String, time: String): Instant =
    LocalDateTime.parse("${date}T$time").atZone(ZONE).toInstant()

fun entry(date: String, from: String, to: String, breakMinutes: Int = 0) =
    WorkEntry(start = at(date, from), end = at(date, to), breakMinutes = breakMinutes)

fun day(date: String): LocalDate = LocalDate.parse(date)
