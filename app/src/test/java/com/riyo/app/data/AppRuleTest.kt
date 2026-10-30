package com.riyo.app.data

import com.riyo.app.domain.engine.AppAttention
import com.riyo.app.domain.engine.AppRules
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.data.repository.toDomainRules
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The App rule sheet: Space, Attention and Collection per app, in the existing rule lanes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppRuleTest {
    private val f = RepoFixture()
    @After fun tearDown() = f.close()

    private val amazon = "in.amazon.mShop.android.shopping"
    private val youtube = "com.google.android.youtube"
    private suspend fun state(pkg: String) = AppRules.stateFor(pkg, f.rules().toDomainRules())

    @Test fun noRuleMeansRiyoDecides() = runBlocking {
        val s = state(amazon)
        assertFalse(s.hasRule)
        assertEquals("Riyo decides", AppRules.summary(s) { it })
    }

    @Test fun spaceAndAttentionAreIndependentLanes() = runBlocking {
        val deals = f.repo.createSpace("Deals").second!!
        f.repo.applyAppRule(amazon, "Amazon", deals.id, AppAttention.PRIORITY, collect = true)
        val s = state(amazon)
        assertEquals(deals.id, s.spaceId)
        assertEquals(AppAttention.PRIORITY, s.attention)
        assertTrue(s.collect)
        assertEquals(2, f.rules().size)                                   // one Space rule + one priority rule
        assertEquals("Always in Deals · Riyo priority", AppRules.summary(s) { f.runCatchingLabel(it, deals.name) })

        // Changing attention keeps the Space rule, and vice versa.
        f.repo.applyAppRule(amazon, "Amazon", deals.id, AppAttention.IGNORE, collect = true)
        assertEquals(deals.id, state(amazon).spaceId)
        assertEquals(AppAttention.IGNORE, state(amazon).attention)
        f.repo.applyAppRule(amazon, "Amazon", Category.SHOPPING.name, AppAttention.IGNORE, collect = true)
        assertEquals(Category.SHOPPING.name, state(amazon).spaceId)
        assertEquals(2, f.rules().size)
    }

    @Test fun appRuleRoutesAndRanksNewNotifications() = runBlocking {
        f.repo.applyAppRule(youtube, "YouTube", null, AppAttention.IGNORE, collect = true)
        val id = f.ingest(youtube, "YouTube", "New video", "A channel you follow posted")
        assertEquals(PriorityLevel.NOISE, f.get(id).level)
        f.repo.applyAppRule(youtube, "YouTube", null, AppAttention.NORMAL, collect = true)
        assertTrue(f.rules().isEmpty())
        assertTrue(f.get(id).level != PriorityLevel.NOISE || f.get(id).score < 20)      // back to Riyo's own ranking
    }

    @Test fun dontCollectStopsStoringAndErases() = runBlocking {
        f.ingest(youtube, "YouTube", "New video", "posted")
        f.repo.applyAppRule(youtube, "YouTube", null, AppAttention.NORMAL, collect = false)
        assertFalse(state(youtube).collect)
        assertEquals("Not collected", AppRules.summary(state(youtube)) { it })
        assertTrue(f.all().none { it.packageName == youtube })
        assertEquals(null, f.repo.ingest(com.riyo.app.domain.model.RawNotification("y2", youtube, "YouTube", "t", "x", postedAt = 1)))
        f.repo.applyAppRule(youtube, "YouTube", null, AppAttention.NORMAL, collect = true)
        assertTrue(state(youtube).collect)
    }

    @Test fun removeRuleClearsEverythingForTheApp() = runBlocking {
        f.repo.applyAppRule(amazon, "Amazon", Category.FINANCE.name, AppAttention.PRIORITY, collect = true)
        val id = f.ingest(amazon, "Amazon", "Refund", "Refund initiated")
        assertEquals(Category.FINANCE.name, f.get(id).spaceId)
        f.repo.removeAppRules(amazon)
        assertTrue(f.rules().isEmpty())
        assertEquals(Category.SHOPPING.name, f.get(id).spaceId)
    }

    @Test fun muteFromTheAppRuleSheetNeverHidesSafetyEvents() = runBlocking {
        val sms = "com.google.android.apps.messaging"
        val vault = f.repo.createSpace("Vault").second!!
        f.repo.applyAppRule(sms, "Messages", vault.id, AppAttention.IGNORE, collect = true)
        val fraud = f.ingest(sms, "Messages", "AX-SBIINB", "Suspicious transaction of Rs 9,999 on your card XX1234. If not done by you, call the bank.")
        val failed = f.ingest(sms, "Messages", "AX-ICICIB", "Your payment of Rs 1,200 has failed.")
        val login = f.ingest(sms, "Messages", "SECURITY", "New login to your account from an unknown device.")
        val chatter = f.ingest(sms, "Messages", "Ravi", "see you at 5", sender = "Ravi")
        listOf(fraud, failed, login).forEach { id ->
            assertTrue(f.get(id).level.needsAttention)                         // safety floor holds
            assertEquals(vault.id, f.get(id).spaceId)                          // and it still lives where the user put the app
        }
        assertEquals(PriorityLevel.NOISE, f.get(chatter).level)               // ordinary items are muted as asked
    }

    @Test fun learnedSpaceRuleIsShownAsLearned() = runBlocking {
        f.repo.acceptSpaceSuggestion(amazon, "Amazon", Category.SHOPPING.name)
        assertTrue(state(amazon).spaceLearned)
        assertEquals(RuleAction.MOVE_TO_SPACE.name, f.rules().single().action)
    }

    private fun RepoFixture.runCatchingLabel(id: String, name: String) = if (id.startsWith("custom:")) name else id
}
