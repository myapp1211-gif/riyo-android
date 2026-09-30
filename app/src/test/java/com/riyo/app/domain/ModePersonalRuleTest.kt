package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.ModePolicy
import com.riyo.app.domain.engine.ModeTreatment
import com.riyo.app.domain.engine.ModeWhy
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Personal rules stay true in every mode; the mode changes attention, never the Space. */
class ModePersonalRuleTest {
    private val amazonInShopping = note(space = Category.SHOPPING, level = PriorityLevel.IMPORTANT, app = "Amazon")

    @Test fun modeNeverMovesAnythingToAnotherSpace() {
        AttentionMode.entries.forEach { m ->
            val plan = AttentionPlanner.planWithGuard(listOf(amazonInShopping), now, zone, ModeContext(m))
            (plan.all + plan.heldBack).forEach { assertEquals(Category.SHOPPING.name, it.spaceId) }
        }
        val custom = amazonInShopping.copy(customSpaceId = "custom:deals")
        AttentionPlanner.planWithGuard(listOf(custom), now, zone, ModeContext(AttentionMode.FOCUS)).heldBack
            .forEach { assertEquals("custom:deals", it.spaceId) }
    }

    @Test fun prioritizeRuleIsRespectedAndOnlySoftenedInSleep() {
        val prioritized = note(space = Category.SOCIAL, level = PriorityLevel.IMPORTANT).copy(reasonCodes = setOf(Reason.RULE_PRIORITIZE))
        listOf(AttentionMode.WORK, AttentionMode.FOCUS, AttentionMode.WEEKEND).forEach { m ->
            val d = ModePolicy.decide(prioritized, ModeContext(m), now)
            assertEquals(ModeTreatment.SURFACE, d.treatment)
            assertEquals(ModeWhy.YOUR_RULE, d.why)
        }
        assertEquals(ModeTreatment.DEFER, ModePolicy.decide(prioritized, ModeContext(AttentionMode.SLEEP), now).treatment)   // still visible, later
    }

    @Test fun aPinnedItemAlwaysSurfaces() {
        val pinned = note(space = Category.SOCIAL, level = PriorityLevel.LOW, pinned = true)
        AttentionMode.entries.forEach { assertEquals(ModeTreatment.SURFACE, ModePolicy.decide(pinned, ModeContext(it), now).treatment) }
    }

    @Test fun muteStaysMutedInEveryMode() {
        val muted = note(space = Category.WORK, level = PriorityLevel.NOISE).copy(reasonCodes = setOf(Reason.RULE_MUTE))
        AttentionMode.entries.forEach { m ->
            val plan = AttentionPlanner.planWithGuard(listOf(muted), now, zone, ModeContext(m))
            assertTrue(m.name, plan.all.isEmpty())
        }
    }
}
