package com.riyo.app.ui.dio

import com.riyo.app.domain.engine.AreaNode
import com.riyo.app.domain.engine.AreaState
import com.riyo.app.domain.engine.SpaceLens
import com.riyo.app.domain.engine.SpaceSummary
import com.riyo.app.domain.engine.SpaceTier
import com.riyo.app.domain.engine.SpaceVolume
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.domain.model.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** DIO prototype foundation: the landing's words are Riyo's own record, never absence/judgement words; the world stays in bounds. */
class DioPrototypeFoundationTest {
    private fun node(c: Category, count: Int, state: AreaState = if (count > 0) AreaState.STEADY else AreaState.EMPTY): AreaNode {
        val lens = SpaceLens(SpaceSummary(c, count, 0, 0, null), null, listOf(0, 0, 0, 0, 0, 0, count), null, SpaceVolume.SMART,
            if (count > 0) SpaceTier.CALM else SpaceTier.QUIET, false)
        return AreaNode(lens, state, if (count > 0) 1f else 0f, emptyList(), null, null, count)
    }

    // Freeze §18 + M6 stems + "quiet"/"activity" (WR W-03/W-04) + Home-only vocabulary (V4:340) + D3.
    private val banned = Regex("""(?i)\b(quiet|calm|busy|busier|peace|activity|needs you|need you|waiting on you|nothing happened|arrived|awareness|escalat|score|streak)""")

    @Test fun lineIsRiyosRecordAndNeverAbsenceOrJudgement() {
        val cases = listOf(
            emptyList(),
            listOf(node(Category.PERSONAL, 5)),
            listOf(node(Category.PERSONAL, 9), node(Category.WORK, 1)),
            listOf(node(Category.PERSONAL, 4), node(Category.WORK, 4), node(Category.NEWS, 1)),
            listOf(node(Category.PERSONAL, 2), node(Category.WORK, 2), node(Category.NEWS, 2), node(Category.SOCIAL, 2), node(Category.FINANCE, 2)),
        )
        SpioPeriod.entries.forEach { p ->
            cases.forEach { nodes ->
                val text = DioWorldModel.line(nodes, p).text
                assertTrue(text, text.startsWith("Riyo kept") || text.contains("notifications Riyo kept"))
                assertFalse(text, banned.containsMatchIn(text))
            }
        }
        assertEquals("Riyo kept no notifications today.", DioWorldModel.line(emptyList(), SpioPeriod.TODAY).text)
        assertEquals("Most notifications Riyo kept today are in Personal.",
            DioWorldModel.line(listOf(node(Category.PERSONAL, 9), node(Category.WORK, 1)), SpioPeriod.TODAY).text)
    }

    @Test fun areaDescriptionNeverSaysQuiet() {
        val d = dioAreaDescription(node(Category.NEWS, 0), SpioPeriod.TODAY)
        assertEquals("News. No notifications kept today.", d)
        assertFalse(banned.containsMatchIn(dioAreaDescription(node(Category.WORK, 3, AreaState.ACTIVE), SpioPeriod.WEEK)))
    }

    @Test fun worldSlotsAreStableAndInside() {
        (1..14).forEach { n ->
            val s = dioWorldSlots(n)
            assertEquals(n, s.size)
            assertEquals(s, dioWorldSlots(n))
            s.forEach { o -> assertTrue("$o", o.x in 0.1f..0.9f && o.y in 0.1f..0.9f) }
        }
    }
}
