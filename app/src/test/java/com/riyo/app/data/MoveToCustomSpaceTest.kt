package com.riyo.app.data

import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.CategorySource
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleOrigin
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Moving to a custom Space is a personal layer: the classifier's answer is never rewritten. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MoveToCustomSpaceTest {
    private val f = RepoFixture()
    @After fun tearDown() = f.close()

    private val amazon = "in.amazon.mShop.android.shopping"
    private val sms = "com.google.android.apps.messaging"

    @Test fun itemOverrideToACustomSpaceKeepsTheSystemCategory() = runBlocking {
        val finance = f.repo.createSpace("Investments").second!!
        val id = f.ingest(amazon, "Amazon", "Arriving today", "Your package is out for delivery.")
        f.repo.moveToSpace(id, finance.id)
        val n = f.get(id)
        assertEquals(Category.SHOPPING, n.systemCategory)          // global understanding unchanged
        assertEquals(finance.id, n.spaceId)                        // lives in the user's Space
        assertEquals(finance.id, n.customSpaceId)
        assertEquals(CategorySource.OVERRIDE, n.categorySource)
        assertEquals(Category.SHOPPING, n.category)                // scoring still reads it as shopping
    }

    @Test fun moneyMovedIntoACustomSpaceIsStillReadAsMoney() = runBlocking {
        val inv = f.repo.createSpace("Investments").second!!
        val id = f.ingest(sms, "Messages", "AX-SBIINB", "Rs.45,000 debited from A/c XX4521 to ZERODHA BROKING")
        f.repo.moveToSpace(id, inv.id)
        val n = f.get(id)
        assertEquals(inv.id, n.spaceId)
        assertEquals(EventType.DEBIT, n.event?.type)               // parsing unaffected
        assertTrue(n.level.needsAttention)                         // scoring unaffected
    }

    @Test fun alwaysMoveThisAppAppliesToFutureItemsAndIsRemovable() = runBlocking {
        val shopping = f.repo.createSpace("Deals").second!!
        val first = f.ingest(amazon, "Amazon", "Sale", "Up to 70% off")
        f.repo.moveToSpace(first, shopping.id, always = true)
        val rule = f.rules().single { it.action == RuleAction.MOVE_TO_SPACE.name }
        assertEquals(shopping.id, rule.targetSpace)
        assertEquals(RuleOrigin.USER.name, rule.origin)
        assertNull(f.db.notifications().getById(first)!!.overrideSpace)        // the rule carries it, not the item

        val later = f.ingest(amazon, "Amazon", "Arriving today", "Your package is out for delivery.")
        assertEquals(shopping.id, f.get(later).spaceId)
        assertEquals(CategorySource.RULE, f.get(later).categorySource)
        assertEquals(Category.SHOPPING, f.get(later).systemCategory)

        f.repo.removeRule(rule.id)
        assertEquals(Category.SHOPPING.name, f.get(later).spaceId)             // back to Riyo's choice
    }

    @Test fun senderRuleTargetsOnlyThatSender() = runBlocking {
        val family = f.repo.createSpace("Family").second!!
        f.repo.setSpaceRule("com.whatsapp", "WhatsApp", "Amma", family.id)
        val amma = f.ingest("com.whatsapp", "WhatsApp", "Amma", "Call me", sender = "Amma")
        val dev = f.ingest("com.whatsapp", "WhatsApp", "Dev", "ping", sender = "Dev")
        assertEquals(family.id, f.get(amma).spaceId)
        assertEquals(Category.PERSONAL.name, f.get(dev).spaceId)
    }

    @Test fun alwaysForThisSenderCreatesASenderRuleOnly() = runBlocking {
        val shopping = Category.SHOPPING
        val sms = "com.google.android.apps.messaging"
        val promo = f.ingest(sms, "Messages", "VM-SCMCS", "Your order is confirmed", sender = "VM-SCMCS")
        f.repo.moveToSpace(promo, shopping.name, always = true, forSender = true)
        val rule = f.rules().single()
        assertEquals("SENDER", rule.scope)
        assertEquals("VM-SCMCS", rule.sender)
        assertEquals(shopping.name, rule.targetSpace)
        val next = f.ingest(sms, "Messages", "VM-SCMCS", "Your order has shipped", sender = "VM-SCMCS")
        val friend = f.ingest(sms, "Messages", "Ravi", "see you soon", sender = "Ravi")
        assertEquals(shopping.name, f.get(next).spaceId)
        assertEquals(CategorySource.RULE, f.get(next).categorySource)
        assertEquals(Category.PERSONAL.name, f.get(friend).spaceId)   // other senders of the same app untouched
    }

    @Test fun justThisDoesNotCreateARule() = runBlocking {
        val deals = f.repo.createSpace("Deals").second!!
        val id = f.ingest(amazon, "Amazon", "Sale", "Up to 70% off")
        f.repo.moveToSpace(id, deals.id, always = false)
        assertEquals(deals.id, f.get(id).spaceId)
        assertTrue(f.rules().isEmpty())
        val next = f.ingest(amazon, "Amazon", "Sale 2", "Up to 60% off")
        assertEquals(Category.SHOPPING.name, f.get(next).spaceId)
    }

    @Test fun moveBackToADefaultSpaceWorks() = runBlocking {
        val deals = f.repo.createSpace("Deals").second!!
        val id = f.ingest(amazon, "Amazon", "Sale", "Up to 70% off")
        f.repo.moveToSpace(id, deals.id)
        f.repo.moveToSpace(id, Category.SHOPPING)
        assertEquals(Category.SHOPPING.name, f.get(id).spaceId)
        assertEquals(CategorySource.SYSTEM, f.get(id).categorySource)
    }
}
