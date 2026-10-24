package com.riyo.app.domain.location

import com.riyo.app.evidence.CoverageState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/** A23-4, A23-6, A23-7, A23-21: coverage states, the master switch, pause, exclusions. Pure; permission/OS cases are BLOCKED-BY-DEVICE. */
class LocationControlsTest {

    private val t0 = Instant.parse("2026-10-24T10:00:00Z").toEpochMilli()
    private val min = 60_000L
    private val on = LocationControls(masterSwitchOn = true)
    private fun facts(
        perm: PermissionState = PermissionState.BACKGROUND, provider: Boolean? = true, power: Boolean? = false, fg: Boolean = true,
        reboot: Boolean = false, last: Long? = t0 - 5 * min, precision: GrantedPrecision = GrantedPrecision.APPROXIMATE,
    ) = LocationFacts(perm, precision, provider, power, fg, reboot, last)

    // ------------------------------------------------------------------ the eleven states

    @Test fun elevenStates_exactlyTheAmendments() {
        assertEquals(
            setOf("COVERED", "NOT_PERMITTED", "FOREGROUND_ONLY", "APPROXIMATE_ONLY", "PROVIDER_OFF", "REVOKED", "OFF_BY_USER",
                "POWER_LIMITED", "DEVICE_OFF_OR_REBOOT_GAP", "NOT_OBSERVED", "UNKNOWN"),
            LocationCoverageState.values().map { it.name }.toSet(),
        )
        assertEquals(11, LocationCoverageState.values().size)
    }

    @Test fun derive_table() {
        data class Row(val name: String, val c: LocationControls, val f: LocationFacts, val now: Long, val want: LocationCoverageState)
        listOf(
            Row("switch default OFF", LocationControls(), facts(), t0, LocationCoverageState.OFF_BY_USER),
            Row("switch off beats a missing permission", LocationControls(), facts(PermissionState.DENIED), t0, LocationCoverageState.OFF_BY_USER),
            Row("paused", on.copy(pausedUntilMillis = t0 + min), facts(), t0, LocationCoverageState.OFF_BY_USER),
            Row("pause over", on.copy(pausedUntilMillis = t0), facts(), t0, LocationCoverageState.COVERED),
            Row("never asked", on, facts(PermissionState.NEVER_ASKED), t0, LocationCoverageState.NOT_PERMITTED),
            Row("denied", on, facts(PermissionState.DENIED), t0, LocationCoverageState.NOT_PERMITTED),
            Row("revoked", on, facts(PermissionState.REVOKED), t0, LocationCoverageState.REVOKED),
            Row("provider off", on, facts(provider = false), t0, LocationCoverageState.PROVIDER_OFF),
            Row("power limited", on, facts(power = true), t0, LocationCoverageState.POWER_LIMITED),
            Row("reboot gap", on, facts(reboot = true), t0, LocationCoverageState.DEVICE_OFF_OR_REBOOT_GAP),
            Row("provider unknown is not fine", on, facts(provider = null), t0, LocationCoverageState.UNKNOWN),
            Row("power unknown is not fine", on, facts(power = null), t0, LocationCoverageState.UNKNOWN),
            Row("while in use only", on, facts(PermissionState.WHILE_IN_USE), t0, LocationCoverageState.FOREGROUND_ONLY),
            Row("never observed", on, facts(last = null), t0, LocationCoverageState.NOT_OBSERVED),
            Row("stale observation", on, facts(last = t0 - 46 * min), t0, LocationCoverageState.NOT_OBSERVED),
            Row("fresh observation at the limit", on, facts(last = t0 - 45 * min), t0, LocationCoverageState.COVERED),
            Row("background, fresh, approximate suffices", on, facts(), t0, LocationCoverageState.COVERED),
        ).forEach { r -> assertEquals(r.name, r.want, LocationCoverage.derive(r.c, r.f, r.now)) }
    }

    @Test fun derive_approximateOnlyAppearsOnlyWhenPreciseIsWanted() {
        assertEquals(LocationCoverageState.APPROXIMATE_ONLY, LocationCoverage.derive(on, facts(), t0, preciseWanted = true))
        assertEquals(LocationCoverageState.COVERED, LocationCoverage.derive(on, facts(precision = GrantedPrecision.PRECISE), t0, preciseWanted = true))
    }

    @Test fun missingIsNeverQuiet_onlyCoveredStatesMayAssertAbsence() {
        val may = LocationCoverageState.values().filter { it.mayAssertAbsence }.toSet()
        assertEquals(setOf(LocationCoverageState.COVERED, LocationCoverageState.APPROXIMATE_ONLY), may)
        LocationCoverageState.values().filter { it !in may }.forEach { assertTrue(it.name, it.freeze != CoverageState.COVERED) }
    }

    @Test fun freezeMapping_table() {
        mapOf(
            LocationCoverageState.COVERED to CoverageState.COVERED,
            LocationCoverageState.APPROXIMATE_ONLY to CoverageState.COVERED,
            LocationCoverageState.FOREGROUND_ONLY to CoverageState.NOT_OBSERVED,
            LocationCoverageState.NOT_PERMITTED to CoverageState.NOT_PERMITTED,
            LocationCoverageState.REVOKED to CoverageState.NOT_PERMITTED,
            LocationCoverageState.OFF_BY_USER to CoverageState.NOT_PERMITTED,
            LocationCoverageState.PROVIDER_OFF to CoverageState.SOURCE_UNAVAILABLE,
            LocationCoverageState.POWER_LIMITED to CoverageState.DELAYED,
            LocationCoverageState.DEVICE_OFF_OR_REBOOT_GAP to CoverageState.NOT_OBSERVED,
            LocationCoverageState.NOT_OBSERVED to CoverageState.NOT_OBSERVED,
            LocationCoverageState.UNKNOWN to CoverageState.UNKNOWN,
        ).forEach { (s, f) -> assertEquals(s.name, f, s.freeze) }
    }

    @Test fun reportedForAPeriod_worstWins_emptyIsUnknown() {
        assertEquals(LocationCoverageState.UNKNOWN, LocationCoverageState.reported(emptyList()))
        assertEquals(LocationCoverageState.COVERED, LocationCoverageState.reported(listOf(LocationCoverageState.COVERED)))
        assertEquals(LocationCoverageState.NOT_PERMITTED, LocationCoverageState.reported(listOf(LocationCoverageState.COVERED, LocationCoverageState.NOT_PERMITTED, LocationCoverageState.PROVIDER_OFF)))
        assertEquals(LocationCoverageState.PROVIDER_OFF, LocationCoverageState.reported(listOf(LocationCoverageState.COVERED, LocationCoverageState.PROVIDER_OFF, LocationCoverageState.NOT_OBSERVED)))
        assertEquals(LocationCoverageState.NOT_OBSERVED, LocationCoverageState.reported(listOf(LocationCoverageState.COVERED, LocationCoverageState.NOT_OBSERVED)))
        assertEquals(LocationCoverageState.APPROXIMATE_ONLY, LocationCoverageState.reported(listOf(LocationCoverageState.COVERED, LocationCoverageState.APPROXIMATE_ONLY)))
        // Consistent with the existing coverage layer's own precedence.
        val all = LocationCoverageState.values().toList()
        all.forEach { a -> all.forEach { b ->
            val mine = LocationCoverageState.reported(listOf(a, b)).freeze
            val freeze = CoverageState.reported(listOf(a.freeze, b.freeze))
            assertEquals("$a+$b", freeze, mine)
        } }
    }

    // ------------------------------------------------------------------ ingest: master switch, pause, permission, exclusions

    private fun ingestRig(): Pair<LocationIngest, () -> Int> {
        var n = 0
        return LocationIngest(PlaceEpisodeReducer(ids = { "e${++n}" })) to { n }
    }
    private fun fix(minute: Int, lat: Double = 12.345, lon: Double = 77.595) = LocationObservation(lat, lon, t0 + minute * min)

    private fun feedStay(ing: LocationIngest, c: LocationControls, f: (Int) -> LocationFacts, from: Int = 0, to: Int = 30): Pair<ReducerState, List<PlaceEpisode>> {
        var s = ReducerState.EMPTY
        val w = mutableListOf<PlaceEpisode>()
        var m = from
        while (m <= to) {
            val r = ing.ingest(s, fix(m), c, f(m), t0 + m * min)
            s = r.result.state; w += r.result.writes; m += 5
        }
        return s to w
    }

    @Test fun masterSwitchOff_writesNothing_andReadsNothing() {
        val (ing, _) = ingestRig()
        val (state, writes) = feedStay(ing, LocationControls(masterSwitchOn = false), { facts() })
        assertTrue(writes.isEmpty())
        assertTrue(state.isIdle)
        val r = ing.ingest(ReducerState.EMPTY, fix(0), LocationControls(), facts(), t0)
        assertTrue(r.blocked)
        assertEquals(LocationCoverageState.OFF_BY_USER, r.coverage)
    }

    @Test fun masterSwitchOn_recordsAStay() {
        val (ing, _) = ingestRig()
        val (state, writes) = feedStay(ing, on, { facts(last = it.let { m -> t0 + (m - 5) * min }) })
        assertTrue(writes.isNotEmpty())
        assertEquals(EpisodeState.OPEN, state.openEpisode!!.state)
    }

    @Test fun switchingOffMidStay_closesAtTheLastObservation_andNothingMoreIsWritten() {
        val (ing, _) = ingestRig()
        var s = ReducerState.EMPTY
        listOf(0, 5, 10, 15, 20, 25).forEach { m -> s = ing.ingest(s, fix(m), on, facts(last = t0 + (m - 5) * min), t0 + m * min).result.state }
        val off = ing.ingest(s, fix(30), LocationControls(masterSwitchOn = false), facts(), t0 + 30 * min)
        assertTrue(off.blocked)
        val closed = off.result.writes.single()
        assertEquals(EpisodeState.INTERRUPTED, closed.state)
        assertEquals(TimeBucket.of(t0 + 25 * min), closed.departedBucket)
        val later = ing.ingest(off.result.state, fix(35), LocationControls(masterSwitchOn = false), facts(), t0 + 35 * min)
        assertTrue(later.result.writes.isEmpty())
    }

    @Test fun pause_stopsReading_thenResumesAfterItEnds() {
        val (ing, _) = ingestRig()
        val paused = on.copy(pausedUntilMillis = LocationControls.pausedForOneHour(t0))
        val r = ing.ingest(ReducerState.EMPTY, fix(10), paused, facts(), t0 + 10 * min)
        assertTrue(r.blocked)
        val resumed = ing.ingest(ReducerState.EMPTY, fix(61), paused, facts(), t0 + 61 * min)
        assertFalse(resumed.blocked)
    }

    @Test fun pauseUntilTomorrow_isTheStartOfTheNextLocalDay() {
        val ist = ZoneId.of("Asia/Kolkata")
        val now = Instant.parse("2026-10-24T20:00:00Z").toEpochMilli() // 01:30 on the 25th in India
        val until = LocationControls.pausedUntilTomorrow(now, ist)
        assertEquals(Instant.parse("2026-10-25T18:30:00Z").toEpochMilli(), until) // 00:00 on the 26th in India
        val utc = LocationControls.pausedUntilTomorrow(now, ZoneId.of("UTC"))
        assertEquals(Instant.parse("2026-10-25T00:00:00Z").toEpochMilli(), utc)
    }

    @Test fun permissionStates_blockOrAllow_table() {
        val (ing, _) = ingestRig()
        data class Row(val name: String, val f: LocationFacts, val blocked: Boolean)
        listOf(
            Row("never asked", facts(PermissionState.NEVER_ASKED), true),
            Row("denied", facts(PermissionState.DENIED), true),
            Row("revoked", facts(PermissionState.REVOKED), true),
            Row("provider off", facts(provider = false), true),
            Row("battery saver", facts(power = true), true),
            Row("unknown facts fail closed", facts(provider = null), true),
            Row("while in use, app visible", facts(PermissionState.WHILE_IN_USE, fg = true), false),
            Row("while in use, app in background", facts(PermissionState.WHILE_IN_USE, fg = false), true),
            Row("background grant, app in background", facts(PermissionState.BACKGROUND, fg = false), false),
            Row("reboot gap still reads (fresh start)", facts(reboot = true), false),
        ).forEach { r -> assertEquals(r.name, r.blocked, ing.ingest(ReducerState.EMPTY, fix(0), on, r.f, t0).blocked) }
    }

    @Test fun revokedWhileAnEpisodeIsOpen_closesItInterrupted_neverExtended() {
        val (ing, _) = ingestRig()
        var s = ReducerState.EMPTY
        listOf(0, 10, 20, 30).forEach { m -> s = ing.ingest(s, fix(m), on, facts(last = t0 + (m - 10) * min), t0 + m * min).result.state }
        val r = ing.ingest(s, fix(40), on, facts(PermissionState.REVOKED), t0 + 40 * min)
        assertEquals(EpisodeState.INTERRUPTED, r.result.writes.single().state)
        assertEquals(TimeBucket.of(t0 + 30 * min), r.result.writes.single().departedBucket)
        assertEquals(LocationCoverageState.REVOKED, r.coverage)
    }

    @Test fun rebootGap_closesTheOldStay_beforeTheFreshFix() {
        val (ing, _) = ingestRig()
        var s = ReducerState.EMPTY
        listOf(0, 10, 20, 30).forEach { m -> s = ing.ingest(s, fix(m), on, facts(last = t0 + (m - 10) * min), t0 + m * min).result.state }
        val r = ing.ingest(s, fix(35), on, facts(reboot = true), t0 + 35 * min)
        assertFalse(r.blocked)
        assertEquals(EpisodeState.INTERRUPTED, r.result.writes.first().state)
        assertEquals(LocationCoverageState.DEVICE_OFF_OR_REBOOT_GAP, r.coverage)
    }

    @Test fun exclusion_neverWrites_andRemovesNothingByItself_andOpenWorkInTheCellIsDropped() {
        val (ing, _) = ingestRig()
        val a = PlaceCell.fromDegrees(12.345, 77.595)!!
        // a stay begins before the exclusion exists
        var s = ReducerState.EMPTY
        listOf(0, 10, 20).forEach { m -> s = ing.ingest(s, fix(m), on, facts(last = t0 + (m - 10) * min), t0 + m * min).result.state }
        assertTrue(s.openEpisode != null)
        val excl = on.copy(exclusions = setOf(a))
        listOf(25, 30, 40, 50).forEach { m ->
            val r = ing.ingest(s, fix(m), excl, facts(last = t0 + (m - 5) * min), t0 + m * min)
            assertTrue("no write for an excluded cell at $m", r.result.writes.isEmpty())
            s = r.result.state
        }
        assertTrue(s.isIdle)
        assertNull(s.openEpisode)
    }

    @Test fun exclusion_alsoStopsFlickerUpdatesOfAnOpenEpisodeInThatCell() {
        val reducer = PlaceEpisodeReducer(ids = { "x" })
        val a = PlaceCell.fromDegrees(12.345, 77.595)!!
        var s = ReducerState.EMPTY
        listOf(0, 10, 20).forEach { m -> s = reducer.step(s, ReducerInput.Observation(fix(m))).state }
        // neighbouring cell observation arrives after the user excluded the stay's cell
        val r = reducer.step(s, ReducerInput.Observation(fix(25, 12.355, 77.595)), setOf(a))
        assertTrue(r.writes.isEmpty())
        assertNull("the excluded stay is gone; only a fresh candidate for the neighbouring cell may begin", r.state.openEpisode)
    }
}
