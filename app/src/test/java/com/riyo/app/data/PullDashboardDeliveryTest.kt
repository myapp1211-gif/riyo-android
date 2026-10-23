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
        // 0.57.2: raw volume is never the headline. No shade view yet = no claim, and no number anywhere.
        assertEquals("Riyo", n.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals("Open Riyo", n.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertFalse(n.extras.keySet().joinToString { "${n.extras.get(it)}" }.contains("waiting"))
        assertTrue("no All seen button, no icon row (Q9)", n.actions.isNullOrEmpty())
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
        assertEquals("Open Riyo", text())
        assertEquals("one copy is held, the alert is shown once: its id is not on the summary", setOf(b), dashboard()!!.notification.extras.getLongArray(RelayPoster.EXTRA_IDS)!!.toSet())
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

    private fun text() = dashboard()!!.notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString()

    /** Q9: there is no "All seen" on the primary notification; the items it carries still follow what is seen elsewhere. */
    @Test fun noAllSeenButton_idsFollowWhatWaits() = runBlocking {
        val a = msg("k1", wa, "WhatsApp", "Asha", "Dinner at 8?")
        val b = msg("k2", tg, "Telegram", "Mina", "Notes attached", ago = 50_000L)
        repo.markRelayed("k1"); repo.markRelayed("k2")
        assertTrue(poster.deliver(repo.get(a)!!, RelayKind.BUNDLE))
        assertTrue(poster.deliver(repo.get(b)!!, RelayKind.BUNDLE))
        val counted = dashboard()!!.notification.extras.getLongArray(RelayPoster.EXTRA_IDS)!!.toList()
        assertEquals(setOf(a, b), counted.toSet())
        assertTrue("no action is offered", dashboard()!!.notification.actions.isNullOrEmpty())
        repo.markAllSeen(listOf(a)); poster.refreshDashboard()
        assertEquals(setOf(b), dashboard()!!.notification.extras.getLongArray(RelayPoster.EXTRA_IDS)!!.toSet())
        repo.markAllSeen(listOf(b)); poster.refreshDashboard()
        assertTrue("nothing held, nothing needs awareness: gone (Q8)", dashboard() == null)
    }

    /** PM-12: the periodic recount re-posts only when a count changed, so a swiped dashboard stays away until then. */
    @Test fun periodicRecount_onlyWhenSomethingChanged() = runBlocking {
        val a = msg("k1", wa, "WhatsApp", "Asha", "Dinner at 8?")
        val b = msg("k2", wa, "WhatsApp", "Ravi", "See you", ago = 50_000L)
        repo.markRelayed("k1"); repo.markRelayed("k2")
        assertTrue(poster.deliver(repo.get(a)!!, RelayKind.BUNDLE))
        assertTrue(poster.deliver(repo.get(b)!!, RelayKind.BUNDLE))
        nm.activeNotifications.first { it.tag == RelayPoster.DASHBOARD_TAG }.let { nm.cancel(it.tag, it.id) }   // swiped away
        poster.refreshDashboard()
        assertTrue("unchanged: stays away", dashboard() == null)
        repo.markOpened(a)                                                   // seen elsewhere
        poster.refreshDashboard()
        assertEquals("changed: back, carrying what still waits", setOf(b), dashboard()!!.notification.extras.getLongArray(RelayPoster.EXTRA_IDS)!!.toSet())
    }

    // ---------------------------------------------------------------------------------------------- 0.57.2 shade views

    private fun title() = dashboard()!!.notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private fun sub() = dashboard()!!.notification.extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
    private fun lines() = dashboard()!!.notification.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.map { it.toString() }.orEmpty()

    private fun item(key: String, who: String, waitedMs: Long = 8 * 3_600_000L + 35 * 60_000L) =
        com.riyo.app.domain.engine.AwarenessItem(key, com.riyo.app.domain.engine.AwarenessKind.PERSON, who, "WhatsApp", "Message", now - waitedMs, 1, false)
    private fun shadeOf(items: List<com.riyo.app.domain.engine.AwarenessItem>, state: com.riyo.app.domain.engine.VisibilityState = com.riyo.app.domain.engine.VisibilityState.OBSERVING) =
        com.riyo.app.domain.engine.ShadeSummary.of(items, state, null, null, false, now)

    private suspend fun hold(): Long { val a = msg("h1", wa, "WhatsApp", "Asha", "x"); repo.markRelayed("h1"); assertTrue(poster.deliver(repo.get(a)!!, RelayKind.BUNDLE)); return a }

    /** Matrix 31/33/34: the words are awareness, never the held count; the lock-screen version is generic. */
    @Test fun awarenessWordsAndGenericPublicVersion() = runBlocking {
        poster.shade = shadeOf(listOf(item("a", "Priya Rubrik"), item("b", "Ravi"), item("c", "Mina"), item("d", "Sam"), item("e", "Joe")))
        hold()
        repeat(5) { i -> val id = msg("m$i", wa, "WhatsApp", "F$i", "x"); repo.markRelayed("m$i"); poster.deliver(repo.get(id)!!, RelayKind.BUNDLE) }
        assertEquals("5 things need your awareness", title())
        assertEquals("Priya Rubrik · waiting 8h 35m", text())
        assertEquals("+4 more", sub())
        assertEquals(3, lines().size)
        assertFalse("never the held count (6)", title().contains("6") || text().contains("6"))
        val pub = dashboard()!!.notification.publicVersion!!
        assertEquals("Something needs your awareness", pub.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertEquals(Notification.VISIBILITY_PRIVATE, dashboard()!!.notification.visibility)
    }

    /** Matrix 35: silent, ongoing, onlyAlertOnce, low importance, same tag and id on every update; no re-alert on a change. */
    @Test fun updatesInPlace_silent_neverReAlerts() = runBlocking {
        poster.shade = shadeOf(listOf(item("a", "Priya")))
        hold()
        val first = dashboard()!!
        poster.shade = shadeOf(listOf(item("a", "Priya"), item("b", "Ravi")))
        poster.refreshDashboard()
        val second = dashboard()!!
        assertEquals(first.id, second.id); assertEquals(first.tag, second.tag)
        assertEquals("2 things need your awareness", title())
        val n = second.notification
        assertTrue(n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        assertTrue(n.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(NotificationManager.IMPORTANCE_LOW, nm.getNotificationChannel(RelayPoster.CHANNEL_DASHBOARD).importance)
        assertEquals(Notification.CATEGORY_STATUS, n.category)
        assertEquals(1, nm.activeNotifications.count { it.tag == RelayPoster.DASHBOARD_TAG })
    }

    /** Matrix 35 / PM-4: a swiped summary is not resurrected by a waiting-time tick, only by a change of what it stands for. */
    @Test fun swipedSummary_notResurrectedByADurationTick_returnsOnARealChange() = runBlocking {
        poster.shade = shadeOf(listOf(item("a", "Priya", waitedMs = 60 * 60_000L)))
        hold()
        nm.activeNotifications.first { it.tag == RelayPoster.DASHBOARD_TAG }.let { nm.cancel(it.tag, it.id) }
        poster.shade = shadeOf(listOf(item("a", "Priya", waitedMs = 70 * 60_000L)))      // only the time moved
        poster.refreshDashboard()
        assertTrue(dashboard() == null)
        poster.shade = shadeOf(listOf(item("a", "Priya"), item("b", "Ravi")))               // a second thing
        poster.refreshDashboard()
        assertEquals("2 things need your awareness", title())
    }

    /** Matrix 38/39: blind-now stands even when nothing is held, taps to Android's access screen, and clears when restored. */
    @Test fun blindNowStandsAlone_andClearsWhenAccessIsRestored() = runBlocking {
        poster.shade = shadeOf(emptyList(), com.riyo.app.domain.engine.VisibilityState.NO_ACCESS)
        poster.refreshDashboard()
        assertEquals("Riyo needs notification access", title())
        assertEquals("Turn it on to see what needs you.", text())
        val pi = shadowOf(dashboard()!!.notification.contentIntent)
        assertEquals(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS, pi.savedIntent.action)
        poster.shade = shadeOf(emptyList())                                                  // restored, nothing held
        poster.refreshDashboard()
        assertTrue("calm with nothing held is no notification (Q8)", dashboard() == null)
    }

    /** Matrix 37 / Q8: calm exists only while something is held; the word quiet is never used. */
    @Test fun calmOnlyWhileSomethingIsHeld() = runBlocking {
        poster.shade = shadeOf(emptyList())
        hold()
        assertEquals("Nothing needs your awareness", title())
        assertEquals("Riyo is watching your notifications", text())
        assertFalse(listOf(title(), text(), sub() ?: "").joinToString().lowercase().contains("quiet"))
    }

    /**
     * Owner decision 23 Oct + Phase 2 honesty guard: a stale snapshot must never turn into an all-clear. A CALM view is shown only while
     * Riyo is fully observed NOW and the stored inputs are the ones it was computed under; otherwise the no-claim words, until a recount.
     */
    @Test fun aCachedCalmIsReCheckedAtReadTime_neverServedStale() = runBlocking {
        var observed = true
        var inputsNow = "A"
        val guarded = RelayPoster(context, repo, CoroutineScope(Dispatchers.Unconfined), calmStillTrue = { basis -> observed && (basis == null || basis == inputsNow) })
        guarded.shade = shadeOf(emptyList()).copy(basis = "A")
        val a = msg("w1", wa, "WhatsApp", "Asha", "x"); repo.markRelayed("w1")
        assertTrue(guarded.deliver(repo.get(a)!!, RelayKind.BUNDLE))
        assertEquals("stamp unchanged: calm is still served (no needless downgrade)", "Nothing needs your awareness", title())
        guarded.refreshDashboard()
        assertEquals("Nothing needs your awareness", title())
        observed = false                                          // Riyo stopped being able to see since the view was computed
        guarded.refreshDashboard()
        assertEquals("no claim, not the cached calm", "Riyo", title())
        assertEquals("Open Riyo", text())
        observed = true
        guarded.refreshDashboard()
        assertEquals("Nothing needs your awareness", title())
        inputsNow = "B"                                           // a notification arrived (stored inputs changed); no recount yet
        guarded.refreshDashboard()
        assertEquals("changed inputs: no claim until the next recount", "Riyo", title())
        assertEquals("Open Riyo", text())
        guarded.shade = shadeOf(emptyList()).copy(basis = "B")  // the recount
        guarded.refreshDashboard()
        assertEquals("a recount restores calm", "Nothing needs your awareness", title())
    }

    /** A stale AWARE (or any count) view is not downgraded: it never claims nothing needs you. */
    @Test fun aStaleAwareViewIsUnchanged() = runBlocking {
        val guarded = RelayPoster(context, repo, CoroutineScope(Dispatchers.Unconfined), calmStillTrue = { false })
        guarded.shade = shadeOf(listOf(item("a", "Priya"))).copy(basis = "OLD")
        hold2(guarded)
        assertEquals("1 thing needs your awareness", title())
    }

    private suspend fun hold2(p: RelayPoster) { val a = msg("h2", wa, "WhatsApp", "Asha", "x"); repo.markRelayed("h2"); assertTrue(p.deliver(repo.get(a)!!, RelayKind.BUNDLE)) }
}
