package com.riyo.app.domain

import com.riyo.app.domain.engine.AreaState
import com.riyo.app.domain.engine.SpaceLens
import com.riyo.app.domain.engine.SpaceStat
import com.riyo.app.domain.engine.SpaceSummary
import com.riyo.app.domain.engine.SpaceTier
import com.riyo.app.domain.engine.SpaceVolume
import com.riyo.app.domain.engine.SpioMap
import com.riyo.app.domain.engine.SpioPeriod
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** Spio as a map: states, sizes, activity and words come only from real counts and times. */
class SpioMapTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = ZonedDateTime.of(2026, 10, 1, 21, 30, 0, 0, zone).toInstant().toEpochMilli()
    private fun at(h: Int, m: Int = 0) = ZonedDateTime.of(2026, 10, 1, h, m, 0, 0, zone).toInstant().toEpochMilli()

    private fun lens(c: Category, total: Int, needs: Int = 0, tier: SpaceTier = if (total > 0) SpaceTier.CALM else SpaceTier.QUIET,
                     stats: List<SpaceStat> = emptyList(), pulse: List<Int> = listOf(0, 0, 0, 0, 0, 0, total), headline: String? = null) =
        SpaceLens(SpaceSummary(c, total, needs, 0, null, stats = stats), headline, pulse, null, SpaceVolume.SMART, tier, false)

    private var id = 0L
    private fun n(c: Category, time: Long): RiyoNotification =
        Msg.run(Msg.app("com.synthetic.${c.name.lowercase()}", c.label, "t", "x", 0)).copy(id = ++id, postedAt = time, category = c)

    @Test fun statesDescribeNowAndNeverRank() {
        val lenses = listOf(
            lens(Category.FINANCE, 8, needs = 2, stats = listOf(SpaceStat(3, "transaction", "transactions"))),
            lens(Category.PERSONAL, 20, stats = listOf(SpaceStat(5, "conversation", "conversations"), SpaceStat(4, "person", "people"))),
            lens(Category.SHOPPING, 3, tier = SpaceTier.ACTIVE, headline = "1 order on the way"),
            lens(Category.NEWS, 0, pulse = listOf(2, 1, 0, 0, 0, 0, 0)),
            lens(Category.ENTERTAINMENT, 0, pulse = List(7) { 0 }),
        )
        val items = List(20) { n(Category.PERSONAL, at(21, it)) } + List(8) { n(Category.FINANCE, at(9)) } + List(3) { n(Category.SHOPPING, at(12)) }
        val nodes = SpioMap.nodes(lenses, items, SpioPeriod.TODAY, now, zone).associateBy { it.lens.summary.space }
        assertEquals(AreaState.ATTENTION, nodes.getValue(Category.FINANCE).state)
        assertEquals("activity in the last hour", AreaState.ACTIVE, nodes.getValue(Category.PERSONAL).state)
        assertEquals("a live event", AreaState.ACTIVE, nodes.getValue(Category.SHOPPING).state)
        assertEquals(AreaState.QUIET, nodes.getValue(Category.NEWS).state)
        assertEquals(AreaState.EMPTY, nodes.getValue(Category.ENTERTAINMENT).state)
        // Meaning first, the count second.
        assertEquals("5 conversations · 4 people", nodes.getValue(Category.PERSONAL).primary)
        assertEquals("1 order on the way", nodes.getValue(Category.SHOPPING).primary)
        // Size follows activity; the busiest is 1, quiet areas 0.
        assertEquals(1f, nodes.getValue(Category.PERSONAL).weight, 0.001f)
        assertTrue(nodes.getValue(Category.FINANCE).weight in 0.5f..0.8f)
        assertEquals(0f, nodes.getValue(Category.NEWS).weight, 0f)
        // Activity is real: 20 items at 9 PM.
        assertEquals(20, nodes.getValue(Category.PERSONAL).activity[21])
        assertEquals(20 to 22, nodes.getValue(Category.PERSONAL).peak)
        assertNull("too few to call a peak", nodes.getValue(Category.SHOPPING).peak)

        assertEquals(listOf(Category.FINANCE), SpioMap.needsYou(nodes.values.toList()).map { it.lens.summary.space })
        assertEquals(setOf(Category.PERSONAL, Category.SHOPPING), SpioMap.activeNow(nodes.values.toList()).map { it.first.lens.summary.space }.toSet())
        assertEquals("31 notifications · 3 areas", SpioMap.countLine(nodes.values.toList()))
    }

    @Test fun theSummaryIsFromTheNumbers() {
        fun nodes(vararg ls: SpaceLens) = SpioMap.nodes(ls.toList(), emptyList(), SpioPeriod.TODAY, now, zone)
        assertEquals("Most of your digital activity is in Personal and Work today.",
            SpioMap.summary(nodes(lens(Category.PERSONAL, 40, tier = SpaceTier.ACTIVE), lens(Category.WORK, 30), lens(Category.NEWS, 5)), SpioPeriod.TODAY))
        assertEquals("Most of your digital activity is in Personal today.",
            SpioMap.summary(nodes(lens(Category.PERSONAL, 60, tier = SpaceTier.ACTIVE), lens(Category.WORK, 10), lens(Category.NEWS, 8)), SpioPeriod.TODAY))
        assertEquals("Personal is most active today; News is quiet.",
            SpioMap.summary(nodes(lens(Category.PERSONAL, 30, tier = SpaceTier.ACTIVE), lens(Category.WORK, 12), lens(Category.SOCIAL, 12), lens(Category.SHOPPING, 12),
                lens(Category.NEWS, 0, pulse = listOf(1, 0, 0, 0, 0, 0, 0))), SpioPeriod.TODAY))
        assertEquals("Most areas are quiet right now.", SpioMap.summary(nodes(lens(Category.WORK, 2), lens(Category.NEWS, 1)), SpioPeriod.TODAY))
        assertEquals("Everything is quiet.", SpioMap.summary(nodes(lens(Category.WORK, 0)), SpioPeriod.TODAY))
        assertEquals("Your areas were quiet this week.", SpioMap.summary(nodes(lens(Category.WORK, 0)), SpioPeriod.WEEK))
    }

    @Test fun theWeekUsesTheAreasOwnPulseAndNeverAPeak() {
        val l = lens(Category.WORK, 12, pulse = listOf(1, 2, 3, 0, 2, 1, 3))
        val node = SpioMap.nodes(listOf(l), emptyList(), SpioPeriod.WEEK, now, zone).single()
        assertEquals(listOf(1, 2, 3, 0, 2, 1, 3), node.activity)
        assertNull(node.peak)
    }

    @Test fun noGameWords() {
        val words = listOf(SpioMap.summary(emptyList(), SpioPeriod.TODAY)) + AreaState.entries.map { it.label }
        val banned = Regex("(?i)score|points|level up|streak|rank|best|winning|xp|badge")
        words.forEach { assertFalse(it, banned.containsMatchIn(it)) }
    }
}
