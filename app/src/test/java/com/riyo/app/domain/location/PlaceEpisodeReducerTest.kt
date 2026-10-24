package com.riyo.app.domain.location

import com.riyo.app.evidence.Provenance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * A23 section 8 (pure): the episode state machine with synthetic fixes. Time is a plain number of minutes after a fixed
 * start (10:00 UTC on 24 Oct 2026); nothing reads a clock.
 */
class PlaceEpisodeReducerTest {

    private val t0 = Instant.parse("2026-10-24T10:00:00Z").toEpochMilli()

    // Cells (latitude, longitude in degrees): A and A2 are the same cell, B is one step from A, C/D/E/F are far away.
    private val A = 12.345 to 77.595 // cell 1234,7759
    private val A2 = 12.349 to 77.599
    private val B = 12.355 to 77.595 // cell 1235,7759 : one step from A
    private val C = 12.505 to 77.805
    private val D = 12.705 to 78.005
    private val E = 12.905 to 78.205
    private val F = 13.105 to 78.405

    private class Ids : EpisodeIdSource { var n = 0; override fun next() = "ep-${++n}" }

    private class Run(val reducer: PlaceEpisodeReducer, val t0: Long) {
        var state = ReducerState.EMPTY
        val writes = mutableListOf<PlaceEpisode>()
        val rejects = mutableListOf<RejectReason?>()
        fun at(minute: Int, p: Pair<Double, Double>, excl: Set<PlaceCell> = emptySet(), src: LocationSourceKind = LocationSourceKind.LOCATION_COARSE): Run =
            feed(ReducerInput.Observation(LocationObservation(p.first, p.second, t0 + minute * 60_000L, src)), excl)
        fun gap(minute: Int, why: GapReason = GapReason.UNKNOWN): Run = feed(ReducerInput.Gap(t0 + minute * 60_000L, why), emptySet())
        private fun feed(i: ReducerInput, excl: Set<PlaceCell>): Run {
            val r = reducer.step(state, i, excl); state = r.state; writes += r.writes; rejects += r.rejected; return this
        }
        val last get() = writes.lastOrNull()
    }

    private fun run(rules: EpisodeRules = EpisodeRules()) = Run(PlaceEpisodeReducer(rules, Ids()), t0)

    // ------------------------------------------------------------------ arrival

    @Test fun arrival_needsTwoInCellObservationsAtLeastTenMinutesApart_table() {
        data class Row(val name: String, val obs: List<Pair<Int, Pair<Double, Double>>>, val opens: Boolean)
        listOf(
            Row("single fix", listOf(0 to A), false),
            Row("two fixes 9 min apart", listOf(0 to A, 9 to A), false),
            Row("two fixes 10 min apart", listOf(0 to A, 10 to A), true),
            Row("same cell different points", listOf(0 to A, 10 to A2), true),
            Row("three fixes 4 min apart (span reaches 10 on the third)", listOf(0 to A, 4 to A, 8 to A, 12 to A), true),
            Row("another cell between resets", listOf(0 to A, 5 to C, 12 to A), false),
            Row("adjacent cell does NOT help before arrival (smoothing is for open episodes only)", listOf(0 to A, 12 to B), false),
        ).forEach { r ->
            val x = run()
            r.obs.forEach { (m, p) -> x.at(m, p) }
            assertEquals(r.name, r.opens, x.state.openEpisode != null)
            val ep = x.state.openEpisode
            if (r.opens) {
                assertEquals(r.name, EpisodeState.OPEN, ep!!.state)
                assertEquals("arrival is the first observation in the cell", TimeBucket.of(t0 + r.obs.first().first * 60_000L), ep.arrivedBucket)
            }
        }
    }

    @Test fun arrival_bucketIsTheFirstObservationRoundedDown() {
        val x = run().at(7, A).at(20, A)
        assertEquals(TimeBucket.of(t0 + 7 * 60_000L), x.state.openEpisode!!.arrivedBucket)
        assertEquals(TimeBucket.of(t0).index, x.state.openEpisode!!.arrivedBucket.index) // 10:07 -> 10:00
    }

    // ------------------------------------------------------------------ dwell and writes

    @Test fun briefStay_isNeverWritten_evenWhenItArrives() {
        val x = run().at(0, A).at(10, A).at(19, A).at(24, C).at(29, C) // 19 minutes in A then gone
        assertTrue("no record at all for a stay under 20 minutes", x.writes.isEmpty())
    }

    @Test fun dwell_firstWriteAtTwentyMinutes_notBefore() {
        val x = run().at(0, A).at(10, A).at(19, A)
        assertTrue(x.writes.isEmpty())
        x.at(20, A)
        assertEquals(1, x.writes.size)
        assertEquals(EpisodeState.OPEN, x.last!!.state)
        assertNull(x.last!!.departedBucket)
    }

    @Test fun dwell_updatesOnlyWhenTheLastSeenBucketMoves() {
        val x = run().at(0, A).at(10, A).at(20, A) // write 1 (bucket 10:15)
        x.at(21, A).at(22, A)                       // still bucket 10:15: no write
        assertEquals(1, x.writes.size)
        x.at(30, A)                                 // bucket 10:30
        assertEquals(2, x.writes.size)
        assertEquals(TimeBucket.of(t0 + 30 * 60_000L), x.last!!.lastSeenBucket)
    }

    @Test fun departure_needsTwoConsecutiveOutsideObservations_andEndsAtLastSeenInside() {
        val x = run().at(0, A).at(10, A).at(20, A).at(30, A) // in A until 10:30
        x.at(35, C)                                           // one outside: still open
        assertEquals(EpisodeState.OPEN, x.last!!.state)
        x.at(40, C)                                           // second outside: departed
        val done = x.last!!
        assertEquals(EpisodeState.CLOSED, done.state)
        assertEquals("ends where it was last seen, not at the first outside fix", TimeBucket.of(t0 + 30 * 60_000L), done.departedBucket)
        assertEquals(done.lastSeenBucket, done.departedBucket)
        assertNull(x.state.openEpisode)
    }

    @Test fun departure_aSingleOutsideBlipDoesNotEndTheStay() {
        val x = run().at(0, A).at(10, A).at(20, A).at(25, C).at(30, A).at(40, A)
        assertEquals(EpisodeState.OPEN, x.state.openEpisode!!.state)
        assertTrue(x.writes.all { it.state == EpisodeState.OPEN })
    }

    @Test fun departure_twoNonConsecutiveOutsideBlipsDoNotEndTheStay() {
        val x = run().at(0, A).at(10, A).at(20, A).at(25, C).at(30, A).at(35, D).at(40, A)
        assertEquals(EpisodeState.OPEN, x.state.openEpisode!!.state)
    }

    @Test fun arrivalElsewhere_afterDeparture_beginsAtTheFirstOutsideObservation() {
        val x = run().at(0, A).at(10, A).at(20, A).at(30, C).at(40, C).at(50, C)
        // C observed at 30, 40, 50: the departure at 40 hands both C fixes on, so C's arrival is 10:30.
        val c = x.state.openEpisode!!
        assertEquals(PlaceCell.fromDegrees(C.first, C.second), c.cell)
        assertEquals(TimeBucket.of(t0 + 30 * 60_000L), c.arrivedBucket)
        assertEquals("ep-2", c.id)
    }

    // ------------------------------------------------------------------ flicker, pass-through, commuting

    @Test fun flicker_adjacentCellCountsAsTheSamePlace_whileOpen() {
        val x = run().at(0, A).at(10, A).at(20, A).at(25, B).at(30, A).at(35, B).at(40, B)
        assertEquals(EpisodeState.OPEN, x.state.openEpisode!!.state)
        assertEquals("the episode keeps its original cell", PlaceCell.fromDegrees(A.first, A.second), x.state.openEpisode!!.cell)
        assertEquals(TimeBucket.of(t0 + 40 * 60_000L), x.state.openEpisode!!.lastSeenBucket)
    }

    @Test fun commuting_throughManyCells_leavesNothing() {
        val x = run()
        listOf(A, C, D, E, F, A, C, D).forEachIndexed { i, p -> x.at(i * 5, p) }
        assertTrue(x.writes.isEmpty())
        assertNull(x.state.openEpisode)
    }

    @Test fun passThrough_aSingleFixInACell_leavesNothing() {
        val x = run().at(0, A).at(5, C).at(10, D).at(15, E)
        assertTrue(x.writes.isEmpty())
    }

    @Test fun routineSuppression_repeatedBriefVisitsStayUnrecordedAndUnflagged() {
        // Eight 15-minute stops at the same place in a day: each is under the minimum, so none is kept and nothing counts them.
        val x = run()
        var m = 0
        repeat(8) { x.at(m, A).at(m + 10, A).at(m + 15, C).at(m + 20, C).also { m += 60 } }
        assertTrue(x.writes.isEmpty())
    }

    // ------------------------------------------------------------------ gaps

    @Test fun gap_explicit_closesAtLastObserved_flaggedInterrupted_neverExtended() {
        val x = run().at(0, A).at(10, A).at(20, A).at(30, A)
        x.gap(90, GapReason.PERMISSION_REVOKED)
        val done = x.last!!
        assertEquals(EpisodeState.INTERRUPTED, done.state)
        assertEquals(TimeBucket.of(t0 + 30 * 60_000L), done.departedBucket)
        assertEquals(30L, done.dwellMinutes)
        assertTrue(x.state.isIdle)
    }

    @Test fun gap_everyReasonClosesTheSameWay_table() {
        GapReason.values().forEach { why ->
            val x = run().at(0, A).at(10, A).at(20, A).gap(25, why)
            assertEquals(why.name, EpisodeState.INTERRUPTED, x.last!!.state)
            assertEquals(why.name, TimeBucket.of(t0 + 20 * 60_000L), x.last!!.departedBucket)
        }
    }

    @Test fun gap_silenceBetweenObservations_isAGap_notContinuedPresence() {
        // Foreground-only: the app was closed for hours and reopened in the same cell. The old stay is closed at 10:30.
        val x = run().at(0, A).at(10, A).at(20, A).at(30, A).at(300, A)
        val interrupted = x.writes.first { it.state == EpisodeState.INTERRUPTED }
        assertEquals(TimeBucket.of(t0 + 30 * 60_000L), interrupted.departedBucket)
        assertNull("the new observation begins a new candidate only", x.state.openEpisode)
        x.at(310, A).at(320, A)
        val fresh = x.writes.last()
        assertEquals("ep-2", fresh.id)
        assertEquals(TimeBucket.of(t0 + 300 * 60_000L), fresh.arrivedBucket)
    }

    @Test fun gap_beforeMinimumDwell_leavesNoRecord() {
        val x = run().at(0, A).at(10, A).gap(15)
        assertTrue(x.writes.isEmpty())
        assertTrue(x.state.isIdle)
    }

    @Test fun gap_dropsAPendingArrival() {
        val x = run().at(0, A).gap(3).at(11, A)
        assertTrue("the pre-gap fix must not be joined to the post-gap fix", x.state.openEpisode == null)
    }

    @Test fun clockGoingBackwards_closesAndDropsTheReading() {
        val x = run().at(0, A).at(10, A).at(20, A).at(30, A).at(5, A)
        assertEquals(RejectReason.OUT_OF_ORDER, x.rejects.last())
        assertEquals(EpisodeState.INTERRUPTED, x.last!!.state)
        assertTrue(x.state.isIdle)
    }

    @Test fun duplicateTimestamp_isIgnoredWithoutChange() {
        val x = run().at(0, A).at(10, A)
        val before = x.state
        x.at(10, C)
        assertEquals(RejectReason.OUT_OF_ORDER, x.rejects.last())
        assertTrue(before === x.state)
    }

    // ------------------------------------------------------------------ rejects and exclusions

    @Test fun invalidPosition_isDiscarded() {
        val x = run()
        x.at(0, Double.NaN to 0.0)
        assertEquals(RejectReason.INVALID_POSITION, x.rejects.last())
        assertTrue(x.state.isIdle)
    }

    @Test fun preciseSource_isRejectedWhileNotEnabled_andAcceptedWhenEnabled() {
        val off = run().at(0, A, src = LocationSourceKind.LOCATION_FINE)
        assertEquals(RejectReason.PRECISE_NOT_ENABLED, off.rejects.last())
        assertTrue(off.state.isIdle)
        val on = run(EpisodeRules(allowPrecise = true)).at(0, A, src = LocationSourceKind.LOCATION_FINE).at(10, A, src = LocationSourceKind.LOCATION_FINE)
        assertEquals(AccuracyClass.PRECISE_SOURCE, on.state.openEpisode!!.accuracyClass)
        assertEquals(LocationSourceKind.LOCATION_FINE, on.state.openEpisode!!.sourceKind)
    }

    @Test fun coarseSource_givesCoarseAccuracyClass() {
        val x = run().at(0, A).at(10, A)
        assertEquals(AccuracyClass.COARSE, x.state.openEpisode!!.accuracyClass)
        assertEquals(LocationSourceKind.LOCATION_COARSE, x.state.openEpisode!!.sourceKind)
    }

    @Test fun excludedCell_isDiscardedWithoutWriting_andNeverStartsAnEpisode() {
        val excl = setOf(PlaceCell.fromDegrees(A.first, A.second)!!)
        val x = run()
        repeat(6) { x.at(it * 10, A, excl) }
        assertTrue(x.writes.isEmpty())
        assertTrue(x.state.isIdle)
        assertTrue(x.rejects.all { it == RejectReason.EXCLUDED_AREA })
    }

    @Test fun excludedCell_cutsAnOpenEpisodeAtTheLastObservation() {
        val excl = setOf(PlaceCell.fromDegrees(C.first, C.second)!!)
        val x = run().at(0, A).at(10, A).at(20, A).at(30, C, excl)
        assertEquals(EpisodeState.INTERRUPTED, x.last!!.state)
        assertEquals(TimeBucket.of(t0 + 20 * 60_000L), x.last!!.departedBucket)
    }

    // ------------------------------------------------------------------ provenance, determinism, restore

    @Test fun everyEpisode_isObserved_neverInferredOrUnknown() {
        val x = run().at(0, A).at(10, A).at(20, A).at(40, C).at(50, C)
        assertTrue(x.writes.isNotEmpty())
        x.writes.forEach { assertEquals(Provenance.OBSERVED, it.provenance) }
    }

    @Test fun deterministic_sameInputsSameOutputs() {
        fun script(): List<PlaceEpisode> = run().at(0, A).at(10, A).at(20, A).at(40, C).at(50, C).at(60, C).at(75, C).gap(80).writes
        assertEquals(script(), script())
    }

    @Test fun restore_afterProcessDeath_continuesTheOpenEpisode_conservatively() {
        val x = run().at(0, A).at(10, A).at(20, A)
        val persisted = x.last!!
        val reborn = Run(PlaceEpisodeReducer(EpisodeRules(), Ids()), t0)
        reborn.state = ReducerState.restore(persisted)
        reborn.at(30, A) // within silence limit of the bucket start (10:15 -> 10:30)
        assertEquals(persisted.id, reborn.state.openEpisode!!.id)
        assertEquals(TimeBucket.of(t0 + 30 * 60_000L), reborn.state.openEpisode!!.lastSeenBucket)
        assertEquals(1, reborn.writes.size)
    }

    @Test fun restore_afterALongSilence_closesRatherThanContinues() {
        val x = run().at(0, A).at(10, A).at(20, A)
        val reborn = Run(PlaceEpisodeReducer(EpisodeRules(), Ids()), t0)
        reborn.state = ReducerState.restore(x.last!!)
        reborn.at(400, A)
        assertEquals(EpisodeState.INTERRUPTED, reborn.writes.first().state)
        assertEquals(x.last!!.lastSeenBucket, reborn.writes.first().departedBucket)
    }

    @Test fun restore_ofFinishedOrNullHistory_isEmpty() {
        assertTrue(ReducerState.restore(null).isIdle)
        val done = run().at(0, A).at(10, A).at(20, A).at(40, C).at(50, C).writes.last { it.state == EpisodeState.CLOSED }
        assertTrue(ReducerState.restore(done).isIdle)
    }

    @Test fun episodeInvariants_areEnforcedByTheType() {
        val a = PlaceCell(1, 1)
        val b = TimeBucket(100)
        fun make(dep: TimeBucket?, st: EpisodeState, last: TimeBucket = b, acc: AccuracyClass = AccuracyClass.COARSE, src: LocationSourceKind = LocationSourceKind.LOCATION_COARSE) =
            PlaceEpisode("x", a, b, last, dep, st, acc, src)
        assertNotNull(make(null, EpisodeState.OPEN))
        listOf(
            { make(b, EpisodeState.OPEN) }, // open with a departure
            { make(null, EpisodeState.CLOSED) },
            { make(TimeBucket(105), EpisodeState.CLOSED, last = b) }, // departure later than last seen (extension)
            { make(null, EpisodeState.OPEN, last = TimeBucket(99)) }, // last seen before arrival
            { make(null, EpisodeState.OPEN, acc = AccuracyClass.PRECISE_SOURCE) },
            { make(null, EpisodeState.OPEN, acc = AccuracyClass.COARSE, src = LocationSourceKind.LOCATION_FINE) },
        ).forEach { f -> try { f(); org.junit.Assert.fail("expected rejection") } catch (_: IllegalArgumentException) { } }
        assertFalse(make(null, EpisodeState.OPEN).dwellMinutes < 0)
    }

    @Test fun dwell_isDerived_atBucketResolution_andOpenEpisodesCountToLastSeenNotNow() {
        val e = PlaceEpisode("x", PlaceCell(1, 1), TimeBucket(100), TimeBucket(102), null, EpisodeState.OPEN, AccuracyClass.COARSE, LocationSourceKind.LOCATION_COARSE)
        assertEquals(30L, e.dwellMinutes)
    }
}
