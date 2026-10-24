package com.riyo.app.domain.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** Owner Q4/Q5/Q6 (24 Oct): "Don't record here" covers the cell plus its ring of 8; Delete history keeps protections; switch off closes at last reading. */
class ExclusionRingTest {

    private val t0 = Instant.parse("2026-10-24T10:00:00Z").toEpochMilli()
    private val min = 60_000L
    private val centre = PlaceCell(1234, 7759)
    private val excl = setOf(centre)

    private fun deg(c: PlaceCell, dLat: Int = 0, dLon: Int = 0) = (c.latHundredths + dLat) / 100.0 + 0.005 to (c.lonHundredths + dLon) / 100.0 + 0.005
    private fun fix(m: Int, p: Pair<Double, Double>) = LocationObservation(p.first, p.second, t0 + m * min)
    private val reducer get() = PlaceEpisodeReducer(ids = { "e" })

    @Test fun ring_isCentrePlusEightNeighbours() {
        val r = centre.ring()
        assertEquals(9, r.size)
        for (a in -1..1) for (b in -1..1) assertTrue("$a,$b", PlaceCell(1234 + a, 7759 + b) in r)
    }

    @Test fun ring_coversCentre_fourEdges_fourDiagonals_butNotTwoStepsAway() {
        val covered = listOf(0 to 0, 1 to 0, -1 to 0, 0 to 1, 0 to -1, 1 to 1, 1 to -1, -1 to 1, -1 to -1)
        covered.forEach { (a, b) -> assertTrue("$a,$b", ExclusionRing.covers(excl, PlaceCell(1234 + a, 7759 + b))) }
        listOf(2 to 0, -2 to 0, 0 to 2, 0 to -2, 2 to 2, 2 to -1, -1 to 2, 3 to 3).forEach { (a, b) ->
            assertFalse("$a,$b", ExclusionRing.covers(excl, PlaceCell(1234 + a, 7759 + b)))
        }
    }

    @Test fun ring_agreesWithAdjacencyMaths_everywhereOnAGrid() {
        for (a in -3..3) for (b in -3..3) {
            val other = PlaceCell(1234 + a, 7759 + b)
            assertEquals("$a,$b", other in centre.ring(), centre.isWithinOneStep(other))
        }
    }

    @Test fun ring_wrapsAtTheDateLine_bothWays() {
        val east = PlaceCell(0, PlaceCell.LON_MAX)
        assertTrue(PlaceCell(0, PlaceCell.LON_MIN) in east.ring())
        assertTrue(PlaceCell(1, PlaceCell.LON_MIN) in east.ring())
        val west = PlaceCell(0, PlaceCell.LON_MIN)
        assertTrue(PlaceCell(-1, PlaceCell.LON_MAX) in west.ring())
        assertEquals(9, east.ring().size)
        assertTrue(ExclusionRing.covers(setOf(east), PlaceCell(0, PlaceCell.LON_MIN)))
        assertFalse(ExclusionRing.covers(setOf(east), PlaceCell(0, PlaceCell.LON_MIN + 1)))
    }

    @Test fun ring_atThePoles_hasOnlyTheCellsThatExist() {
        val north = PlaceCell(PlaceCell.LAT_MAX, 0)
        assertEquals(6, north.ring().size)
        assertTrue(north.ring().all { it.latHundredths <= PlaceCell.LAT_MAX })
        val south = PlaceCell(PlaceCell.LAT_MIN, 0)
        assertEquals(6, south.ring().size)
    }

    // ------------------------------------------------------------------ reducer behaviour

    @Test fun readingsInAnyRingCell_areNeverRecorded() {
        for (a in -1..1) for (b in -1..1) {
            var s = ReducerState.EMPTY
            val writes = mutableListOf<PlaceEpisode>()
            for (m in 0..60 step 10) {
                val r = reducer.step(s, ReducerInput.Observation(fix(m, deg(centre, a, b))), excl)
                s = r.state; writes += r.writes
                assertEquals(RejectReason.EXCLUDED_AREA, r.rejected)
            }
            assertTrue("$a,$b", writes.isEmpty())
            assertTrue(s.isIdle)
        }
    }

    @Test fun twoStepsAway_isRecordedNormally() {
        var s = ReducerState.EMPTY
        val writes = mutableListOf<PlaceEpisode>()
        for (m in 0..30 step 10) { val r = reducer.step(s, ReducerInput.Observation(fix(m, deg(centre, 2, 0))), excl); s = r.state; writes += r.writes }
        assertTrue(writes.isNotEmpty())
    }

    @Test fun movement_outsideToRingToCentreAndBack_neverRecordsInsideAndClosesAtLastOutsideReading() {
        val far = deg(centre, 5, 5)     // well outside
        val edge = deg(centre, 2, 0)    // outside, two steps
        val inRing = deg(centre, 1, 0)  // inside the ring
        var s = ReducerState.EMPTY
        val writes = mutableListOf<PlaceEpisode>()
        fun obs(m: Int, p: Pair<Double, Double>): RejectReason? { val r = reducer.step(s, ReducerInput.Observation(fix(m, p)), excl); s = r.state; writes += r.writes; return r.rejected }
        // a stay two steps away (outside the ring), reaching minimum dwell
        obs(0, edge); obs(10, edge); obs(20, edge); obs(30, edge)
        assertEquals(EpisodeState.OPEN, writes.last().state)
        // drifting into the ring: closed INTERRUPTED at the last reading outside; nothing new kept
        assertEquals(RejectReason.EXCLUDED_AREA, obs(35, inRing))
        val closed = writes.last()
        assertEquals(EpisodeState.INTERRUPTED, closed.state)
        assertEquals(TimeBucket.of(t0 + 30 * min), closed.departedBucket)
        val before = writes.size
        assertEquals(RejectReason.EXCLUDED_AREA, obs(40, deg(centre)))
        assertEquals(RejectReason.EXCLUDED_AREA, obs(45, inRing))
        assertEquals(before, writes.size)
        // back out: a fresh stay may begin, and is a new episode
        obs(50, far); obs(60, far); obs(70, far)
        assertTrue(writes.size > before)
        assertEquals(far.let { PlaceCell.fromDegrees(it.first, it.second) }, writes.last().cell)
        assertEquals(EpisodeState.OPEN, writes.last().state)
    }

    @Test fun openEpisodeWhoseCellFallsInANewRing_isDroppedWithoutAWrite() {
        val near = deg(centre, 1, 1)
        var s = ReducerState.EMPTY
        listOf(0, 10, 20, 30).forEach { s = reducer.step(s, ReducerInput.Observation(fix(it, near))).state }
        assertTrue(s.openEpisode != null)
        val r = reducer.step(s, ReducerInput.Observation(fix(40, deg(centre, 4, 4))), excl)
        assertTrue(r.writes.isEmpty() || r.writes.none { ExclusionRing.covers(excl, it.cell) })
        assertNull(r.state.openEpisode?.takeIf { ExclusionRing.covers(excl, it.cell) })
    }

    @Test fun exclusionPersistsAcrossRestore() {
        // an episode outside the ring was open at "process death"; exclusions come back from storage as centre cells only
        val outside = PlaceEpisode("p", PlaceCell(1300, 7800), TimeBucket.of(t0), TimeBucket.of(t0 + 30 * min), null, EpisodeState.OPEN,
            AccuracyClass.COARSE, LocationSourceKind.LOCATION_COARSE)
        val stored = LocationSnapshot(exclusions = excl, episodes = listOf(outside))
        val controls = LocationControls(masterSwitchOn = true, exclusions = stored.exclusions)
        var s = ReducerState.restore(outside)
        val r = reducer.step(s, ReducerInput.Observation(fix(40, deg(centre, 1, -1))), controls.exclusions)
        assertEquals("ring still excluded after restore", RejectReason.EXCLUDED_AREA, r.rejected)
        assertEquals(EpisodeState.INTERRUPTED, r.writes.single().state)
        assertEquals(outside.lastSeenBucket, r.writes.single().departedBucket)
        s = ReducerState.restore(outside)
        // and a restored episode that lies inside the ring is dropped silently
        val inside = outside.copy(cell = PlaceCell(1235, 7760))
        val r2 = reducer.step(ReducerState.restore(inside), ReducerInput.Observation(fix(40, deg(PlaceCell(2000, 2000)))), excl)
        assertTrue(r2.writes.isEmpty())
    }

    @Test fun removingTheExclusion_liftsTheWholeArea() {
        val snap = LocationActions.excludePlace(LocationSnapshot(), centre)
        assertEquals(setOf(centre), snap.exclusions) // stored as the centre only
        val lifted = LocationActions.allowPlace(snap, centre)
        assertTrue(lifted.exclusions.isEmpty())
        var s = ReducerState.EMPTY
        val writes = mutableListOf<PlaceEpisode>()
        for (m in 0..30 step 10) { val r = reducer.step(s, ReducerInput.Observation(fix(m, deg(centre, 1, 1))), lifted.exclusions); s = r.state; writes += r.writes }
        assertTrue(writes.isNotEmpty())
    }

    // ------------------------------------------------------------------ Q4: switch off / pause mid-visit

    @Test fun q4_switchOffOrPauseMidVisit_closesAtLastReading_neverExtends() {
        val facts = LocationFacts(PermissionState.BACKGROUND, GrantedPrecision.APPROXIMATE, true, false, true, false, null)
        listOf(
            LocationControls(masterSwitchOn = false),
            LocationControls(masterSwitchOn = true, pausedUntilMillis = t0 + 600 * min),
        ).forEach { off ->
            val ing = LocationIngest(reducer)
            var s = ReducerState.EMPTY
            for (m in listOf(0, 10, 20, 30)) s = ing.ingest(s, fix(m, deg(PlaceCell(2000, 2000))), LocationControls(masterSwitchOn = true), facts, t0 + m * min).result.state
            val r = ing.ingest(s, fix(95, deg(PlaceCell(2000, 2000))), off, facts, t0 + 95 * min)
            val closed = r.result.writes.single()
            assertEquals(EpisodeState.INTERRUPTED, closed.state)
            assertEquals(TimeBucket.of(t0 + 30 * min), closed.departedBucket)
            assertEquals(closed.lastSeenBucket, closed.departedBucket)
        }
    }

    // ------------------------------------------------------------------ Q5: what each control clears

    private fun full() = LocationSnapshot(
        episodes = listOf(PlaceEpisode("1", PlaceCell(9, 9), TimeBucket(10), TimeBucket(12), TimeBucket(12), EpisodeState.CLOSED, AccuracyClass.COARSE, LocationSourceKind.LOCATION_COARSE)),
        labels = listOf(PlaceLabel.typed("L", PlaceCell(9, 9), "Gym")),
        exclusions = excl, hidden = setOf(PlaceCell(7, 7)),
        coverageDays = listOf(CoverageDay(LocalDate.of(2026, 10, 23), LocationCoverageState.COVERED)),
    )

    @Test fun deleteHistory_clearsVisitsOnly_keepsLabelsExclusionsHiddenAndCoverageDays() {
        val out = LocationActions.deleteHistory(full())
        assertTrue(out.episodes.isEmpty())
        assertEquals(full().labels, out.labels)
        assertEquals(full().exclusions, out.exclusions)
        assertEquals(full().hidden, out.hidden)
        assertEquals(full().coverageDays, out.coverageDays)
    }

    @Test fun deleteAllLocationData_andEraseEverything_areTheSeparateFullWipe() {
        assertTrue(LocationActions.deleteAllLocationData(full()).isEmpty)
        assertTrue(LocationActions.eraseEverything(full()).isEmpty)
    }

    // ------------------------------------------------------------------ nothing printable carries a place

    @Test fun noCellOrCoordinateInAnyTextForm() {
        val c = PlaceCell(1234, 7759)
        val texts = listOf(
            c.toString(), CellObservation(c, 5L, LocationSourceKind.LOCATION_COARSE).toString(), LocationObservation(12.34, 77.59, 1L).toString(),
            LocationControls(true, null, setOf(c)).toString(), LocationSnapshot(exclusions = setOf(c), hidden = setOf(c)).toString(),
            PlaceEpisode("x", c, TimeBucket(1), TimeBucket(1), null, EpisodeState.OPEN, AccuracyClass.COARSE, LocationSourceKind.LOCATION_COARSE).toString(),
            PlaceLabel.picked("l", c, PlaceCategory.GYM).toString(), PlaceListItem(c, PlaceName.Unlabelled, emptyList()).let { it.name.toString() },
        )
        texts.forEach { t -> assertFalse(t, t.contains("1234") || t.contains("7759") || t.contains("12.3") || t.contains("77.5")) }
    }
}
