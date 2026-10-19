package com.riyo.app.ui.dio.dial

import com.riyo.app.ui.dio.dial.home.StageCircle
import com.riyo.app.ui.dio.dial.home.StageGeometry
import com.riyo.app.ui.dio.dial.home.StageRect
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one-screen stage's geometry (pure): for every screen width from 340 to 420 dp, at the default font, the four bubbles
 * (cards and icons), the orb and the hero text never overlap each other, and everything sits inside the stage with the side margin.
 */
class StageGeometryTest {
    private val widths = (340..420 step 4).map { it.toFloat() } + 411f

    private class Item(val name: String, val rect: StageRect? = null, val circle: StageCircle? = null)

    private fun overlap(a: Item, b: Item, gap: Float = 0f): Boolean = when {
        a.rect != null && b.rect != null -> a.rect.overlaps(b.rect, gap)
        a.circle != null && b.rect != null -> a.circle.overlapsRect(b.rect, gap)
        a.rect != null && b.circle != null -> b.circle.overlapsRect(a.rect, gap)
        else -> a.circle!!.overlaps(b.circle!!, gap)
    }

    private fun items(w: Float): List<Item> {
        val out = ArrayList<Item>()
        out += Item("orb", circle = StageGeometry.orb(w))
        StageGeometry.slots(w).forEachIndexed { i, s -> out += Item("card$i", rect = s.card); out += Item("icon$i", circle = s.circle) }
        StageGeometry.hero(w).forEachIndexed { i, r -> out += Item("hero$i", rect = r) }
        return out
    }

    @Test fun noPairOverlapsAtAnyWidth() {
        widths.forEach { w ->
            val all = items(w)
            for (i in all.indices) for (j in i + 1 until all.size) {
                val a = all[i]; val b = all[j]
                // a bubble's icon is meant to touch its own card
                if (a.name.removePrefix("icon") == b.name.removePrefix("card") && a.name.startsWith("icon") && b.name.startsWith("card")) continue
                if (b.name.removePrefix("icon") == a.name.removePrefix("card") && b.name.startsWith("icon") && a.name.startsWith("card")) continue
                // the hero's own blocks touch each other
                if (a.name.startsWith("hero") && b.name.startsWith("hero")) continue
                assertTrue("w=$w: ${a.name} overlaps ${b.name}", !overlap(a, b, 1f))
            }
        }
    }

    @Test fun everythingIsInsideTheStageWithTheSideMargin() {
        widths.forEach { w ->
            StageGeometry.slots(w).forEachIndexed { i, s ->
                val r = s.box
                assertTrue("w=$w slot$i left", r.x >= StageGeometry.SIDE_MARGIN)
                assertTrue("w=$w slot$i right (${r.right})", r.right <= w - StageGeometry.SIDE_MARGIN)
                assertTrue("w=$w slot$i top", r.y >= 0f)
                assertTrue("w=$w slot$i bottom (${r.bottom})", r.bottom <= StageGeometry.HEIGHT)
            }
            val o = StageGeometry.orb(w)
            assertTrue("w=$w orb inside", o.cx - o.r >= StageGeometry.SIDE_MARGIN && o.cx + o.r <= w - StageGeometry.SIDE_MARGIN && o.cy + o.r <= StageGeometry.HEIGHT && o.cy - o.r >= 0f)
        }
    }

    @Test fun theHeroSublineEndsBeforeTheOrbAndBubbles() {
        widths.forEach { w ->
            val last = StageGeometry.hero(w).maxOf { it.bottom }
            val firstBubbleBelow = StageGeometry.slots(w)[1].box.y            // the left bubble is the highest one under the hero
            assertTrue("w=$w hero bottom $last vs left bubble $firstBubbleBelow", last <= firstBubbleBelow)
        }
    }
}
