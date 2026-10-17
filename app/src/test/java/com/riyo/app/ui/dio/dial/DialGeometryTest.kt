package com.riyo.app.ui.dio.dial

import com.riyo.app.domain.engine.dio.dial.DialBand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DialGeometryTest {
    private val eps = 0.001f

    @Test fun hourMapsToAngleFromTheTopClockwise() {
        val top = DialGeometry.pointAt(0f, 100f)
        assertEquals(0f, top.x, eps); assertEquals(-100f, top.y, eps)
        val right = DialGeometry.pointAt(6f, 100f)
        assertEquals(100f, right.x, eps); assertEquals(0f, right.y, eps)
        val bottom = DialGeometry.pointAt(12f, 100f)
        assertEquals(0f, bottom.x, eps); assertEquals(100f, bottom.y, eps)
        val left = DialGeometry.pointAt(18f, 100f)
        assertEquals(-100f, left.x, eps); assertEquals(0f, left.y, eps)
        assertEquals(-90f, DialGeometry.hourToCanvasDeg(0f), eps)
        assertEquals(0f, DialGeometry.hourToCanvasDeg(6f), eps)
        assertEquals(90f, DialGeometry.hourToCanvasDeg(12f), eps)
    }

    @Test fun hourOfInvertsPointAt() {
        for (h in listOf(0.5f, 3f, 6f, 9.25f, 12f, 17.9f, 23.5f)) {
            val p = DialGeometry.pointAt(h, 80f)
            assertEquals(h, DialGeometry.hourOf(p.x, p.y), 0.01f)
        }
    }

    @Test fun sweepAndLargeArcFlag() {
        assertEquals(90f, DialGeometry.sweepDeg(0f, 6f), eps)
        assertFalse(DialGeometry.isLargeArc(0f, 12f))
        assertTrue(DialGeometry.isLargeArc(0f, 12.5f))
        assertFalse(DialGeometry.isLargeArc(9f, 14.667f))
        assertTrue(DialGeometry.isLargeArc(1f, 22f))
    }

    @Test fun handEndIsAtTheHandRadius() {
        val e = DialGeometry.handEnd(6f)
        assertEquals(DialGeometry.HAND_END, e.x, eps); assertEquals(0f, e.y, eps)
        val s = DialGeometry.handStart(12f)
        assertEquals(DialGeometry.HAND_START, s.y, eps)
    }

    @Test fun restingLanesMatchTheMockup() {
        val needs = (0..2).map { DialGeometry.laneRadius(DialBand.NEEDS_YOU, it, 3) }
        assertEquals(50.5f, needs[0], 0.6f); assertEquals(70.5f, needs[2], 0.6f)
        assertEquals(10f, needs[1] - needs[0], eps)
    }

    @Test fun lanesNeverLeaveTheirBand() {
        for (band in DialBand.entries) for (n in 1..8) {
            val radii = (0 until n).map { DialGeometry.laneRadius(band, it, n) }
            val w = DialGeometry.strokeWidth(band, n, selected = true)
            for (r in radii) {
                assertTrue("$band n=$n r=$r", r - w / 2f >= DialGeometry.bandInner(band))
                assertTrue("$band n=$n r=$r", r + w / 2f <= DialGeometry.bandOuter(band))
            }
            assertEquals(radii.sorted(), radii)
            val rest = DialGeometry.strokeWidth(band, n, selected = false)
            radii.zipWithNext { a, b -> assertTrue("$band n=$n", b - a >= rest) }
        }
    }

    @Test fun laneIsClampedIntoRange() {
        assertEquals(DialGeometry.laneRadius(DialBand.ON_ITS_WAY, 2, 3), DialGeometry.laneRadius(DialBand.ON_ITS_WAY, 9, 3), eps)
        assertEquals(DialGeometry.laneRadius(DialBand.ON_ITS_WAY, 0, 3), DialGeometry.laneRadius(DialBand.ON_ITS_WAY, -4, 3), eps)
    }

    @Test fun hitTestFindsTheRightArcAndMissesEmptySpace() {
        val spec = DialSamples.restDay()
        val counts = DialGeometry.laneCounts(spec)
        fun on(id: String, hour: Float): DialPoint {
            val a = spec.arcs.first { it.id == id }
            return DialGeometry.pointAt(hour, DialGeometry.laneRadius(a.band, a.lane, counts[a.band.ordinal]))
        }
        val tol = 4f
        for ((id, hour) in listOf("n1" to 10f, "n2" to 13f, "n3" to 12f, "w2" to 9f, "s2" to 11.9f)) {
            val p = on(id, hour)
            assertEquals(id, DialGeometry.hitTest(spec, p.x, p.y, tol))
        }
        val head = on("n2", 14.667f)
        assertEquals("n2", DialGeometry.hitTest(spec, head.x, head.y, tol))
        val empty = DialGeometry.pointAt(2f, 120f)
        assertNull(DialGeometry.hitTest(spec, empty.x, empty.y, tol))
        assertNull(DialGeometry.hitTest(spec, 0f, 0f, 30f))
        assertNull(DialGeometry.hitTest(spec, 10f, 10f, 60f))
        assertNull(DialGeometry.hitTest(spec, 400f, 0f, tol))
        assertNull(DialGeometry.hitTest(DialSamples.emptyDay(), 50f, 0f, 100f))
    }

    @Test fun tolerantTapStillPicksTheNearestLane() {
        val spec = DialSamples.restDay()
        val counts = DialGeometry.laneCounts(spec)
        val n2 = spec.arcs.first { it.id == "n2" }
        val r = DialGeometry.laneRadius(n2.band, n2.lane, counts[0])
        val p = DialGeometry.pointAt(13f, r + 3f)
        assertEquals("n2", DialGeometry.hitTest(spec, p.x, p.y, 24f))
    }

    @Test fun crowdedBandStaysHittable() {
        val spec = DialSamples.crowdedDay()
        val counts = DialGeometry.laneCounts(spec)
        assertEquals(8, counts[0])
        for (a in spec.arcs) {
            val p = DialGeometry.pointAt(14f, DialGeometry.laneRadius(a.band, a.lane, 8))
            assertEquals(a.id, DialGeometry.hitTest(spec, p.x, p.y, 24f))
        }
    }

    // ---- B1 fog minimum, B3 arc minimum

    @Test fun shortFogWindowIsDrawnAtLeastThreeDegreesCentredOnTheRealWindow() {
        val (lo, hi) = DialGeometry.fogSpan(5.0f, 5.09f)      // 5.4 minutes
        assertEquals(3f, DialGeometry.sweepDeg(lo, hi), 0.01f)
        assertEquals((5.0f + 5.09f) / 2f, (lo + hi) / 2f, 0.001f)
        assertEquals((5.0f + 5.09f) / 2f, DialGeometry.fogCentre(5.0f, 5.09f), 0.001f)
    }

    @Test fun wideFogWindowIsNeverAltered() {
        assertEquals(8.48f to 21.0f, DialGeometry.fogSpan(8.48f, 21.0f))
        assertEquals(5.217f to 6.917f, DialGeometry.fogSpan(5.217f, 6.917f))
    }

    @Test fun fogAtTheEdgesStaysInsideTheDay() {
        val a = DialGeometry.fogSpan(0f, 0.01f)
        assertEquals(0f, a.first, 0f); assertEquals(3f, DialGeometry.sweepDeg(a.first, a.second), 0.01f)
        val b = DialGeometry.fogSpan(23.99f, 24f)
        assertEquals(24f, b.second, 0f); assertEquals(3f, DialGeometry.sweepDeg(b.first, b.second), 0.01f)
    }

    @Test fun tinyOpenArcIsExtendedBackwardsAndStillEndsAtNow() {
        val (lo, hi) = DialGeometry.arcSpan(15.40f, 15.417f, open = true)
        assertEquals(15.417f, hi, 0f)
        assertEquals(2.5f, DialGeometry.sweepDeg(lo, hi), 0.01f)
    }

    @Test fun tinySettledArcIsCentredAndLongArcsAreUntouched() {
        val (lo, hi) = DialGeometry.arcSpan(10.0f, 10.06f, open = false)
        assertEquals(2.5f, DialGeometry.sweepDeg(lo, hi), 0.01f)
        assertEquals(10.03f, (lo + hi) / 2f, 0.001f)
        assertEquals(9.0f to 14.0f, DialGeometry.arcSpan(9.0f, 14.0f, open = true))
        val z = DialGeometry.arcSpan(0f, 0.02f, open = true)
        assertEquals(0f, z.first, 0f)
    }

    // ---- B2 clusters

    @Test fun burstOfMomentsMergesIntoOneDotAndIsDeterministic() {
        val burst = listOf(9.167f, 9.25f, 9.3f, 9.667f)    // 0.2 h = 3 degrees
        val c = DialGeometry.clusterDots(burst)
        assertEquals(listOf(3, 1), c.map { it.count })
        assertEquals((9.167f + 9.25f + 9.3f) / 3f, c[0].hour, 0.001f)
        assertEquals(c, DialGeometry.clusterDots(burst.reversed()))
    }

    @Test fun farApartMomentsStaySeparateAndEmptyIsEmpty() {
        assertEquals(listOf(1, 1, 1), DialGeometry.clusterDots(listOf(6.5f, 9f, 13f)).map { it.count })
        assertEquals(emptyList<DialGeometry.DotCluster>(), DialGeometry.clusterDots(emptyList()))
        assertEquals(listOf(2), DialGeometry.clusterDots(listOf(10f, 10.05f)).map { it.count })
    }

    // ---- B5 hit test on the future parts

    @Test fun tappingTheDashedDueRunTheDueDotOrAnAheadDotSelectsItsArc() {
        val spec = DialSamples.restDay()
        val counts = DialGeometry.laneCounts(spec)
        val n1 = spec.arcs.first { it.id == "n1" }          // due 23.98
        val r1 = DialGeometry.laneRadius(n1.band, n1.lane, counts[0])
        val run = DialGeometry.pointAt(20f, r1)
        assertEquals("n1", DialGeometry.hitTest(spec, run.x, run.y, 4f))
        val dot = DialGeometry.pointAt(23.98f, r1)
        assertEquals("n1", DialGeometry.hitTest(spec, dot.x, dot.y, 4f))
        val n3 = spec.arcs.first { it.id == "n3" }          // ahead moment 16.5
        val ahead = DialGeometry.pointAt(16.5f, DialGeometry.laneRadius(n3.band, n3.lane, counts[0]))
        assertEquals("n3", DialGeometry.hitTest(spec, ahead.x, ahead.y, 4f))
        val w2 = spec.arcs.first { it.id == "w2" }          // ahead moment 18.17
        val ahead2 = DialGeometry.pointAt(18.17f, DialGeometry.laneRadius(w2.band, w2.lane, counts[1]))
        assertEquals("w2", DialGeometry.hitTest(spec, ahead2.x, ahead2.y, 4f))
    }

    @Test fun tinyArcCanBeTappedWhereItIsDrawn() {
        val spec = DialSamples.spreadDay()
        val counts = DialGeometry.laneCounts(spec)
        val code = spec.arcs.first { it.id == "code" }
        val p = DialGeometry.pointAt(spec.nowHour - 0.05f, DialGeometry.laneRadius(code.band, code.lane, counts[0]))
        assertEquals("code", DialGeometry.hitTest(spec, p.x, p.y, 3f))
    }

    @Test fun spreadDayIsConsistent() {
        val spec = DialSamples.spreadDay()
        assertEquals(15.417f, spec.nowHour, 0.001f)
        assertEquals(2, spec.fog.size)
        assertEquals(3, spec.needsYou.size); assertEquals(3, spec.onItsWay.size); assertEquals(4, spec.settled.size)
        assertTrue(DialSamples.all().any { it.first == "spreadDay" })
    }

    // ---- wave 3: recent fog, bar helper, marker separation

    @Test fun fogThatEndedMinutesAgoIsAnchoredAtNowNotCentredAheadOfIt() {
        // a 5-minute gap that ended 1 minute ago: centred widening would reach past now
        val now = 15.417f
        val (lo, hi) = DialGeometry.fogSpan(15.30f, 15.40f, now)
        assertEquals(now, hi, 0.0001f)
        assertEquals(3f, DialGeometry.sweepDeg(lo, hi), 0.01f)
        assertTrue(lo < 15.30f)                       // it still covers the real window
    }

    @Test fun fogWidensOnBothSidesOfItsCentreWhenThereIsRoom() {
        val (lo, hi) = DialGeometry.fogSpan(10.0f, 10.05f, 15.0f)
        assertEquals(10.025f, (lo + hi) / 2f, 0.001f)
        assertEquals(3f, DialGeometry.sweepDeg(lo, hi), 0.01f)
        assertTrue(lo < 10.0f && hi > 10.05f)
    }

    @Test fun fogThatEndsExactlyAtNowStaysAnchoredAtNow() {
        val (lo, hi) = DialGeometry.fogSpan(15.40f, 15.417f, 15.417f)
        assertEquals(15.417f, hi, 0.0001f)
        assertEquals(3f, DialGeometry.sweepDeg(lo, hi), 0.01f)
    }

    @Test fun barHelperReturnsFractionsAndHonoursTheMinimumAndNow() {
        val minF = 3f / 360f
        val (lo, hi) = DialGeometry.fogSpanOnBar(15.30f, 15.40f, 15.417f, minF)
        assertEquals(15.417f / 24f, hi, 0.0001f)
        assertEquals(minF, hi - lo, 0.0005f)
        // a wide window is returned as plain fractions
        assertEquals(5.217f / 24f, DialGeometry.fogSpanOnBar(5.217f, 6.917f, 15f, minF).first, 0.0001f)
        assertEquals(6.917f / 24f, DialGeometry.fogSpanOnBar(5.217f, 6.917f, 15f, minF).second, 0.0001f)
        // a short one mid-day is centred
        val (a, b) = DialGeometry.fogSpanOnBar(12.0f, 12.02f, 15f, minF)
        assertEquals(12.01f / 24f, (a + b) / 2f, 0.0005f)
    }

    @Test fun headsOfNeighbouringLanesAtTheSameTimeArePushedApart() {
        val ms = listOf(DialGeometry.Marker(0, 15.4f, 50.5f), DialGeometry.Marker(1, 15.41f, 56.0f), DialGeometry.Marker(2, 15.42f, 61.5f))
        val n = DialGeometry.separateMarkers(ms)
        val r = ms.indices.map { ms[it].radius + n[it] }.sorted()
        assertTrue("gaps ${r}", r.zipWithNext { a, b -> b - a }.all { it > 5.5f })
        n.forEach { assertTrue(kotlin.math.abs(it) <= DialGeometry.MAX_NUDGE + 0.001f) }
    }

    @Test fun separationIsDeterministicAndLeavesFarOrSameArcMarkersAlone() {
        val ms = listOf(DialGeometry.Marker(0, 9.0f, 50f), DialGeometry.Marker(1, 12.0f, 55f), DialGeometry.Marker(0, 9.0f, 50f))
        val n = DialGeometry.separateMarkers(ms)
        assertEquals(listOf(0f, 0f, 0f), n.toList())
        val busy = listOf(DialGeometry.Marker(0, 15.4f, 50.5f), DialGeometry.Marker(1, 15.4f, 54f))
        assertEquals(DialGeometry.separateMarkers(busy).toList(), DialGeometry.separateMarkers(busy.reversed()).toList().reversed())
    }

    @Test fun spreadDayHeadsEndUpApartWhenSeveralArcsEndAtNow() {
        val spec = DialSamples.spreadDay()
        val counts = DialGeometry.laneCounts(spec)
        val heads = spec.arcs.filter { DialGeometry.isOpen(it, spec.nowHour) }.mapIndexed { i, a ->
            DialGeometry.Marker(i, spec.nowHour, DialGeometry.laneRadius(a.band, a.lane, counts[a.band.ordinal]))
        }
        val n = DialGeometry.separateMarkers(heads)
        val rs = heads.indices.map { heads[it].radius + n[it] }.sorted()
        assertTrue(rs.zipWithNext { a, b -> b - a }.all { it >= 4.5f })
    }
}
