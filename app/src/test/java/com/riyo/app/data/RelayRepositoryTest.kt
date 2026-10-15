package com.riyo.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.domain.behaviour.UsageSession
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.RelayKind
import com.riyo.app.domain.engine.RelayPolicy
import com.riyo.app.domain.engine.RuleBasedEventExtractor
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.ShadeReaction
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId

/** docs/RIYO_RELAY_ALGORITHM.md §4, §5, §8, §9 against the real repository and Room. Synthetic messages only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RelayRepositoryTest {
    private lateinit var db: RiyoDatabase
    private lateinit var repo: NotificationRepository
    private var relayAll = true
    private val refreshed = mutableListOf<Set<String>>()
    private val wa = "com.whatsapp"
    private val now = System.currentTimeMillis()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build()
        repo = NotificationRepository(db, settings = { RiyoSettings(processingEnabled = true, relayOnSince = if (relayAll) 0L else null) },
            processor = NotificationProcessor(extractor = RuleBasedEventExtractor(ZoneId.of("Asia/Kolkata"))),
            relayRefresh = { refreshed += it })
    }
    @After fun tearDown() = db.close()

    private suspend fun msg(key: String, who: String, text: String, ago: Long = 60_000L, group: String? = null) = repo.ingest(
        RawNotification(key, wa, "WhatsApp", group ?: who, text, sender = who, isGroupConversation = group != null, androidCategory = "msg",
            postedAt = now - ago, messageAt = now - ago))!!.id

    @Test fun postFailed_theOriginalStays_neverALoss() = runBlocking {
        val id = msg("k1", "Asha", "Are we still on for dinner?")
        val marked = repo.markRelayed("k1")
        assertEquals(listOf(id), marked)
        repo.unmarkRelayed(marked)                                               // Riyo couldn't post
        val n = repo.get(id)!!
        assertEquals(ShadeReaction.NONE, n.reaction)
        assertTrue("not in Riyo's notifications", repo.relayWaiting(wa).isEmpty())
        assertEquals(AttentionState.OPEN, AttentionLifecycle.effectiveState(n, now))
    }

    @Test fun relayedIsNotHandled_itWaits_andSeenInTheAppClearsIt_evenWithRelayAll() = runBlocking {
        val id = msg("k1", "Asha", "Are we still on for dinner?", ago = 5 * 60_000L)
        assertFalse(repo.hasRelayWaiting())
        repo.markRelayed("k1")
        assertTrue("the seen-in-app watcher has work", repo.hasRelayWaiting())
        assertEquals("relayed never completes anything", AttentionState.OPEN, AttentionLifecycle.effectiveState(repo.get(id)!!, now))
        assertEquals(listOf(id), repo.relayWaiting(wa).map { it.id })
        // WhatsApp isn't a chosen app; relay-all still lets opening it mark what was relayed as seen.
        assertEquals(1, repo.reconcileSeenInApp(listOf(UsageSession(wa, now - 60_000L, now - 20_000L)), now))
        assertEquals(ShadeReaction.SEEN_IN_APP, repo.get(id)!!.reaction)
        assertTrue(repo.relayWaiting(wa).isEmpty())
        assertEquals("Riyo's notifications for WhatsApp catch up", listOf(setOf(wa)), refreshed)
    }

    @Test fun handledOrOpenedInRiyo_leavesRiyosNotifications() = runBlocking {
        val a = msg("k1", "Asha", "Dinner at 8?")
        val r = msg("k2", "Ravi", "Call me when free", ago = 30_000L)
        repo.markRelayed("k1"); repo.markRelayed("k2")
        repo.markHandled(a)
        assertEquals(listOf(r), repo.relayWaiting(wa).map { it.id })
        repo.markOpened(r)
        assertTrue(repo.relayWaiting(wa).isEmpty())
        assertTrue(refreshed.all { it == setOf(wa) } && refreshed.size >= 2)
    }

    @Test fun tappingRiyosAlert_marksThatChatSeen_only() = runBlocking {
        val a = msg("k1", "Asha", "Dinner at 8?")
        val r = msg("k2", "Ravi", "Call me when free", ago = 30_000L)
        repo.markRelayed("k1"); repo.markRelayed("k2")
        repo.reactedToRelay(wa, listOf(a), ShadeReaction.OPENED)
        assertEquals("SOURCE_OPENED via the relay", ShadeReaction.OPENED, repo.get(a)!!.reaction)
        assertEquals("Contract v4 Decision 2: never handled", AttentionState.OPEN, AttentionLifecycle.effectiveState(repo.get(a)!!, now))
        assertEquals(listOf(r), repo.relayWaiting(wa).map { it.id })
        // Swiping the bundle away: RELAY_DISMISSED; it doesn't come back, and it is not handled either.
        repo.reactedToRelay(wa, listOf(r, a), ShadeReaction.DISMISSED)
        assertEquals(ShadeReaction.RELAY_DISMISSED, repo.get(r)!!.reaction)
        assertEquals(AttentionState.OPEN, repo.get(r)!!.state)
        assertEquals("only what still waited is touched", ShadeReaction.OPENED, repo.get(a)!!.reaction)
        assertTrue(repo.relayWaiting(wa).isEmpty())
    }

    @Test fun aChatWhoseNotificationAlsoShowsACode_isKeptOnThePhone() = runBlocking {
        // Same Android notification (one chat key): the code arrived first, then a message.
        msg("chat", "Bank Helpdesk", "482913 is your OTP for login. Do not share.", ago = 120_000L)
        val later = msg("chat", "Bank Helpdesk", "Thanks for contacting us", ago = 30_000L)
        assertEquals(RelayKind.KEEP_ON_PHONE, repo.relayDecision(later, "msg", false, canNotify = true)!!.second.kind)
    }

    /** A14 (DRAFT) point 5: with the smaller protected set, only a code (or a ringing call or alarm) under the same notification keeps it. */
    @Test fun a14_onlyACodeSharingTheNotificationKeepsIt_moneyDoesNot() = runBlocking {
        msg("chatA", "Bank Helpdesk", "482913 is your OTP for login. Do not share.", ago = 120_000L)
        val withCode = msg("chatA", "Bank Helpdesk", "Thanks for contacting us", ago = 30_000L)
        val d = repo.relayDecision(withCode, "msg", false, canNotify = true)!!.second
        assertEquals(RelayKind.KEEP_ON_PHONE, d.kind)
        assertEquals("shares its notification with something that stays", d.reason)
        msg("chatB", "Bank Helpdesk", "Rs.4,500.00 debited from A/c XX12 for UPI payment", ago = 120_000L)
        val withMoney = msg("chatB", "Bank Helpdesk", "Thanks for contacting us again", ago = 30_000L)
        assertNotEquals(RelayKind.KEEP_ON_PHONE, repo.relayDecision(withMoney, "msg", false, canNotify = true)!!.second.kind)
    }

    @Test fun anAppRepostingWhatRiyoRelayed_isTakenAwayQuietly() = runBlocking {
        val id = msg("k1", "Asha", "Dinner at 8?")
        repo.markRelayed("k1")
        // Same key, same content → same row (dedupe); the decision is ALREADY_RELAYED: no second ping.
        val again = msg("k1", "Asha", "Dinner at 8?")
        assertEquals(id, again)
        assertEquals(RelayKind.ALREADY_RELAYED, repo.relayDecision(again, "msg", false, canNotify = true)!!.second.kind)
        assertTrue(repo.relayedStillShowing(listOf("k1", "other")) == listOf("k1"))
    }

    @Test fun priorityTicks_areTheRules_andTheRelayAlertsForThem() = runBlocking {
        repeat(3) { msg("a$it", "Asha", "Message $it", ago = (it + 1) * 60_000L) }
        msg("g1", "Ravi", "Who's bringing cake?", group = "Family")
        val list = repo.priorityCandidates()
        assertEquals(setOf("Asha", "Family"), list.map { it.name }.toSet())
        assertFalse(list.any { it.priority })
        val asha = list.first { it.name == "Asha" }
        val family = list.first { it.name == "Family" }
        assertTrue("people before groups", list.indexOf(asha) < list.indexOf(family))
        repo.setPriority(asha, true)
        repo.setPriority(family, true)
        val rules = db.rules().getAll()
        assertEquals(2, rules.count { it.action == RuleAction.PRIORITIZE.name })
        assertTrue(repo.priorityCandidates().all { it.priority })
        // Decision 1-B (owner 2026-10-05): a priority tick always alerts, a person and a group alike.
        val fresh = msg("a9", "Asha", "Are you home?", ago = 10_000L)
        val inGroup = msg("g2", "Mom", "Dinner's ready", group = "Family", ago = 5_000L)
        for (id in listOf(fresh, inGroup)) {
            val d = repo.relayDecision(id, "msg", false, canNotify = true)!!.second
            assertEquals(d.toString(), RelayKind.ALERT, d.kind)
        }
        // Untick: back to bundled.
        repo.setPriority(asha.copy(priority = true), false)
        assertEquals(RelayKind.BUNDLE, repo.relayDecision(msg("a10", "Asha", "ok", ago = 1_000L), "msg", false, canNotify = true)!!.second.kind)
        assertTrue(RelayPolicy.ALERTS_PER_HOUR > 0)
    }

    @Test fun relayOff_nothingChanges() = runBlocking {
        relayAll = false
        val id = msg("k1", "Asha", "Dinner at 8?")
        assertEquals(RelayKind.KEEP_ON_PHONE, repo.relayDecision(id, "msg", false, canNotify = true)!!.second.kind)
        // Fix 3: the visit is still recorded (it takes the item out of Home for every app), but the relay does nothing.
        assertEquals(1, repo.reconcileSeenInApp(listOf(UsageSession(wa, now - 30_000L, now - 10_000L)), now))
        assertEquals(ShadeReaction.SEEN_IN_APP, repo.get(id)!!.reaction)
        assertTrue("the relay is not touched", refreshed.isEmpty())
        assertTrue(repo.relayWaiting(wa).isEmpty())
    }
}
