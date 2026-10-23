package com.riyo.app.ui.dio

import com.riyo.app.domain.engine.Horizon
import com.riyo.app.domain.engine.PulseLevel
import com.riyo.app.ui.FlowBand
import com.riyo.app.ui.FlowKind
import com.riyo.app.ui.FlowObject
import com.riyo.app.ui.FlowZone
import com.riyo.app.ui.dio.dial.DialGeometry
import com.riyo.app.ui.dio.home.CalmHome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** 0.56.1 fix list: D-8 on the ribbon and Centre More, the calm Home headline, and the rim marker separation. */
class Fix0561Test {
    private val zone = ZoneId.of("UTC")
    private val midnight = ZonedDateTime.of(2026, 10, 17, 0, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val h = 3_600_000L
    private val now = midnight + 15 * h

    // ---- P1-a (ribbon / Centre "no gaps" line): removed by A18 (OWNER-0572-COVERAGE-Q1/Q2/Q4); the first-day rule lives in DioWorldModel (CoveragePresentationTest).

    // ---- P1-b: the headline counts exactly the flagged cards

    private fun obj(key: String, needs: Boolean, zone: FlowZone = FlowZone.NOW) =
        FlowObject(key, zone, FlowKind.EVENT, "pkg", "App", key, null, "now", needsYou = needs)

    @Test fun headlineCountEqualsTheFlaggedCardsOnTheScreen() {
        // One urgent thread (Horizon's count = 1) plus an IndiGo check-in event Home flags as needs-you: two flagged cards.
        val bands = listOf(FlowBand(FlowZone.NOW, listOf(obj("thread", true), obj("indigo-checkin", true), obj("parcel", false))))
        val calm = CalmHome.of(bands)
        val raw = Horizon.of(urgent = 1, critical = 0, live = emptyList(), waitingPeople = 0, next = 0, held = 0, needsYou = 2, allClearAllowed = true)
        assertEquals("1 thing needs you", raw.centre)
        val h = CalmHome.headline(raw, calm)
        assertEquals("2 things need you", h.centre)
        assertEquals(calm.now.count { it.needsYou }, h.centre.substringBefore(' ').let { if (it == "1") 1 else it.toInt() })
        assertEquals(raw.pulse, h.pulse); assertEquals(raw.sub, h.sub)
    }

    @Test fun headlineIsUntouchedWhenNothingIsCountedOrNoCardIsFlagged() {
        val calm = CalmHome.of(listOf(FlowBand(FlowZone.NOW, listOf(obj("parcel", false)))))
        val still = Horizon.of(0, 0, emptyList(), 0, 0, 0, needsYou = 0, allClearAllowed = true)
        assertEquals(still, CalmHome.headline(still, calm))
        val gentle = Horizon.of(0, 0, emptyList(), 2, 0, 0, needsYou = 0, allClearAllowed = true)
        assertEquals(PulseLevel.GENTLE, gentle.pulse); assertEquals(gentle, CalmHome.headline(gentle, calm))
    }

    // ---- P2-e: close rim markers stay distinguishable

    @Test fun closeMarkersArePushedApart_eachKeepsItsOwnCentre() {
        val a = DialGeometry.FogMarker(10.00f, 10.00f); val b = DialGeometry.FogMarker(10.05f, 10.05f); val c = DialGeometry.FogMarker(10.10f, 10.10f)
        val out = DialGeometry.separateFogMarkers(listOf(a, b, c))
        val sep = DialGeometry.degToHours(DialGeometry.MARKER_SEPARATION_DEG)
        assertTrue(out[1].markerHour - out[0].markerHour >= sep - 1e-3f)
        assertTrue(out[2].markerHour - out[1].markerHour >= sep - 1e-3f)
        assertEquals(listOf(10.00f, 10.05f, 10.10f), out.map { it.centreHour })
        assertTrue(out[0].hasLeader && out[2].hasLeader)
        out.forEach { assertTrue(kotlin.math.abs(it.markerHour - it.centreHour) <= DialGeometry.degToHours(DialGeometry.MARKER_MAX_SEPARATION_NUDGE_DEG) + 1e-3f) }
    }

    @Test fun farMarkersAndSingleMarkersAreUnchanged_andTheResultIsDeterministic() {
        val a = DialGeometry.FogMarker(3f, 3f); val b = DialGeometry.FogMarker(9f, 9f)
        assertEquals(listOf(a, b), DialGeometry.separateFogMarkers(listOf(a, b)))
        assertEquals(listOf(a), DialGeometry.separateFogMarkers(listOf(a)))
        val close = listOf(DialGeometry.FogMarker(5.0f, 5.0f), DialGeometry.FogMarker(5.02f, 5.02f))
        assertEquals(DialGeometry.separateFogMarkers(close), DialGeometry.separateFogMarkers(close))
        assertNotEquals(close, DialGeometry.separateFogMarkers(close))
    }

    // ---- P2-a: the chips are off unless asked for

    @Test fun prototypeChipsAreOffByDefault() {
        assertFalse(PrototypeMarkers.shownByDefault)
    }
}
