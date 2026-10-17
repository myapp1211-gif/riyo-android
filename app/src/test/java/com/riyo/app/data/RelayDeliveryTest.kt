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

/** Contract v4 Decision 1 against Android's notification manager: regressions 15, 16, 17. Synthetic messages only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RelayDeliveryTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val nm get() = context.getSystemService(NotificationManager::class.java)
    private lateinit var db: RiyoDatabase
    private lateinit var repo: NotificationRepository
    private lateinit var poster: RelayPoster
    private val wa = "com.whatsapp"
    private val now = System.currentTimeMillis()

    @Before fun setUp() {
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        db = Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build()
        repo = NotificationRepository(db, settings = { RiyoSettings(processingEnabled = true, relayOnSince = 0L) })
        poster = RelayPoster(context, repo, CoroutineScope(Dispatchers.Unconfined))
    }
    @After fun tearDown() { nm.cancelAll(); db.close() }

    private suspend fun msg(key: String, who: String, text: String, ago: Long = 60_000L) = repo.ingest(
        RawNotification(key, wa, "WhatsApp", who, text, sender = who, androidCategory = "msg", postedAt = now - ago, messageAt = now - ago))!!.id

    private fun mine() = nm.activeNotifications.filter { it.tag?.startsWith("relay-") == true }

    @Test fun regression15_noLauncherBadgeCount() = runBlocking {
        val a = msg("k1", "Asha", "Dinner at 8?"); val r = msg("k2", "Ravi", "Call me when free", ago = 30_000L)
        repo.markRelayed("k1"); repo.markRelayed("k2")
        assertTrue(poster.deliver(repo.get(a)!!, RelayKind.ALERT))
        assertTrue(poster.deliver(repo.get(r)!!, RelayKind.BUNDLE))
        assertTrue(mine().isNotEmpty())
        mine().forEach { assertEquals("no setNumber", 0, it.notification.number) }
        listOf(RelayPoster.CHANNEL_ALERT, RelayPoster.CHANNEL_BUNDLE).forEach { assertFalse("$it shows no badge", nm.getNotificationChannel(it).canShowBadge()) }
        // Never the message itself.
        mine().forEach { val x = it.notification.extras; assertFalse(x.toString(), "${x.getCharSequence("android.text")}${x.getCharSequence("android.title")}".contains("Dinner")) }
    }

    @Test fun regression16_relayConfirmsBeforeTheOriginalIsCleared() = runBlocking {
        val id = msg("k1", "Asha", "Dinner at 8?")
        assertFalse("KEEP never posts", poster.deliver(repo.get(id)!!, RelayKind.KEEP_ON_PHONE))
        // Riyo can't present it (notifications off): nothing is posted, false = the original must stay.
        shadowOf(nm).setNotificationsEnabled(false)
        val marked = repo.markRelayed("k1")
        assertFalse(poster.deliver(repo.get(id)!!, RelayKind.BUNDLE))
        assertTrue(mine().isEmpty())
        repo.unmarkRelayed(marked)                                             // what the listener does on false
        assertEquals(ShadeReaction.NONE, repo.get(id)!!.reaction)
        assertTrue("not presented, so not waiting in a relay", repo.relayWaiting(wa).isEmpty())
        // Able to notify: posted AND confirmed showing before true is returned.
        shadowOf(nm).setNotificationsEnabled(true)
        repo.markRelayed("k1")
        assertTrue(poster.deliver(repo.get(id)!!, RelayKind.BUNDLE))
        // Signed A14 §2.5: quiet moves are counted in the one Riyo summary, never a per-app line.
        assertTrue(nm.activeNotifications.any { it.tag == RelayPoster.DASHBOARD_TAG })
    }

    @Test fun regression17_relayCannotRepostTheSameInstance() = runBlocking {
        val id = msg("k1", "Asha", "Dinner at 8?")
        repo.markRelayed("k1")
        assertTrue(poster.deliver(repo.get(id)!!, RelayKind.ALERT))
        // The user swipes Riyo's relay away.
        repo.reactedToRelay(wa, listOf(id), ShadeReaction.DISMISSED)
        nm.cancelAll()
        assertTrue("no longer carried by any relay", repo.relayWaiting(wa).isEmpty())
        // The app re-posts the same notification: same instance, already presented.
        val again = msg("k1", "Asha", "Dinner at 8?")
        assertEquals(id, again)
        assertEquals(RelayKind.ALREADY_RELAYED, repo.relayDecision(again, "msg", false, canNotify = true)!!.second.kind)
        assertTrue(poster.deliver(repo.get(again)!!, RelayKind.ALREADY_RELAYED))
        assertTrue("nothing new posted", mine().isEmpty())
    }

    // ------------------------------------------------------------ Phase 1 gate P0 F3: restart recovery

    private fun presented() = RelayPoster.presentedIds(nm.activeNotifications.toList(), context.packageName)

    /** Killed after MARK, before POST: no relay shows the item, so the original is restored and never cleared. */
    @Test fun f3_deathAfterMark_beforePost_restoresTheOriginal() = runBlocking {
        val id = msg("k1", "Asha", "Dinner at 8?")
        repo.markRelayed("k1")
        val r = repo.relayRecovery(listOf("k1"), presented())
        assertTrue("nothing may be cleared", r.clear.isEmpty())
        assertEquals(listOf(id), r.restored)
        assertEquals(ShadeReaction.NONE, repo.get(id)!!.reaction)
        assertTrue("not presented by any relay", repo.relayWaiting(wa).isEmpty())
    }

    /** Killed after POST and CONFIRM, before the original was cleared: the relay shows this exact item, so it may go. */
    @Test fun f3_deathAfterConfirmedPost_clearsTheOriginal() = runBlocking {
        val id = msg("k1", "Asha", "Dinner at 8?")
        repo.markRelayed("k1")
        assertTrue(poster.deliver(repo.get(id)!!, RelayKind.BUNDLE))
        assertTrue(id in presented())
        val r = repo.relayRecovery(listOf("k1"), presented())
        assertEquals(listOf("k1"), r.clear); assertTrue(r.restored.isEmpty())
    }

    /** Killed after POST but the relay is not (or no longer) showing: not confirmed, so the original is restored. */
    @Test fun f3_postNotConfirmed_restoresTheOriginal() = runBlocking {
        val id = msg("k1", "Asha", "Dinner at 8?")
        repo.markRelayed("k1")
        assertTrue(poster.deliver(repo.get(id)!!, RelayKind.BUNDLE))
        nm.cancelAll()                                                       // the relay is gone before the restart
        val r = repo.relayRecovery(listOf("k1"), presented())
        assertTrue(r.clear.isEmpty()); assertEquals(listOf(id), r.restored)
    }

    /**
     * Device session 6: on reconnect the backfill relays an item (marked and posted) after the shade was read. Recovery
     * must not judge that fresh relay by the older snapshot: only marks from before this connection are in question.
     */
    @Test fun f3_aRelayMadeAfterTheConnect_isNotRestoredByAStaleSnapshot() = runBlocking {
        val connectedAt = System.currentTimeMillis()
        val stalePresented = presented()                                       // read before the backfill relayed anything
        val id = msg("k1", "Asha", "Dinner at 8?")
        repo.markRelayed("k1", now = connectedAt + 1_000L)                    // the backfill relays it
        assertTrue(poster.deliver(repo.get(id)!!, RelayKind.BUNDLE))
        val r = repo.relayRecovery(listOf("k1"), stalePresented, markedBefore = connectedAt)
        assertTrue("not restored", r.restored.isEmpty()); assertTrue("not cleared on stale evidence either", r.clear.isEmpty())
        assertEquals(ShadeReaction.RELAYED_BY_RIYO, repo.get(id)!!.reaction)
        // A mark left by the previous run is still recovered as before.
        val old = msg("k2", "Ravi", "Call me when free", ago = 30_000L)
        repo.markRelayed("k2", now = connectedAt - 5_000L)
        assertEquals(listOf(old), repo.relayRecovery(listOf("k2"), presented(), markedBefore = connectedAt).restored)
    }

    /** A relay for one item never licenses clearing a different original. */
    @Test fun f3_aRelayForAnotherItem_doesNotClearThisOne() = runBlocking {
        val a = msg("k1", "Asha", "Dinner at 8?"); val b = msg("k2", "Ravi", "Call me when free", ago = 30_000L)
        repo.markRelayed("k1"); repo.markRelayed("k2")
        assertTrue(poster.deliver(repo.get(a)!!, RelayKind.ALERT))
        val shown = presented().filter { it == a }.toSet()                    // only Asha's relay is showing
        val r = repo.relayRecovery(listOf("k1", "k2"), shown)
        assertEquals(listOf("k1"), r.clear); assertEquals(listOf(b), r.restored)
    }
}
