package com.riyo.app.ui.dio.dial

import com.riyo.app.ui.dio.dial.home.StageFlow
import com.riyo.app.ui.dio.dial.home.StageGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** The flowing connections behind the Dio stage: pure geometry, decoration only (they encode nothing). */
class StageFlowTest {
    private val widths = listOf(340f, 360f, 393f, 411f, 420f)

    @Test fun everyRibbonRunsFromItsBubbleIconCentreToTheOrbRim() {
        for (w in widths) {
            val orb = StageGeometry.orb(w)
            val slots = StageGeometry.slots(w)
            val r = StageFlow.ribbons(w, slots.size)
            slots.forEachIndexed { i, sl ->
                for (k in 0 until StageFlow.PER_BUBBLE) {
                    val c = r[i * StageFlow.PER_BUBBLE + k]
                    assertEquals("w=$w ribbon $i/$k starts at the icon centre x", sl.circle.cx, c.x0, 0.01f)
                    assertEquals("w=$w ribbon $i/$k starts at the icon centre y", sl.circle.cy, c.y0, 0.01f)
                    assertEquals("w=$w ribbon $i/$k ends on the orb rim", orb.r * 0.98f, hypot(c.x3 - orb.cx, c.y3 - orb.cy), 0.05f)
                }
            }
        }
    }

    @Test fun controlPointsStayInsideTheStage() {
        for (w in widths) for (n in 0..4) {
            StageFlow.ribbons(w, n).forEach { c ->
                listOf(c.x0 to c.y0, c.x1 to c.y1, c.x2 to c.y2, c.x3 to c.y3).forEach { (x, y) ->
                    assertTrue("w=$w x=$x", x in 0f..w)
                    assertTrue("w=$w y=$y", y in 0f..StageGeometry.HEIGHT)
                }
            }
            StageFlow.nodes(w, n).forEach { assertTrue(it.cx in 0f..w && it.cy in 0f..StageGeometry.HEIGHT) }
        }
    }

    @Test fun pathCountIsSmallAndBounded() {
        for (n in 0..4) {
            assertEquals(n * StageFlow.PER_BUBBLE, StageFlow.ribbons(393f, n).size)
            assertTrue("nodes: ${StageFlow.nodes(393f, n).size}", StageFlow.nodes(393f, n).size <= n + 2)
        }
        assertTrue(StageFlow.ORB_ARCS.size <= 3)
        assertTrue(StageFlow.ribbons(393f, 4).size + StageFlow.ORB_ARCS.size <= 11)
    }

    @Test fun theSameStageGivesTheSameFlow() {
        for (w in widths) {
            assertEquals(StageFlow.ribbons(w, 4), StageFlow.ribbons(w, 4))
            assertEquals(StageFlow.nodes(w, 3), StageFlow.nodes(w, 3))
        }
    }

    @Test fun theGeometryTakesNoClockSoReducedMotionRendersTheSameStillLayer() {
        // Still by construction: no phase, no animator; the same input is the same flow whatever the motion setting.
        assertEquals(StageFlow.ribbons(393f, 4), StageFlow.ribbons(393f, 4).map { it.copy() })
    }
}
