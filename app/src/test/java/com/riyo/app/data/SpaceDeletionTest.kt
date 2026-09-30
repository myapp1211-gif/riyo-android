package com.riyo.app.data

import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.CategorySource
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Deleting or disabling a Space never deletes notifications, and every item lands somewhere valid. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SpaceDeletionTest {
    private val f = RepoFixture()
    @After fun tearDown() = f.close()

    private val amazon = "in.amazon.mShop.android.shopping"

    @Test fun deletingASpaceKeepsNotificationsAndFallsBackToRiyosChoice() = runBlocking {
        val deals = f.repo.createSpace("Deals").second!!
        val moved = f.ingest(amazon, "Amazon", "Arriving today", "Your package is out for delivery.")
        val kept = f.ingest("com.whatsapp", "WhatsApp", "Amma", "Call me", sender = "Amma")
        f.repo.moveToSpace(moved, deals.id)
        assertEquals(deals.id, f.get(moved).spaceId)
        val before = f.all().size

        f.repo.deleteSpace(deals.id)

        assertEquals(before, f.all().size)                           // nothing deleted
        val back = f.get(moved)
        assertEquals(Category.SHOPPING.name, back.spaceId)            // Riyo's own choice again
        assertEquals(CategorySource.SYSTEM, back.categorySource)
        assertNull(f.db.notifications().getById(moved)!!.overrideSpace)
        assertEquals(Category.PERSONAL, f.get(kept).category)         // unrelated items untouched
    }

    @Test fun deletingASpaceRemovesRulesAndMutesPointingAtIt() = runBlocking {
        val deals = f.repo.createSpace("Deals").second!!
        f.repo.setSpaceRule(amazon, "Amazon", null, deals.id)
        f.repo.addRule(RuleScope.CATEGORY, RuleAction.MUTE, "Deals", spaceId = deals.id)
        f.repo.addRule(RuleScope.APP, RuleAction.MUTE, "Instagram", packageName = "com.instagram.android")
        val item = f.ingest(amazon, "Amazon", "Arriving today", "Your package is out for delivery.")
        assertEquals(deals.id, f.get(item).spaceId)
        assertEquals(CategorySource.RULE, f.get(item).categorySource)

        f.repo.deleteSpace(deals.id)

        assertEquals(listOf("com.instagram.android"), f.rules().map { it.packageName })   // only the unrelated rule is left
        assertEquals(Category.SHOPPING.name, f.get(item).spaceId)
    }

    @Test fun afterDeleteTheNextRuleApplies() = runBlocking {
        val deals = f.repo.createSpace("Deals").second!!
        f.repo.setSpaceRule(amazon, "Amazon", null, Category.FINANCE)     // app rule → Money
        val item = f.ingest(amazon, "Amazon", "Refund", "Your refund is on its way")
        f.repo.moveToSpace(item, deals.id)                                 // per-item override → Deals
        assertEquals(deals.id, f.get(item).spaceId)
        f.repo.deleteSpace(deals.id)
        assertEquals(Category.FINANCE.name, f.get(item).spaceId)           // deterministic: override gone → app rule
        assertEquals(CategorySource.RULE, f.get(item).categorySource)
    }

    @Test fun disableIsReversible() = runBlocking {
        val deals = f.repo.createSpace("Deals").second!!
        val item = f.ingest(amazon, "Amazon", "Arriving today", "Your package is out for delivery.")
        f.repo.moveToSpace(item, deals.id)
        f.repo.setSpaceEnabled(deals.id, false)
        assertEquals(Category.SHOPPING.name, f.get(item).spaceId)
        assertEquals(deals.id, f.db.notifications().getById(item)!!.overrideSpace)   // the user's choice is remembered
        f.repo.setSpaceEnabled(deals.id, true)
        assertEquals(deals.id, f.get(item).spaceId)
        assertTrue(f.all().isNotEmpty())
    }

    @Test fun newItemsDoNotGoToADisabledSpace() = runBlocking {
        val deals = f.repo.createSpace("Deals").second!!
        f.repo.setSpaceRule(amazon, "Amazon", null, deals.id)
        f.repo.setSpaceEnabled(deals.id, false)
        val item = f.ingest(amazon, "Amazon", "Arriving today", "Your package is out for delivery.")
        assertEquals(Category.SHOPPING.name, f.get(item).spaceId)
    }
}
