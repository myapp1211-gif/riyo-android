package com.riyo.app.data

import android.app.NotificationManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.domain.engine.RelayKind
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.ShadeReaction
import com.riyo.app.service.RelayPoster
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * MC-1 relay safety (OWNER-MC-DIRECTIVE-1012, OWNER-INTEGRATE-2-1012 (5), Contract V4 Decision 1): post first, confirm a
 * copy carrying THIS item, then mark; a visible but unrelated copy never counts; start-up reconciliation never re-posts.
 * Poster and repository against Robolectric's notification manager. Synthetic messages only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RelaySafetyDeliveryTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val nm get() = context.getSystemService(NotificationManager::class.java)
    private lateinit var db: RiyoDatabase
    private lateinit var repo: NotificationRepository
    private lateinit var poster: RelayPoster
    private var pull = false
    private val wa = "com.whatsapp"
    private val now = System.currentTimeMillis()

    @Before fun setUp() {
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        db = Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build()
        repo = NotificationRepository(db, settings = { RiyoSettings(processingEnabled = true, relayOnSince = 0L, pullMode = pull) })
        poster = RelayPoster(context, repo, CoroutineScope(Dispatchers.Unconfined))
    }
    @After fun tearDown() { nm.cancelAll(); db.close() }

    private suspend fun msg(key: String, who: String, text: String, ago: Long = 60_000L) = repo.ingest(
        RawNotification(key, wa, "WhatsApp", who, text, sender = who, androidCategory = "msg", postedAt = now - ago, messageAt = now - ago))!!.id

    private fun presented() = RelayPoster.presentedIds(nm.activeNotifications.toList(), context.packageName)
    private fun relayState(id: Long) = runBlocking { db.notifications().getById(id)!!.relayState }

    // ------------------------------------------------------------------ 1. post first

    /** The copy is built with the pending item: it carries it although nothing is marked yet. */
    @Test fun postFirst_bundleCopyCarriesTheItemBeforeItIsMarked() = runBlocking {
        val id = msg("k1", "Asha", "Dinner at 8?")
        assertTrue("posted and confirmed", poster.deliver(repo.get(id)!!, RelayKind.BUNDLE))
        assertTrue("the copy carries this item", id in presented())
        assertEquals("the poster marks nothing by itself", ShadeReaction.NONE, repo.get(id)!!.reaction)
        assertEquals(NotificationRepository.RELAY_NONE, relayState(id))
    }

    @Test fun postFirst_alertCopyCarriesTheItemBeforeItIsMarked() = runBlocking {
        val id = msg("k1", "Asha", "Dinner at 8?")
        assertTrue(poster.deliver(repo.get(id)!!, RelayKind.ALERT))
        assertTrue("the alert carries this item", id in presented())
        assertEquals(ShadeReaction.NONE, repo.get(id)!!.reaction)
    }

    /** The mark (commit) runs only after the copy carrying the item is confirmed, and the item is not marked before it. */
    @Test fun postFirst_commitRunsOnlyAfterTheConfirmedCopy() = runBlocking {
        val id = msg("k1", "Asha", "Dinner at 8?")
        var seenAtCommit: Set<Long>? = null
        var reactionAtCommit: ShadeReaction? = null
        assertTrue(poster.deliver(repo.get(id)!!, RelayKind.BUNDLE) {
            seenAtCommit = presented(); reactionAtCommit = repo.get(id)!!.reaction
            repo.markRelayed("k1").isNotEmpty()
        })
        assertTrue("the copy carried the item before the mark", id in seenAtCommit!!)
        assertEquals("not marked before the copy was confirmed", ShadeReaction.NONE, reactionAtCommit)
        assertEquals(ShadeReaction.RELAYED_BY_RIYO, repo.get(id)!!.reaction)
        assertTrue("still carried once marked", id in presented())
    }

    /** Not confirmed (Riyo can't post): commit never runs. */
    @Test fun postFailure_commitNeverRuns() = runBlocking {
        val id = msg("k1", "Asha", "Dinner at 8?")
        shadowOf(nm).setNotificationsEnabled(false)
        var committed = false
        assertFalse(poster.deliver(repo.get(id)!!, RelayKind.BUNDLE) { committed = true; true })
        assertFalse(committed)
        // A copy that can't carry the item (read meanwhile): commit never runs either, and no copy keeps it.
        shadowOf(nm).setNotificationsEnabled(true)
        repo.markAllSeen(listOf(id))
        assertFalse(poster.deliver(repo.get(id)!!, RelayKind.ALERT) { committed = true; true })
        assertFalse(committed)
        assertFalse(id in presented())
    }

    /** The commit fails (the original left the shade meanwhile): false, and the copy drops the unmarked item again. */
    @Test fun commitFails_theCopyDropsTheItem() = runBlocking {
        val a = msg("k1", "Asha", "Dinner at 8?")
        repo.markRelayed("k1")
        assertTrue(poster.deliver(repo.get(a)!!, RelayKind.BUNDLE))
        val b = msg("k2", "Ravi", "Call me when free", ago = 30_000L)
        assertFalse(poster.deliver(repo.get(b)!!, RelayKind.BUNDLE) { false })
        assertFalse("no copy keeps an unmarked item", b in presented())
        assertTrue(a in presented())
    }

    // ------------------------------------------------------------------ 2. confirmed-copy verification

    /** A bundle for the same app is showing, but it does not carry this item: not a confirmation. */
    @Test fun aVisibleBundleWithoutThisItem_isNotConfirmation() = runBlocking {
        val a = msg("k1", "Asha", "Dinner at 8?")
        repo.markRelayed("k1")
        assertTrue(poster.deliver(repo.get(a)!!, RelayKind.BUNDLE))
        val b = msg("k2", "Ravi", "Call me when free", ago = 30_000L)
        repo.markAllSeen(listOf(b))                                            // b can no longer be presented
        assertFalse("a stale bundle never confirms b", poster.deliver(repo.get(b)!!, RelayKind.BUNDLE))
        assertFalse(b in presented())
        assertTrue("the other item's copy is untouched", a in presented())
    }

    /** An alert for the same chat is showing, carrying only an earlier message: not a confirmation for this one. */
    @Test fun aVisibleAlertForTheSameChatWithoutThisItem_isNotConfirmation() = runBlocking {
        val a = msg("k1", "Asha", "Dinner at 8?")
        repo.markRelayed("k1", alert = true)
        assertTrue(poster.deliver(repo.get(a)!!, RelayKind.ALERT))
        val b = msg("k2", "Asha", "Running late", ago = 30_000L)
        repo.markAllSeen(listOf(b))
        assertFalse(poster.deliver(repo.get(b)!!, RelayKind.ALERT))
        assertFalse(b in presented())
    }

    /** Pull mode: the dashboard is showing with other counts; it does not carry this item, so the original stays. */
    @Test fun aVisibleDashboardWithoutThisItem_isNotConfirmation() = runBlocking {
        pull = true
        val a = msg("k1", "Asha", "Dinner at 8?")
        repo.markRelayed("k1")
        assertTrue(poster.deliver(repo.get(a)!!, RelayKind.BUNDLE))
        assertTrue(nm.activeNotifications.any { it.tag == RelayPoster.DASHBOARD_TAG })
        val b = msg("k2", "Ravi", "Call me when free", ago = 30_000L)
        repo.markAllSeen(listOf(b))
        assertFalse(poster.deliver(repo.get(b)!!, RelayKind.BUNDLE))
        assertFalse(b in presented())
    }

    /** Riyo can't post: false, nothing marked, nothing showing. The original stays exactly as it was. */
    @Test fun postFailure_leavesTheItemUnmarked() = runBlocking {
        val id = msg("k1", "Asha", "Dinner at 8?")
        shadowOf(nm).setNotificationsEnabled(false)
        assertFalse(poster.deliver(repo.get(id)!!, RelayKind.BUNDLE))
        assertTrue(presented().isEmpty())
        assertEquals(ShadeReaction.NONE, repo.get(id)!!.reaction)
        assertEquals(NotificationRepository.RELAY_NONE, relayState(id))
        assertFalse(repo.leftShade("k1"))
    }

    // ------------------------------------------------------------------ 4. start-up reconciliation

    /**
     * Marked relayed by an earlier run, the original is gone and no copy carries it: RELAY_REMOVED, and nothing ever
     * presents it again (V4 D1: never re-posted). The item itself stays in Riyo.
     */
    @Test fun reconciliation_originalGone_noCopy_isRelayRemoved_andNeverReposted() = runBlocking {
        val id = msg("k1", "Asha", "Dinner at 8?")
        // Fixture (signed A14 §2.5, PM-4): an earlier run's per-item ALERT copy; summary-counted rows are recounted after a
        // restart (RelaySafetyListenerTest.pm4_*).
        repo.markRelayed("k1", now = now - 10_000L, alert = true)
        val r = repo.relayRecovery(emptyList(), presented(), markedBefore = now)
        assertTrue(r.clear.isEmpty())
        assertEquals(NotificationRepository.RELAY_REMOVED, relayState(id))
        assertTrue("no longer presented by any relay", repo.relayWaiting(wa).isEmpty())
        poster.represent()
        assertTrue("never re-posted", presented().isEmpty())
        assertTrue("the item is not deleted", repo.get(id) != null)
    }

    /** Marked relayed, original still in the shade, no copy: unmarked, the original untouched (kept on the phone). */
    @Test fun reconciliation_originalInShade_noCopy_isUnmarked() = runBlocking {
        val id = msg("k1", "Asha", "Dinner at 8?")
        repo.markRelayed("k1", now = now - 10_000L)
        val r = repo.relayRecovery(listOf("k1"), presented(), markedBefore = now)
        assertTrue(r.clear.isEmpty()); assertEquals(listOf(id), r.restored)
        assertEquals(ShadeReaction.NONE, repo.get(id)!!.reaction)
        assertEquals(NotificationRepository.RELAY_NONE, relayState(id))
        assertTrue("nothing posted", presented().isEmpty())
    }

    /** Marked relayed, original gone, a confirmed copy still carries it: that is the normal relayed state, untouched. */
    @Test fun reconciliation_originalGone_confirmedCopyShowing_staysPresented() = runBlocking {
        val id = msg("k1", "Asha", "Dinner at 8?")
        repo.markRelayed("k1", now = now - 10_000L)
        assertTrue(poster.deliver(repo.get(id)!!, RelayKind.BUNDLE))
        repo.relayRecovery(emptyList(), presented(), markedBefore = now)
        assertEquals(NotificationRepository.RELAY_POSTED, relayState(id))
        assertTrue(id in presented())
    }

    // ------------------------------------------------------------------ B1 (Phase 2 review of d13c3b1)

    /**
     * An instance RELAY_REMOVED by start-up reconciliation (not by you) whose original reappears: ALREADY_RELAYED is not a
     * licence to clear it. No copy, nothing posted, false = the original stays (never a loss, never re-posted).
     */
    @Test fun b1_reconciliationRemoved_alreadyRelayed_keepsTheOriginal_postsNothing() = runBlocking {
        val id = msg("k1", "Asha", "Dinner at 8?")
        // Fixture (signed A14 §2.5, PM-4): an earlier run's per-item ALERT copy (summary counts are recounted, pm4_*).
        repo.markRelayed("k1", now = now - 10_000L, alert = true)
        repo.relayRecovery(emptyList(), presented(), markedBefore = now)
        assertEquals(NotificationRepository.RELAY_REMOVED, relayState(id))
        var committed = false
        assertFalse(poster.deliver(repo.get(id)!!, RelayKind.ALREADY_RELAYED) { committed = true; true })
        assertFalse(committed)
        assertTrue("nothing posted", nm.activeNotifications.none { it.tag?.startsWith("relay-") == true || it.tag == RelayPoster.DASHBOARD_TAG })
        assertEquals(NotificationRepository.RELAY_REMOVED, relayState(id))
    }

    /** Removed because you swiped Riyo's copy: unchanged (V4 D1/D4), the original may go, nothing is posted. */
    @Test fun b1_userSwipedCopy_alreadyRelayed_unchanged() = runBlocking {
        val id = msg("k1", "Asha", "Dinner at 8?")
        assertTrue(poster.deliver(repo.get(id)!!, RelayKind.BUNDLE) { repo.markRelayed("k1").isNotEmpty() })
        repo.reactedToRelay(wa, listOf(id), ShadeReaction.DISMISSED); nm.cancelAll()
        assertTrue(poster.deliver(repo.get(id)!!, RelayKind.ALREADY_RELAYED))
        assertTrue(presented().isEmpty())
    }

    /** Removed because you tapped Riyo's copy (opened the source): unchanged. */
    @Test fun b1_userOpenedCopy_alreadyRelayed_unchanged() = runBlocking {
        val id = msg("k1", "Asha", "Dinner at 8?")
        assertTrue(poster.deliver(repo.get(id)!!, RelayKind.BUNDLE) { repo.markRelayed("k1").isNotEmpty() })
        repo.reactedToRelay(wa, listOf(id), ShadeReaction.OPENED); nm.cancelAll()
        assertTrue(poster.deliver(repo.get(id)!!, RelayKind.ALREADY_RELAYED))
        assertTrue(presented().isEmpty())
    }

    /** Removed because you dealt with it (✓ handled) or read it in Riyo: unchanged. */
    @Test fun b1_userHandledOrRead_alreadyRelayed_unchanged() = runBlocking {
        val a = msg("k1", "Asha", "Dinner at 8?")
        val b = msg("k2", "Ravi", "Call me when free", ago = 30_000L)
        assertTrue(poster.deliver(repo.get(a)!!, RelayKind.BUNDLE) { repo.markRelayed("k1").isNotEmpty() })
        assertTrue(poster.deliver(repo.get(b)!!, RelayKind.BUNDLE) { repo.markRelayed("k2").isNotEmpty() })
        repo.markHandled(a); repo.markAllSeen(listOf(b))
        repo.relayWaiting(wa)                                                   // the relay drops both: RELAY_REMOVED
        assertEquals(NotificationRepository.RELAY_REMOVED, relayState(a)); assertEquals(NotificationRepository.RELAY_REMOVED, relayState(b))
        nm.cancelAll()
        assertTrue(poster.deliver(repo.get(a)!!, RelayKind.ALREADY_RELAYED))
        assertTrue(poster.deliver(repo.get(b)!!, RelayKind.ALREADY_RELAYED))
        assertTrue(presented().isEmpty())
    }
}
