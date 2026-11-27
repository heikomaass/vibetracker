package de.maass.zeiterfassung.ui.entry

import de.maass.zeiterfassung.data.TimeTrackingRepository
import de.maass.zeiterfassung.domain.WorkEntry
import de.maass.zeiterfassung.domain.findOverlap
import de.maass.zeiterfassung.notification.TimerController
import kotlinx.coroutines.flow.first
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/** Editable form of an entry, times relative to the day it is edited on. */
data class EntryDraft(
    val id: Long = 0,
    val start: LocalTime,
    /** Null keeps a running entry running. An end before the start means the next day. */
    val end: LocalTime?,
    val breakMinutes: Int = 0,
    val note: String = "",
)

private val DEFAULT_START: LocalTime = LocalTime.of(8, 0)

/**
 * Suggests times for a new entry on a day with the given entries (sorted by start, `to` null while running):
 * - no entries: 08:00 until now (e.g. a forgotten morning), or 08:00–09:00 on other days
 * - first entry starts after 08:00: the gap 08:00 until that entry
 * - otherwise: one hour after the last finished entry
 */
fun suggestDraft(entries: List<Pair<LocalTime, LocalTime?>>, now: LocalTime?): EntryDraft {
    val first = entries.firstOrNull()
    return when {
        first == null -> EntryDraft(
            start = DEFAULT_START,
            end = now?.takeIf { it > DEFAULT_START } ?: DEFAULT_START.plusHours(1),
        )
        first.first > DEFAULT_START -> EntryDraft(start = DEFAULT_START, end = first.first)
        else -> {
            val start = entries.lastOrNull { it.second != null }?.second ?: DEFAULT_START
            EntryDraft(start = start, end = start.plusHours(1).coerceAtLeast(start))
        }
    }
}

/** Validates and saves manually entered times; shared by the Today and Day screens. */
@Singleton
class EntryEditor @Inject constructor(
    private val repository: TimeTrackingRepository,
    private val timer: TimerController,
    private val clock: Clock,
) {
    /** Suggested times for a new entry on [date]. */
    suspend fun newDraft(date: LocalDate): EntryDraft {
        val zone = clock.zone
        val data = repository.data.first()
        val calc = data.calculator(zone)
        val entries = data.entries
            .filter { calc.entryDate(it) == date }
            .sortedBy { it.start }
            .map { it.start.atZone(zone).toLocalTime() to it.end?.atZone(zone)?.toLocalTime() }
        val now = LocalDate.now(clock).takeIf { it == date }?.let { LocalTime.now(clock).withSecond(0).withNano(0) }
        return suggestDraft(entries, now)
    }

    /** Validates and saves [draft] as an entry on [date]. Returns an error message, or null on success. */
    suspend fun save(date: LocalDate, draft: EntryDraft): String? {
        val zone = clock.zone
        val now = clock.instant()
        val start = date.atTime(draft.start).atZone(zone).toInstant()
        val end = draft.end?.let {
            val endDate = if (it <= draft.start) date.plusDays(1) else date
            endDate.atTime(it).atZone(zone).toInstant()
        }
        if (end == null && start > now) return "Eine laufende Erfassung kann nicht in der Zukunft beginnen."
        val minutes = Duration.between(start, end ?: now).toMinutes()
        if (draft.breakMinutes < 0) return "Die Pause kann nicht negativ sein."
        if (end != null && draft.breakMinutes >= minutes) return "Die Pause ist so lang wie die Arbeitszeit oder länger."

        val candidate = WorkEntry(
            id = draft.id,
            start = start,
            end = end,
            breakMinutes = draft.breakMinutes,
            note = draft.note.trim().ifEmpty { null },
        )
        findOverlap(candidate, repository.data.first().entries, now)?.let { other ->
            val from = TIME.format(other.start.atZone(zone))
            val to = other.end?.let { TIME.format(it.atZone(zone)) } ?: "läuft"
            return "Überschneidet sich mit dem Eintrag $from – $to."
        }
        repository.saveEntry(candidate)
        timer.refreshNotification()
        return null
    }

    private companion object {
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}
