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
        repo = NotificationRepository(db, settings = { RiyoSettings(processingEnabled = true, riyoOnlyApps = setOf(wa)) })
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
        assertTrue(mine().any { it.tag == RelayPoster.BUNDLE_PREFIX + wa })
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
}
