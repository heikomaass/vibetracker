package de.maass.zeiterfassung.ui

import kotlin.math.abs

/** 125 → "2:05". */
fun formatDuration(minutes: Int): String = "%d:%02d".format(abs(minutes) / 60, abs(minutes) % 60)

/** Balance with explicit sign: "+1:30", "−0:45", "±0:00". */
fun formatBalance(minutes: Int): String = when {
    minutes > 0 -> "+" + formatDuration(minutes)
    minutes < 0 -> "−" + formatDuration(minutes)
    else -> "±0:00"
}

/** 1.0 → "1", 2.5 → "2,5". */
fun formatDays(days: Double): String =
    if (days % 1.0 == 0.0) days.toLong().toString() else "%.1f".format(java.util.Locale.GERMAN, days)

/**
 * Parses typed time digits: "8" → 08:00, "13" → 13:00, "825" → 08:25, "1325" → 13:25.
 * Returns null for anything that isn't a valid time.
 */
fun parseTimeDigits(digits: String): java.time.LocalTime? {
    if (digits.isEmpty() || digits.length > 4 || !digits.all(Char::isDigit)) return null
    val (hour, minute) = when (digits.length) {
        1, 2 -> digits.toInt() to 0
        else -> digits.dropLast(2).toInt() to digits.takeLast(2).toInt()
    }
    if (hour !in 0..23 || minute !in 0..59) return null
    return java.time.LocalTime.of(hour, minute)
}

/** Duration in minutes from "8", "7,5", "7.5", "7:30" or "" (= 0). Null if invalid or negative. */
fun parseDuration(text: String): Int? {
    val t = text.trim()
    if (t.isEmpty()) return 0
    if (':' in t) {
        val parts = t.split(':')
        if (parts.size != 2 || parts.any { it.isEmpty() || !it.all(Char::isDigit) }) return null
        val minutes = parts[1].toInt()
        if (parts[1].length != 2 || minutes > 59) return null
        return parts[0].toInt() * 60 + minutes
    }
    val hours = t.replace(',', '.').toDoubleOrNull() ?: return null
    if (hours < 0 || hours.isNaN()) return null
    return kotlin.math.round(hours * 60).toInt()
}

/** Signed duration: like [parseDuration], with an optional leading "+", "-" or "−". */
fun parseBalance(text: String): Int? {
    val t = text.trim()
    val negative = t.startsWith("-") || t.startsWith("−")
    val rest = if (negative || t.startsWith("+")) t.drop(1) else t
    if (rest.isBlank()) return if (t.isEmpty()) 0 else null
    val minutes = parseDuration(rest) ?: return null
    return if (negative) -minutes else minutes
}

/** "1 Eintrag", "3 Einträge". */
fun count(n: Int, one: String, many: String): String = "$n ${if (n == 1) one else many}"
