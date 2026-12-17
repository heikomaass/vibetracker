package de.maass.zeiterfassung.location

import de.maass.zeiterfassung.data.OfficePreferences
import de.maass.zeiterfassung.data.TimeTrackingRepository
import de.maass.zeiterfassung.domain.ARRIVAL_RECHECK_WINDOW
import de.maass.zeiterfassung.domain.AutoAction
import de.maass.zeiterfassung.domain.OfficeLocation
import de.maass.zeiterfassung.domain.OfficeTransition
import de.maass.zeiterfassung.domain.Presence
import de.maass.zeiterfassung.domain.RecheckAction
import de.maass.zeiterfassung.domain.classifyPresence
import de.maass.zeiterfassung.domain.decideArrivalRecheck
import de.maass.zeiterfassung.domain.decideAutoAction
import de.maass.zeiterfassung.domain.distanceMeters
import de.maass.zeiterfassung.notification.TimerController
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/** Turns office geofence events into timer starts/stops, double-checked with a fresh GPS fix. */
@Singleton
class AutoTracker @Inject constructor(
    private val repository: TimeTrackingRepository,
    private val timer: TimerController,
    private val preferences: OfficePreferences,
    private val locationAccess: LocationAccess,
    private val geofence: OfficeGeofence,
    private val recheckAlarm: ArrivalRecheckAlarm,
    private val clock: Clock,
) {
    suspend fun handle(transition: OfficeTransition, eventTime: Instant) {
        val settings = preferences.current()
        val office = settings.location
        if (!settings.enabled || office == null) return
        if (!repository.isOfficeDay(LocalDate.now(clock))) {
            // Late event right after midnight, before the fence was paused.
            val label = if (transition == OfficeTransition.ARRIVED) "Ankunft" else "Verlassen"
            preferences.log(clock.instant(), "$label ignoriert: heute kein Arbeitstag")
            return
        }

        val (presence, fixText) = locate(office)
        val label = if (transition == OfficeTransition.ARRIVED) "Ankunft" else "Verlassen"
        val now = clock.instant()
        // Any real transition ends a pending re-check: either we're handling the arrival now, or we left the area.
        stopWatching()

        when (val action = decideAutoAction(transition, presence, repository.runningEntry(), repository.lastEnd(), eventTime, now)) {
            is AutoAction.Start -> {
                val entry = timer.startAutomatically(action.at)
                preferences.log(now, "$label erkannt ($fixText) → Erfassung ab ${time(entry.start)} gestartet")
            }
            is AutoAction.Stop -> {
                val entry = timer.stopAutomatically(action.at)
                preferences.log(now, "$label erkannt ($fixText) → Erfassung um ${entry?.end?.let(::time)} beendet")
            }
            is AutoAction.Ignore -> {
                preferences.log(now, "$label ignoriert: ${action.reason} ($fixText)")
                if (action.positionDisagrees) {
                    if (transition == OfficeTransition.ARRIVED) {
                        // Play already counts us as inside and won't report the real arrival: check ourselves.
                        preferences.setArrivalWatch(until = now.plus(ARRIVAL_RECHECK_WINDOW), lastOutsideCheck = now)
                        recheckAlarm.schedule()
                    } else {
                        // Reset Play's inside/outside state so the real departure fires later.
                        geofence.sync()
                    }
                }
            }
        }
    }

    /** Periodic re-check after a rejected arrival (see [decideArrivalRecheck]). */
    suspend fun recheck() {
        val settings = preferences.current()
        val office = settings.location
        val until = preferences.arrivalWatchUntil()
        val now = clock.instant()
        if (!settings.enabled || office == null || until == null) return stopWatching()
        if (now > until) {
            preferences.log(now, "Nachprüfung beendet: nach ${ARRIVAL_RECHECK_WINDOW.toMinutes()} min nicht im Büro")
            return stopWatching()
        }

        val running = repository.runningEntry()
        if (running != null) return stopWatching() // started manually meanwhile

        val (presence, fixText) = locate(office)
        val lastOutside = preferences.lastOutsideCheck()
        val firstInside = preferences.firstInsideCheck()
        when (val action = decideArrivalRecheck(presence, running, repository.lastEnd(), lastOutside, firstInside)) {
            is RecheckAction.Start -> {
                stopWatching()
                val entry = timer.startAutomatically(action.at)
                preferences.log(now, "Ankunft bei Nachprüfung bestätigt ($fixText) → Erfassung ab ${time(entry.start)} gestartet")
            }
            RecheckAction.ConfirmInside -> {
                preferences.log(now, "Nachprüfung: im Büro, wird bei der nächsten Prüfung bestätigt ($fixText)")
                preferences.setArrivalWatch(until, lastOutsideCheck = lastOutside, firstInsideCheck = now)
                recheckAlarm.schedule()
            }
            RecheckAction.KeepWaiting -> {
                // One collapsing line instead of one per check during a long lunch.
                val prefix = "Nachprüfung: noch nicht im Büro"
                preferences.log(now, "$prefix ($fixText)", replaceIfNewestStartsWith = prefix)
                // A clear "outside" narrows down the arrival time and cancels an unconfirmed inside fix
                // (walked past the office). An uncertain fix changes nothing.
                if (presence == Presence.OUTSIDE) preferences.setArrivalWatch(until, lastOutsideCheck = now, firstInsideCheck = null)
                recheckAlarm.schedule()
            }
            RecheckAction.Done -> stopWatching()
        }
    }

    private suspend fun stopWatching() {
        preferences.setArrivalWatch(until = null, lastOutsideCheck = null)
        recheckAlarm.cancel()
    }

    /** Fresh fix classified against the office, plus a short description for the log. */
    private suspend fun locate(office: OfficeLocation): Pair<Presence, String> {
        // Broadcast receivers have about 10 s; keep the fix attempt short.
        val fix = locationAccess.currentLocation(timeoutMillis = 6_000)
            ?: return Presence.UNCERTAIN to "keine aktuelle Position"
        val distance = distanceMeters(office.latitude, office.longitude, fix.latitude, fix.longitude)
        val presence = classifyPresence(distance, if (fix.hasAccuracy()) fix.accuracy else null, office.radiusMeters)
        return presence to "Entfernung ${distance.roundToInt()} m, Genauigkeit ${fix.accuracy.roundToInt()} m"
    }

    private fun time(instant: Instant) = TIME.format(instant.atZone(clock.zone))

    private companion object {
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}
