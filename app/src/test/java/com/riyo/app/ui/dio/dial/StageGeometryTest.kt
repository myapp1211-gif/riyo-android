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

    private fun bubbleOf(name: String): Int? = Regex("(card|icon)(\\d)").matchEntire(name)?.groupValues?.get(2)?.toInt()

    @Test fun noPairOverlapsAtAnyWidthAndBubblesKeepTheirGap() {
        widths.forEach { w ->
            val all = items(w)
            for (i in all.indices) for (j in i + 1 until all.size) {
                val a = all[i]; val b = all[j]
                val ba = bubbleOf(a.name); val bb = bubbleOf(b.name)
                if (ba != null && ba == bb) continue                                // a bubble's icon touches its own card
                if (a.name.startsWith("hero") && b.name.startsWith("hero")) continue // the hero's own blocks touch each other
                // two different bubbles keep BUBBLE_GAP; a bubble keeps 4 dp from the orb and the hero text
                val gap = if (ba != null && bb != null) StageGeometry.BUBBLE_GAP else 4f
                assertTrue("w=$w: ${a.name} is closer than $gap to ${b.name}", !overlap(a, b, gap))
            }
        }
    }

    @Test fun theLowestBubbleKeepsTenDpFromTheAwarenessCard() {
        widths.forEach { w ->
            val lowest = StageGeometry.slots(w).maxOf { it.box.bottom }
            assertTrue("w=$w lowest bubble bottom $lowest, stage ${StageGeometry.HEIGHT}", StageGeometry.HEIGHT - lowest >= StageGeometry.CARD_GAP)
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

    // UX-4 (OWNER-UX-DECISIONS-1030): on the phone at 423.5 dp "Needs your awareness" wraps to two lines and the app-icon row was
    // clipped (Money and Work bubbles). The wording is not the defect; the card must be tall enough for title + two lines + icons.
    @Test fun everyCardIsTallEnoughForTheTitleATwoLineStateAndTheIconRow() {
        widths.forEach { w ->
            StageGeometry.slots(w).forEachIndexed { i, s ->
                val needed = StageGeometry.neededCardHeight(s.anchor)
                assertTrue("w=$w slot$i (${s.anchor}) card ${s.card.h} dp, needs $needed dp", s.card.h >= needed)
            }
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
