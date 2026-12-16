package de.maass.zeiterfassung.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** The office as a circle; [radiusMeters] is kept small so a neighboring building stays outside. */
data class OfficeLocation(
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Int,
)

/** Great-circle distance in meters (haversine). */
fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val earthRadius = 6_371_000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    return 2 * earthRadius * asin(sqrt(a))
}

enum class Presence { INSIDE, OUTSIDE, UNCERTAIN }

/** Fixes worse than this can't tell buildings ~100 m apart; the geofence event is trusted instead. */
const val MAX_USEFUL_ACCURACY_METERS = 75f

/** Classifies a fresh position fix against the office circle. */
fun classifyPresence(distance: Double, accuracy: Float?, radiusMeters: Int): Presence = when {
    accuracy == null || accuracy > MAX_USEFUL_ACCURACY_METERS -> Presence.UNCERTAIN
    distance <= radiusMeters -> Presence.INSIDE
    else -> Presence.OUTSIDE
}

enum class OfficeTransition { ARRIVED, LEFT }

sealed interface AutoAction {
    data class Start(val at: Instant) : AutoAction
    data class Stop(val at: Instant) : AutoAction

    /** [positionDisagrees]: the fresh fix contradicts the event, so the geofence state should be reset. */
    data class Ignore(val reason: String, val positionDisagrees: Boolean = false) : AutoAction
}

/** How long one has to stay inside before an arrival counts (filters walking past). */
val ARRIVAL_DWELL: Duration = Duration.ofMinutes(2)

/**
 * Decides what an office transition means for the timer.
 * - Arrival starts the timer, back-dated by the dwell time but never before the last entry ended.
 * - Leaving stops a running timer at the time the transition was detected.
 * - A fresh fix that clearly contradicts the event wins (GPS jumps inside buildings).
 */
fun decideAutoAction(
    transition: OfficeTransition,
    presence: Presence,
    running: WorkEntry?,
    lastEnd: Instant?,
    eventTime: Instant,
    now: Instant,
): AutoAction = when (transition) {
    OfficeTransition.ARRIVED -> when {
        presence == Presence.OUTSIDE -> AutoAction.Ignore("Position liegt außerhalb des Büros", positionDisagrees = true)
        running != null -> AutoAction.Ignore("Erfassung läuft bereits")
        else -> {
            val arrival = minOf(eventTime.minus(ARRIVAL_DWELL), now)
            AutoAction.Start(if (lastEnd != null && arrival < lastEnd) lastEnd else arrival)
        }
    }
    OfficeTransition.LEFT -> when {
        presence == Presence.INSIDE -> AutoAction.Ignore("Position liegt noch im Büro", positionDisagrees = true)
        running == null -> AutoAction.Ignore("Keine laufende Erfassung")
        else -> AutoAction.Stop(minOf(maxOf(eventTime, running.start), now))
    }
}

/** How often to re-check after a rejected arrival, and for how long at most (e.g. a lunch break). */
val ARRIVAL_RECHECK_INTERVAL: Duration = Duration.ofMinutes(2)
val ARRIVAL_RECHECK_WINDOW: Duration = Duration.ofMinutes(90)

/** Outcome of one re-check after a rejected arrival. */
sealed interface RecheckAction {
    data class Start(val at: Instant) : RecheckAction

    /** First fix inside: confirm with the next check, so walking past the office doesn't count. */
    data object ConfirmInside : RecheckAction

    /** Outside or uncertain: keep checking. */
    data object KeepWaiting : RecheckAction

    /** Nothing to do any more (already running). */
    data object Done : RecheckAction
}

/**
 * Periodic re-check after an arrival was rejected. Play Services' fence is fuzzier than our radius,
 * so it may already consider us inside (e.g. in the canteen next door) and won't report the real
 * arrival at the office later.
 *
 * Like Play's own dwell, one fix inside is not enough: only two consecutive inside checks (about
 * [ARRIVAL_RECHECK_INTERVAL] apart) start the timer. The arrival happened between the last outside
 * check and the first inside check; the midpoint halves the error.
 */
fun decideArrivalRecheck(
    presence: Presence,
    running: WorkEntry?,
    lastEnd: Instant?,
    lastOutsideCheck: Instant?,
    firstInsideCheck: Instant?,
): RecheckAction = when {
    running != null -> RecheckAction.Done
    presence == Presence.INSIDE && firstInsideCheck == null -> RecheckAction.ConfirmInside
    presence == Presence.INSIDE -> {
        val arrival = lastOutsideCheck?.takeIf { it < firstInsideCheck }
            ?.let { it.plus(Duration.between(it, firstInsideCheck).dividedBy(2)) }
            ?: firstInsideCheck!!
        RecheckAction.Start(if (lastEnd != null && arrival < lastEnd) lastEnd else arrival)
    }
    else -> RecheckAction.KeepWaiting
}

/**
 * Days on which the office is watched at all: days with a target (no weekend, no public holiday)
 * and without a full-day absence. A half day of vacation still counts.
 */
fun isOfficeDay(date: LocalDate, calendar: WorkCalendar, absences: List<Absence>): Boolean =
    calendar.isWorkday(date) && absences.none { it.date == date && it.fraction >= 1.0 }
