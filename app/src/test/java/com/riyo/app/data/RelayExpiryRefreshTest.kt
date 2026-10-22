package com.riyo.app.data

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.engine.RelayKind
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.service.RelayExpiryClock
import com.riyo.app.service.RelayPoster
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * OWNER-RELAY-EXPIRY-REFRESH-1015: Riyo refreshes its copies and the summary at the next copy expiry time, so an expired
 * item leaves the shade on time without any new post; the refresh is quiet (no alert, no sound). One pending alarm,
 * rescheduled after each refresh. Synthetic messages only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RelayExpiryRefreshTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val nm get() = context.getSystemService(NotificationManager::class.java)
    private lateinit var db: RiyoDatabase
    private lateinit var repo: NotificationRepository
    private lateinit var poster: RelayPoster
    private val scheduled = ArrayList<Long?>()
    private val wa = "com.whatsapp"
    private val day = 86_400_000L

    @Before fun setUp() {
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        db = Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build()
        repo = NotificationRepository(db, settings = { RiyoSettings(processingEnabled = true, relayOnSince = 0L) })
        poster = RelayPoster(context, repo, CoroutineScope(Dispatchers.Unconfined), expiryAlarm = { scheduled += it })
    }
    @After fun tearDown() { nm.cancelAll(); db.close() }

    private suspend fun msg(key: String, who: String, text: String, postedAt: Long) = repo.ingest(
        RawNotification(key, wa, "WhatsApp", who, text, sender = who, androidCategory = "msg", postedAt = postedAt, messageAt = postedAt))!!.id

    private fun carrying(id: Long) = nm.activeNotifications.count { it.notification.extras.getLongArray(RelayPoster.EXTRA_IDS)?.contains(id) == true }

    @Test fun afterEachRefresh_oneAlarmAtTheNextCopyExpiry() = runBlocking {
        val t = System.currentTimeMillis()
        val soon = msg("k1", "Asha", "Dinner at 8?", t - 2 * day + 60_000L)            // expires in about a minute
        val later = msg("k2", "Ravi", "Slides tomorrow", t - 60_000L)                 // expires in about two days
        repo.markRelayed("k1"); assertTrue(poster.deliver(repo.get(soon)!!, RelayKind.BUNDLE))
        repo.markRelayed("k2"); assertTrue(poster.deliver(repo.get(later)!!, RelayKind.BUNDLE))
        val expected = AttentionLifecycle.expiresAt(repo.get(soon)!!)!! + 1
        assertEquals("the next copy expiry, after the last refresh", expected, scheduled.last())
        assertEquals(expected, repo.relayNextExpiry(t))
    }

    @Test fun anExpiredItem_leavesItsCopyAtExpiry_withoutANewPost_quietly() = runBlocking {
        val t = System.currentTimeMillis()
        val expiring = msg("k1", "Asha", "Dinner at 8?", t - 2 * day + 20_000L)       // expires 20 s from now
        val stays = msg("k2", "Ravi", "Slides tomorrow", t - 60_000L)
        repo.markRelayed("k1"); assertTrue(poster.deliver(repo.get(expiring)!!, RelayKind.BUNDLE))
        repo.markRelayed("k2"); assertTrue(poster.deliver(repo.get(stays)!!, RelayKind.BUNDLE))
        assertEquals(1, carrying(expiring))
        Thread.sleep(maxOf(0L, t + 20_200L - System.currentTimeMillis()))                                                            // the expiry passes; nothing new is posted
        poster.represent()                                                              // what the alarm runs
        assertEquals("gone from the summary at expiry", 0, carrying(expiring))
        assertEquals("the other one is still counted", 1, carrying(stays))
        nm.activeNotifications.filter { it.packageName == context.packageName }.forEach {
            assertTrue("quiet refresh: never alerts again (${it.tag})", it.notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        }
        assertEquals("rescheduled to the remaining copy's expiry", AttentionLifecycle.expiresAt(repo.get(stays)!!)!! + 1, scheduled.last())
    }

    @Test fun nothingLeftToExpire_noAlarm() = runBlocking {
        val t = System.currentTimeMillis()
        val expiring = msg("k1", "Asha", "Dinner at 8?", t - 2 * day + 20_000L)
        repo.markRelayed("k1"); assertTrue(poster.deliver(repo.get(expiring)!!, RelayKind.BUNDLE))
        Thread.sleep(maxOf(0L, t + 20_200L - System.currentTimeMillis()))
        poster.represent()
        assertEquals(0, carrying(expiring))
        assertTrue("the summary is gone", nm.activeNotifications.none { it.tag == RelayPoster.DASHBOARD_TAG })
        assertNull("no copy left: no alarm", scheduled.last())
    }

    // ── P0 HOTFIX 0.56.3: re-arm floor stops the RelayExpiryReceiver ANR storm ──

    /** Exact ids carried across all of Riyo's showing copies (dashboard, alerts, bundles) — the semantics lock. */
    private fun carriedIds(): Set<Long> = nm.activeNotifications
        .filter { it.packageName == context.packageName }
        .flatMap { it.notification.extras.getLongArray(RelayPoster.EXTRA_IDS)?.toList().orEmpty() }.toSet()

    @Test fun golden_represent_postsAndRetiresTheSameSet_afterTheHotfix() = runBlocking {
        val t = System.currentTimeMillis()
        val keepA = msg("k1", "Asha", "a", t - 60_000L)
        val keepB = msg("k2", "Ravi", "b", t - 120_000L)
        val expiring = msg("k3", "Devi", "c", t - 2 * day + 20_000L)                       // presentable now, expires ~20 s on
        listOf("k1" to keepA, "k2" to keepB, "k3" to expiring).forEach { (k, id) ->
            repo.markRelayed(k); assertTrue(poster.deliver(repo.get(id)!!, RelayKind.BUNDLE))
        }
        assertEquals("all three carried before expiry", setOf(keepA, keepB, expiring), carriedIds())
        Thread.sleep(maxOf(0L, t + 20_200L - System.currentTimeMillis()))                  // the third expires
        poster.represent()                                                                 // one shade read, one reschedule
        assertEquals("exactly the two still-presentable items are carried; the expired one is retired",
            setOf(keepA, keepB), carriedIds())
        // No alert copies from BUNDLE deliveries; the one quiet dashboard carries them (Pull mode).
        assertTrue("no alert tags", nm.activeNotifications.none { it.tag?.startsWith(RelayPoster.ALERT_PREFIX) == true })
        assertTrue("the quiet dashboard is the carrier", nm.activeNotifications.any { it.tag == RelayPoster.DASHBOARD_TAG })
        assertEquals("the alarm wants the next future expiry", AttentionLifecycle.expiresAt(repo.get(keepB)!!)!! + 1, scheduled.last())
    }

    @Test fun rearmFloor_pastOrImmediateNextExpiry_isPushedToAtLeastNowPlusFloor() {
        val now = 1_000_000_000_000L
        val floor = RelayExpiryClock.REARM_FLOOR_MS
        // relayNextExpiry returns `nextExpiry + 1`, which is at/just past now the instant an item expires.
        assertEquals("an already-past expiry must not arm in the past", now + floor, RelayExpiryClock.flooredAt(now - 5_000L, now))
        assertEquals("now+1 must not arm immediately (the storm)", now + floor, RelayExpiryClock.flooredAt(now + 1, now))
        assertEquals("exactly at the floor is kept", now + floor, RelayExpiryClock.flooredAt(now + floor, now))
        assertEquals("a genuine future expiry past the floor is untouched", now + floor + 10_000L, RelayExpiryClock.flooredAt(now + floor + 10_000L, now))
        assertNull("nothing to arm stays nothing", RelayExpiryClock.flooredAt(null, now))
    }

    @Test fun theClock_neverArmsSoonerThanTheFloor_soItCannotReFireInATightLoop() {
        val am = context.getSystemService(AlarmManager::class.java)
        val shadow = shadowOf(am)
        val now = System.currentTimeMillis()
        // What a tight storm asks for: re-arm at now+1 (an item expiring this instant), repeatedly.
        repeat(5) { RelayExpiryClock.schedule(context, now + 1, now) }
        assertEquals("one pending alarm, never a pile", 1, shadow.getScheduledAlarms().size)
        val next = shadow.getNextScheduledAlarm()!!
        assertTrue("armed no sooner than now + floor (${next.triggerAtMs - now} ms away)",
            next.triggerAtMs >= now + RelayExpiryClock.REARM_FLOOR_MS)
        RelayExpiryClock.schedule(context, null, now)
        assertEquals(0, shadow.getScheduledAlarms().size)
    }

    @Test fun manyExpiredRows_processedInOneRun_thenArmsTheNextFutureExpiry_notNow() = runBlocking {
        val t = System.currentTimeMillis()
        // Three copies already past expiry, one still in the future.
        val a = msg("k1", "Asha", "a", t - 2 * day - 10_000L)
        val b = msg("k2", "Ravi", "b", t - 2 * day - 20_000L)
        val cc = msg("k3", "Devi", "c", t - 2 * day - 30_000L)
        val future = msg("k4", "Mira", "d", t - 60_000L)                                  // expires ~2 days out
        listOf("k1" to a, "k2" to b, "k3" to cc, "k4" to future).forEach { (k, id) ->
            repo.markRelayed(k); poster.deliver(repo.get(id)!!, RelayKind.BUNDLE)
        }
        scheduled.clear()
        poster.represent()                                                                // the alarm's work
        // All already-expired rows retired in this one run.
        assertEquals(0, carrying(a)); assertEquals(0, carrying(b)); assertEquals(0, carrying(cc))
        assertEquals(1, carrying(future))
        // represent() hands the clock the NEXT future expiry (never now/now+1); the clock then floors it when arming.
        val wanted = scheduled.last()!!
        assertEquals("the remaining future copy's expiry", AttentionLifecycle.expiresAt(repo.get(future)!!)!! + 1, wanted)
        assertTrue("that is genuinely in the future, not an immediate re-fire", wanted > t + RelayExpiryClock.REARM_FLOOR_MS)
    }

    @Test fun theClock_isOnePendingAlarm_replacedOrCancelled() {
        val am = context.getSystemService(AlarmManager::class.java)
        val shadow = shadowOf(am)
        val at = System.currentTimeMillis() + 3_600_000L
        RelayExpiryClock.schedule(context, at)
        RelayExpiryClock.schedule(context, at + 1_000L)                                  // replaced, never two
        assertEquals(1, shadow.getScheduledAlarms().size)
        val next = shadow.getNextScheduledAlarm()
        assertNotNull(next)
        assertEquals(at + 1_000L, next!!.getTriggerAtMs())
        assertEquals("no wake-up: the shade is seen when the phone is awake", AlarmManager.RTC, next.getType())
        RelayExpiryClock.schedule(context, null)
        assertEquals(0, shadow.getScheduledAlarms().size)
    }
}
