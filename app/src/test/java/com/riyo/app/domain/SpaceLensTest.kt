package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.DAY
import com.riyo.app.domain.Fixtures.HOUR
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.engine.SpaceLenses
import com.riyo.app.domain.engine.SpaceTier
import com.riyo.app.domain.engine.SpaceVolume
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 4D: each Space answers its own question, with its week and its volume (synthetic data). */
class SpaceLensTest {
    private fun lenses(items: List<RiyoNotification>, rules: List<Rule> = emptyList(), declined: Set<String> = emptySet()) =
        SpaceLenses.build(Dashboard.summarizeSpaces(items.filter { now - it.postedAt <= DAY }, now, zone), items, rules, now, zone, declined, inputs = com.riyo.app.domain.engine.AttentionInputs.NONE)
            .associateBy { it.id }

    @Test fun moneyLeadsWithWhatIsDue() {
        val card = note(title = "HDFC", text = "Pay Rs 12,480", app = "HDFC Bank", pkg = "com.hdfc", space = Category.FINANCE,
            event = Fixtures.event(EventType.CARD_DUE, amount = 12480.0, dueAt = now + 20 * HOUR))
        val l = lenses(listOf(card)).getValue(Category.FINANCE.name)
        assertEquals("Card payment · Tomorrow", l.lens)
        assertEquals(SpaceTier.ACTIVE, l.tier)
        assertFalse(l.lens!!.contains("12"))
    }

    // Spio says what it counts (open chats, last 24 h); "waiting on you" is Home's term (docs/PEOPLE_COUNTS.md).
    @Test fun personalSaysWhoIsWaitingWithoutNames() {
        val a = note(level = PriorityLevel.IMPORTANT, space = Category.PERSONAL, title = "Asha", sender = "Asha", app = "WhatsApp", pkg = "com.whatsapp", minutesAgo = 150)
        val b = note(level = PriorityLevel.IMPORTANT, space = Category.PERSONAL, title = "Ravi", sender = "Ravi", app = "WhatsApp", pkg = "com.whatsapp", minutesAgo = 20)
        val l = lenses(listOf(a, b)).getValue(Category.PERSONAL.name)
        assertEquals("2 people in open chats · last 24 h", l.lens)
        assertFalse(l.lens!!.contains("Asha"))
    }

    @Test fun pulseCountsTheLastSevenDaysTodayLast() {
        val items = listOf(0L, 0L, 1L, 3L, 6L).map { d -> note(level = PriorityLevel.LOW, space = Category.NEWS, title = "N", minutesAgo = d * 24 * 60 + 5) }
        val p = lenses(items).getValue(Category.NEWS.name).pulse
        assertEquals(7, p.size)
        assertEquals(listOf(1, 0, 0, 1, 0, 1, 2), p)
    }

    @Test fun mostlyNoiseOffersHoldQuietlyOnceAndNeverForMoney() {
        val promos = (1..12).map { note(level = PriorityLevel.NOISE, space = Category.SHOPPING, title = "Sale", app = "ShopX", pkg = "com.shopx", minutesAgo = it * 300L) }
        assertTrue(lenses(promos).getValue(Category.SHOPPING.name).suggestQuiet)
        assertFalse(lenses(promos, declined = setOf("space:SHOPPING")).getValue(Category.SHOPPING.name).suggestQuiet)
        val bank = (1..12).map { note(level = PriorityLevel.NOISE, space = Category.FINANCE, title = "Offer", minutesAgo = it * 300L) }
        assertFalse(lenses(bank).getValue(Category.FINANCE.name).suggestQuiet)
    }

    @Test fun volumeReadsTheSpaceRules() {
        fun rule(a: RuleAction) = Rule(scope = RuleScope.CATEGORY, action = a, category = Category.SOCIAL, label = "Social")
        val item = listOf(note(space = Category.SOCIAL, title = "x"))
        assertEquals(SpaceVolume.SMART, lenses(item).getValue("SOCIAL").volume)
        assertEquals(SpaceVolume.QUIET, lenses(item, listOf(rule(RuleAction.QUIET))).getValue("SOCIAL").volume)
        assertEquals(SpaceVolume.QUIET, lenses(item, listOf(rule(RuleAction.MUTE))).getValue("SOCIAL").volume)
        assertEquals(SpaceVolume.ALWAYS, lenses(item, listOf(rule(RuleAction.PRIORITIZE))).getValue("SOCIAL").volume)
    }

    @Test fun silentSpacesAreQuietAndTheOverviewSaysSo() {
        val all = lenses(listOf(note(space = Category.WORK, title = "Req", event = Fixtures.event(EventType.WORK_REQUEST))))
        assertEquals(SpaceTier.QUIET, all.getValue(Category.NEWS.name).tier)
        assertNotNull(all.getValue(Category.WORK.name).lens)
        assertEquals("1 notification today across 1 area", SpaceLenses.overview(all.values.toList()))
    }
}
