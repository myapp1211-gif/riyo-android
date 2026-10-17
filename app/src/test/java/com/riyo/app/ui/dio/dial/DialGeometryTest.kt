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
}
