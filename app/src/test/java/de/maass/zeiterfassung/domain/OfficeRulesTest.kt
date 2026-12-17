package de.maass.zeiterfassung.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficeRulesTest {

    private val now = at("2026-12-14", "12:10")

    @Test
    fun distanceIsAccurateForShortRanges() {
        // 0.0009° latitude ≈ 100 m
        val d = distanceMeters(50.1100, 8.6800, 50.1109, 8.6800)
        assertEquals(100.0, d, 0.5)
    }

    @Test
    fun presenceSeparatesNeighborBuilding() {
        assertEquals(Presence.INSIDE, classifyPresence(20.0, 15f, 50))
        assertEquals(Presence.OUTSIDE, classifyPresence(100.0, 20f, 50)) // canteen next door
        assertEquals(Presence.UNCERTAIN, classifyPresence(20.0, 120f, 50))
        assertEquals(Presence.UNCERTAIN, classifyPresence(20.0, null, 50))
    }

    @Test
    fun arrivalStartsBackdatedByDwell() {
        val action = decideAutoAction(OfficeTransition.ARRIVED, Presence.INSIDE, null, null, at("2026-12-14", "08:05"), now)
        assertEquals(AutoAction.Start(at("2026-12-14", "08:03")), action)
    }

    @Test
    fun arrivalNeverOverlapsPreviousEntry() {
        // back from the canteen: last entry ended 12:30, dwell detected 12:31
        val action = decideAutoAction(
            OfficeTransition.ARRIVED, Presence.INSIDE, null,
            lastEnd = at("2026-12-14", "12:30"), eventTime = at("2026-12-14", "12:31"), now = at("2026-12-14", "12:32"),
        )
        assertEquals(AutoAction.Start(at("2026-12-14", "12:30")), action)
    }

    @Test
    fun arrivalWithUncertainFixTrustsGeofence() {
        val action = decideAutoAction(OfficeTransition.ARRIVED, Presence.UNCERTAIN, null, null, at("2026-12-14", "08:05"), now)
        assertTrue(action is AutoAction.Start)
    }

    @Test
    fun arrivalIgnoredWhenFixIsOutsideOrAlreadyRunning() {
        val outside = decideAutoAction(OfficeTransition.ARRIVED, Presence.OUTSIDE, null, null, now, now)
        assertEquals(true, (outside as AutoAction.Ignore).positionDisagrees)

        val running = WorkEntry(start = at("2026-12-14", "07:50"), end = null)
        val already = decideAutoAction(OfficeTransition.ARRIVED, Presence.INSIDE, running, null, now, now)
        assertEquals(false, (already as AutoAction.Ignore).positionDisagrees)
    }

    @Test
    fun leavingStopsAtEventTime() {
        val running = WorkEntry(start = at("2026-12-14", "08:03"), end = null)
        val action = decideAutoAction(OfficeTransition.LEFT, Presence.OUTSIDE, running, null, at("2026-12-14", "12:02"), now)
        assertEquals(AutoAction.Stop(at("2026-12-14", "12:02")), action)
    }

    @Test
    fun leavingIgnoredWhenStillInsideOrNothingRunning() {
        val running = WorkEntry(start = at("2026-12-14", "08:03"), end = null)
        val inside = decideAutoAction(OfficeTransition.LEFT, Presence.INSIDE, running, null, now, now)
        assertEquals(true, (inside as AutoAction.Ignore).positionDisagrees)

        val idle = decideAutoAction(OfficeTransition.LEFT, Presence.OUTSIDE, null, null, now, now)
        assertTrue(idle is AutoAction.Ignore)
    }

    @Test
    fun stopNeverBeforeStart() {
        val running = WorkEntry(start = at("2026-12-14", "12:05"), end = null)
        val action = decideAutoAction(OfficeTransition.LEFT, Presence.OUTSIDE, running, null, at("2026-12-14", "12:00"), now)
        assertEquals(AutoAction.Stop(at("2026-12-14", "12:05")), action)
    }

    @Test
    fun recheckNeedsTwoInsideChecks() {
        val first = decideArrivalRecheck(Presence.INSIDE, null, null, at("2026-12-14", "12:36"), firstInsideCheck = null)
        assertEquals(RecheckAction.ConfirmInside, first)

        // outside 12:36, inside 12:38 and confirmed 12:40 → arrived ~12:37
        val second = decideArrivalRecheck(Presence.INSIDE, null, null, at("2026-12-14", "12:36"), at("2026-12-14", "12:38"))
        assertEquals(RecheckAction.Start(at("2026-12-14", "12:37")), second)
    }

    @Test
    fun walkingPastTheOfficeDoesNotStart() {
        // one inside fix while walking past, next check is outside again
        val passing = decideArrivalRecheck(Presence.INSIDE, null, null, at("2026-12-14", "13:00"), firstInsideCheck = null)
        assertEquals(RecheckAction.ConfirmInside, passing)
        val after = decideArrivalRecheck(Presence.OUTSIDE, null, null, at("2026-12-14", "13:00"), at("2026-12-14", "13:02"))
        assertEquals(RecheckAction.KeepWaiting, after)
    }

    @Test
    fun recheckStartNeverBeforeLastEntry() {
        val action = decideArrivalRecheck(
            Presence.INSIDE, null,
            lastEnd = at("2026-12-14", "12:39"), lastOutsideCheck = at("2026-12-14", "12:36"), firstInsideCheck = at("2026-12-14", "12:38"),
        )
        assertEquals(RecheckAction.Start(at("2026-12-14", "12:39")), action)
    }

    @Test
    fun recheckIsDoneWhenAlreadyRunning() {
        val running = WorkEntry(start = at("2026-12-14", "12:30"), end = null)
        assertEquals(RecheckAction.Done, decideArrivalRecheck(Presence.INSIDE, running, null, null, null))
        assertEquals(RecheckAction.KeepWaiting, decideArrivalRecheck(Presence.UNCERTAIN, null, null, null, null))
    }

    @Test
    fun officeDaysSkipWeekendHolidayAndFullAbsence() {
        val calendar = WorkCalendar(listOf(PART_TIME), HolidayCalendar(FederalState.HE))
        assertTrue(isOfficeDay(day("2026-12-14"), calendar, emptyList())) // Monday
        assertTrue(isOfficeDay(day("2026-12-17"), calendar, emptyList())) // Thursday, 4 h
        assertFalse(isOfficeDay(day("2026-12-19"), calendar, emptyList())) // Saturday
        assertFalse(isOfficeDay(day("2026-12-25"), calendar, emptyList())) // Christmas
        val vacation = listOf(Absence(date = day("2026-12-14"), type = AbsenceType.VACATION))
        assertFalse(isOfficeDay(day("2026-12-14"), calendar, vacation))
        val sick = listOf(Absence(date = day("2026-12-15"), type = AbsenceType.SICK))
        assertFalse(isOfficeDay(day("2026-12-15"), calendar, sick))
        val halfDay = listOf(Absence(date = day("2026-12-14"), type = AbsenceType.VACATION, fraction = 0.5))
        assertTrue(isOfficeDay(day("2026-12-14"), calendar, halfDay))
    }
}
