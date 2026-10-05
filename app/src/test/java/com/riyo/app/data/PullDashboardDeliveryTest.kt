package com.riyo.app.data

import android.app.Notification
import android.app.NotificationManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.domain.engine.RelayKind
import com.riyo.app.domain.model.RawNotification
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

/** Contract V4 Decision 1-A against Android's notification manager: one silent dashboard, no per-app lines. Synthetic only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PullDashboardDeliveryTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val nm get() = context.getSystemService(NotificationManager::class.java)
    private lateinit var db: RiyoDatabase
    private lateinit var repo: NotificationRepository
    private lateinit var poster: RelayPoster
    private val wa = "com.whatsapp"
    private val tg = "org.telegram.messenger"
    private val now = System.currentTimeMillis()

    @Before fun setUp() {
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        db = Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build()
        repo = NotificationRepository(db, settings = { RiyoSettings(processingEnabled = true, pullMode = true) })
        poster = RelayPoster(context, repo, CoroutineScope(Dispatchers.Unconfined))
    }
    @After fun tearDown() { nm.cancelAll(); db.close() }

    private suspend fun msg(key: String, pkg: String, app: String, who: String, text: String, ago: Long = 60_000L) = repo.ingest(
        RawNotification(key, pkg, app, who, text, sender = who, androidCategory = "msg", postedAt = now - ago, messageAt = now - ago))!!.id

    private fun dashboard() = nm.activeNotifications.singleOrNull { it.tag == RelayPoster.DASHBOARD_TAG }

    @Test fun bundledItemsAreCountedOnOneDashboard_noPerAppLines() = runBlocking {
        val a = msg("k1", wa, "WhatsApp", "Asha", "Dinner at 8?")
        val b = msg("k2", wa, "WhatsApp", "Ravi", "See you", ago = 50_000L)
        val t = msg("k3", tg, "Telegram", "Mina", "Notes attached", ago = 40_000L)
        listOf("k1", "k2", "k3").forEach { repo.markRelayed(it) }
        assertTrue(poster.deliver(repo.get(a)!!, RelayKind.BUNDLE))
        assertTrue(poster.deliver(repo.get(b)!!, RelayKind.BUNDLE))
        assertTrue(poster.deliver(repo.get(t)!!, RelayKind.BUNDLE))
        val d = dashboard()
        assertTrue("dashboard shows", d != null)
        assertTrue("no per-app line", nm.activeNotifications.none { it.tag?.startsWith(RelayPoster.BUNDLE_PREFIX) == true })
        val n = d!!.notification
        assertEquals("3 waiting", n.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertTrue("persistent", n.flags and Notification.FLAG_ONGOING_EVENT != 0)
        // Counts only: never message text or a person's name (PM-3).
        val all = n.extras.keySet().joinToString { "${n.extras.get(it)}" }
        listOf("Dinner", "Asha", "Ravi", "Mina", "Notes").forEach { assertFalse(it, all.contains(it)) }
        assertEquals(setOf(a, b, t), RelayPoster.presentedIds(nm.activeNotifications.toList(), context.packageName).toSet())
        // Silent, no launcher badge (PM-2; Decision 1).
        val ch = nm.getNotificationChannel(RelayPoster.CHANNEL_DASHBOARD)
        assertEquals(NotificationManager.IMPORTANCE_LOW, ch.importance)
        assertFalse(ch.canShowBadge())
    }

    @Test fun anAlertIsNotCountedTwice() = runBlocking {
        val a = msg("k1", wa, "WhatsApp", "Asha", "Dinner at 8?")
        val b = msg("k2", wa, "WhatsApp", "Ravi", "See you", ago = 50_000L)
        repo.markRelayed("k1", alert = true); repo.markRelayed("k2")
        assertTrue(poster.deliver(repo.get(a)!!, RelayKind.ALERT))
        assertTrue(poster.deliver(repo.get(b)!!, RelayKind.BUNDLE))
        assertEquals("1 waiting · 1 need you", dashboard()!!.notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    @Test fun dashboardIsRemovedWhenNothingWaits() = runBlocking {
        val a = msg("k1", wa, "WhatsApp", "Asha", "Dinner at 8?")
        repo.markRelayed("k1")
        assertTrue(poster.deliver(repo.get(a)!!, RelayKind.BUNDLE))
        repo.markOpened(a)                                                   // read in Riyo
        poster.represent()
        assertTrue(dashboard() == null)
    }

    @Test fun cannotPost_keepsTheOriginal() = runBlocking {
        val a = msg("k1", wa, "WhatsApp", "Asha", "Dinner at 8?")
        shadowOf(nm).setNotificationsEnabled(false)
        repo.markRelayed("k1")
        assertFalse(poster.deliver(repo.get(a)!!, RelayKind.BUNDLE))
        assertTrue(dashboard() == null)
    }
}
