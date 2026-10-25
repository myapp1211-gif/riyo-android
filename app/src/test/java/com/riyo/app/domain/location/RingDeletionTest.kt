package com.riyo.app.domain.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** Owner decision 25 Oct: "Don't record here" deletes earlier visits in the centre cell AND the 8 ring cells; nothing else. */
class RingDeletionTest {

    private val t0 = Instant.parse("2026-10-24T10:00:00Z").toEpochMilli()
    private val min = 60_000L
    private val centre = PlaceCell(1234, 7759)

    private fun visit(id: String, c: PlaceCell, state: EpisodeState = EpisodeState.CLOSED, label: String? = null): PlaceEpisode {
        val b = TimeBucket.of(t0)
        return PlaceEpisode(id, c, b, b, if (state == EpisodeState.OPEN) null else b, state, AccuracyClass.COARSE, LocationSourceKind.LOCATION_COARSE, label)
    }

    private val ringOffsets = listOf(0 to 0, 1 to 0, -1 to 0, 0 to 1, 0 to -1, 1 to 1, 1 to -1, -1 to 1, -1 to -1)
    private val farOffsets = listOf(2 to 0, -2 to 0, 0 to 2, 0 to -2, 2 to 2, -2 to -2, 2 to -1, 3 to 3)

    private fun snap(extra: List<PlaceEpisode> = emptyList()): LocationSnapshot {
        val ring = ringOffsets.mapIndexed { i, (a, b) -> visit("r$i", PlaceCell(1234 + a, 7759 + b)) }
        val far = farOffsets.mapIndexed { i, (a, b) -> visit("f$i", PlaceCell(1234 + a, 7759 + b)) }
        return LocationSnapshot(
            episodes = ring + far + extra,
            labels = listOf(PlaceLabel.typed("L", centre, "Gym"), PlaceLabel.typed("L2", PlaceCell(1235, 7759), "Cafe")),
            exclusions = setOf(PlaceCell(1, 1)),
            hidden = setOf(centre, PlaceCell(1233, 7758), PlaceCell(50, 50)),
            coverageDays = listOf(CoverageDay(LocalDate.of(2026, 10, 23), LocationCoverageState.COVERED)),
        )
    }

    @Test fun centreAndEachOfTheEightSurroundingCells_losePreviousVisits() {
        ringOffsets.forEachIndexed { i, (a, b) ->
            val out = LocationActions.excludePlace(snap(), centre)
            assertTrue("offset $a,$b (r$i)", out.episodes.none { it.id == "r$i" })
        }
        assertEquals(farOffsets.size, LocationActions.excludePlace(snap(), centre).episodes.size)
    }

    @Test fun visitsTwoStepsAway_areNotDeleted() {
        val out = LocationActions.excludePlace(snap(), centre)
        assertEquals(farOffsets.indices.map { "f$it" }, out.episodes.map { it.id })
    }

    @Test fun labelsHiddenFlagsExclusionConfigAndCoverageDays_arePreserved() {
        val before = snap()
        val out = LocationActions.excludePlace(before, centre)
        assertEquals("labels, including those on ring cells", before.labels, out.labels)
        assertEquals("hidden flags, including the centre's", before.hidden, out.hidden)
        assertEquals(before.coverageDays, out.coverageDays)
        assertEquals(before.exclusions + centre, out.exclusions)
    }

    @Test fun openRowsInTheRing_areDeletedToo() {
        val out = LocationActions.excludePlace(snap(listOf(visit("o1", PlaceCell(1233, 7760), EpisodeState.OPEN), visit("o2", PlaceCell(1240, 7770), EpisodeState.OPEN))), centre)
        assertNull(out.episodes.firstOrNull { it.id == "o1" })
        assertTrue(out.episodes.any { it.id == "o2" })
    }

    @Test fun expandingAnExclusionToANeighbour_deletesThatNewRingToo() {
        val first = LocationActions.excludePlace(snap(), centre)
        val east = PlaceCell(1234, 7761) // two steps from centre; its ring reaches 7760..7762
        val seed = first.copy(episodes = first.episodes + visit("e1", PlaceCell(1234, 7762)) + visit("e2", PlaceCell(1234, 7763)))
        val out = LocationActions.excludePlace(seed, east)
        assertTrue(out.episodes.none { it.id == "e1" })
        assertTrue(out.episodes.any { it.id == "e2" })
        assertEquals(setOf(PlaceCell(1, 1), centre, east), out.exclusions)
    }

    @Test fun dateLine_andPole_ringsDeleteAcrossTheWrap() {
        val east = PlaceCell(0, PlaceCell.LON_MAX)
        val s = LocationSnapshot(episodes = listOf(visit("w", PlaceCell(1, PlaceCell.LON_MIN)), visit("x", PlaceCell(0, PlaceCell.LON_MIN + 1))))
        assertEquals(listOf("x"), LocationActions.excludePlace(s, east).episodes.map { it.id })
        val pole = PlaceCell(PlaceCell.LAT_MAX, 0)
        val p = LocationSnapshot(episodes = listOf(visit("n", PlaceCell(PlaceCell.LAT_MAX - 1, 1)), visit("m", PlaceCell(PlaceCell.LAT_MAX - 2, 0))))
        assertEquals(listOf("m"), LocationActions.excludePlace(p, pole).episodes.map { it.id })
    }

    @Test fun removingTheExclusion_doesNotResurrectDeletedVisits() {
        val out = LocationActions.allowPlace(LocationActions.excludePlace(snap(), centre), centre)
        assertTrue(centre !in out.exclusions)
        assertEquals(farOffsets.size, out.episodes.size)
        assertTrue(out.episodes.none { it.id.startsWith("r") })
    }

    @Test fun deleteHistory_andDeleteAll_areUnchanged() {
        val x = LocationActions.excludePlace(snap(), centre)
        val h = LocationActions.deleteHistory(x)
        assertTrue(h.episodes.isEmpty())
        assertEquals(x.labels, h.labels); assertEquals(x.exclusions, h.exclusions); assertEquals(x.hidden, h.hidden); assertEquals(x.coverageDays, h.coverageDays)
        assertTrue(LocationActions.deleteAllLocationData(x).isEmpty)
        assertTrue(LocationActions.eraseEverything(x).isEmpty)
    }

    // ------------------------------------------------------------------ future readings (reducer), unchanged but pinned with the new store

    private fun deg(c: PlaceCell, a: Int = 0, b: Int = 0) = (c.latHundredths + a) / 100.0 + 0.005 to (c.lonHundredths + b) / 100.0 + 0.005
    private fun fix(m: Int, p: Pair<Double, Double>) = LocationObservation(p.first, p.second, t0 + m * min)
    private val reducer get() = PlaceEpisodeReducer(ids = { "e" })

    @Test fun futureReadings_inCentreOrAnyRingCell_areDiscarded_butNotTwoStepsAway() {
        val excl = LocationActions.excludePlace(snap(), centre).exclusions
        ringOffsets.forEach { (a, b) ->
            val r = reducer.step(ReducerState.EMPTY, ReducerInput.Observation(fix(0, deg(centre, a, b))), excl)
            assertEquals("$a,$b", RejectReason.EXCLUDED_AREA, r.rejected)
        }
        farOffsets.forEach { (a, b) ->
            val r = reducer.step(ReducerState.EMPTY, ReducerInput.Observation(fix(0, deg(centre, a, b))), excl)
            assertNull("$a,$b", r.rejected)
        }
    }

    @Test fun openOrPendingWork_inTheRing_isDropped_afterExclusion() {
        val near = deg(centre, 1, -1)
        var s = ReducerState.EMPTY
        listOf(0, 10, 20, 30).forEach { s = reducer.step(s, ReducerInput.Observation(fix(it, near))).state }
        assertTrue(s.openEpisode != null)
        val excl = setOf(centre)
        val r = reducer.step(s, ReducerInput.Observation(fix(40, deg(centre, 6, 6))), excl)
        assertTrue(r.writes.isEmpty())
        assertNull(r.state.openEpisode?.takeIf { ExclusionRing.covers(excl, it.cell) })
        // pending (not yet an episode)
        val pend = reducer.step(ReducerState.EMPTY, ReducerInput.Observation(fix(0, near))).state
        val r2 = reducer.step(pend, ReducerInput.Observation(fix(12, deg(centre, 7, 7))), excl)
        assertTrue(r2.writes.isEmpty())
    }

    @Test fun boundaryMovement_outsideRingCentreAndBack() {
        val excl = setOf(centre)
        var s = ReducerState.EMPTY
        val writes = mutableListOf<PlaceEpisode>()
        fun obs(m: Int, p: Pair<Double, Double>) { val r = reducer.step(s, ReducerInput.Observation(fix(m, p)), excl); s = r.state; writes += r.writes }
        listOf(0, 10, 20, 30).forEach { obs(it, deg(centre, 2, 0)) }
        val kept = writes.size
        obs(35, deg(centre, 1, 0)); obs(40, deg(centre)); obs(50, deg(centre, -1, -1))
        assertEquals("closing write only", kept + 1, writes.size)
        assertEquals(EpisodeState.INTERRUPTED, writes.last().state)
        assertTrue(writes.none { ExclusionRing.covers(excl, it.cell) })
        listOf(60, 70, 80, 90).forEach { obs(it, deg(centre, -2, 0)) }
        assertEquals(PlaceCell(1232, 7759), writes.last().cell)
    }

    @Test fun exclusionPersistsAcrossRestore_asTheCentreCellOnly() {
        val stored = LocationActions.excludePlace(snap(), centre)
        assertEquals(setOf(PlaceCell(1, 1), centre), stored.exclusions) // the ring is derived, not stored
        val persistedOpen = visit("p", PlaceCell(1240, 7770), EpisodeState.OPEN)
        val r = reducer.step(ReducerState.restore(persistedOpen), ReducerInput.Observation(fix(30, deg(centre, 1, 1))), stored.exclusions)
        assertEquals(RejectReason.EXCLUDED_AREA, r.rejected)
        assertEquals(EpisodeState.INTERRUPTED, r.writes.single().state)
        assertFalse(r.writes.any { ExclusionRing.covers(stored.exclusions, it.cell) })
    }
}
