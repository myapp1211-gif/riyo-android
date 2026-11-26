package com.riyo.app.data

import android.app.Notification
import android.app.NotificationManager
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.FailingOpenHelper
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.domain.engine.RelayKind
import com.riyo.app.domain.engine.ShadeSummary
import com.riyo.app.domain.engine.VisibilityState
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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * S3 and S6 (owner's answers, 26 Nov 2026) in the relay poster: while a storage read has failed, the relay is paused (no copy
 * posted, refreshed or re-presented; nothing read or marked for it; the original stays on the phone) and the one Pull-mode summary
 * shows the storage words. The database here fails every query while [failing] is set, so any read the paused relay made would show.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StorageReadRelayPauseTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val nm get() = context.getSystemService(NotificationManager::class.java)
    private val failing = AtomicBoolean(false)
    private val reads = AtomicInteger()
    private var paused = false
    private lateinit var db: RiyoDatabase
    private lateinit var repo: NotificationRepository
    private lateinit var poster: RelayPoster
    private val now = System.currentTimeMillis()
    private val w1 = "Riyo couldn't read its saved data"

    @Before fun setUp() {
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val framework = Class.forName("androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory").getDeclaredConstructor().newInstance() as SupportSQLiteOpenHelper.Factory
        db = Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries()
            .openHelperFactory(object : SupportSQLiteOpenHelper.Factory {
                override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper =
                    FailingOpenHelper(framework.create(configuration)) { if (failing.get()) { reads.incrementAndGet(); throw android.database.sqlite.SQLiteDiskIOException("disk I/O error") } }
            }).build()
        repo = NotificationRepository(db, settings = { RiyoSettings(processingEnabled = true, pullMode = true) })
        poster = RelayPoster(context, repo, CoroutineScope(Dispatchers.Unconfined), readsFailed = { paused })
    }
    @After fun tearDown() { failing.set(false); nm.cancelAll(); db.close() }

    private suspend fun msg(key: String) = repo.ingest(RawNotification(key, "com.whatsapp", "WhatsApp", "Asha", "Dinner at 8?", sender = "Asha",
        androidCategory = "msg", postedAt = now - 60_000L, messageAt = now - 60_000L))!!.id
    private fun dashboard() = nm.activeNotifications.singleOrNull { it.tag == RelayPoster.DASHBOARD_TAG }

    @Test fun sanity_notPaused_theRelayPresents() = runBlocking {
        val a = msg("k1"); repo.markRelayed("k1")
        assertTrue(poster.deliver(repo.get(a)!!, RelayKind.BUNDLE))
        assertTrue(dashboard() != null)
    }

    @Test fun paused_aDeliveryPostsNothing_readsNothing_andTheOriginalStays() = runBlocking {
        val a = msg("k1"); repo.markRelayed("k1")
        val n = repo.get(a)!!
        paused = true; failing.set(true)
        val why = mutableListOf<String>()
        assertFalse("false = the original stays on the phone", poster.deliver(n, RelayKind.ALERT, kept = { why += it }))
        assertFalse(poster.deliver(n, RelayKind.BUNDLE, kept = { why += it }))
        assertEquals(listOf("storage_unreadable", "storage_unreadable"), why)
        assertEquals("nothing posted", 0, nm.activeNotifications.size)
        assertEquals("nothing read or marked for the relay", 0, reads.get())
    }

    @Test fun paused_refreshesAndTheExpiryRePresent_readAndChangeNothing() = runBlocking {
        val a = msg("k1"); repo.markRelayed("k1")
        assertTrue(poster.deliver(repo.get(a)!!, RelayKind.BUNDLE))
        val shownBefore = nm.activeNotifications.map { it.tag to it.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() }
        paused = true; failing.set(true)
        poster.represent()
        poster.refreshLater(setOf("com.whatsapp"))
        assertEquals("nothing read", 0, reads.get())
        assertEquals("nothing changed in the shade", shownBefore, nm.activeNotifications.map { it.tag to it.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() })
    }

    @Test fun paused_theOneSummaryShowsTheStorageWords_withoutReadingStorage() = runBlocking {
        paused = true; failing.set(true)
        poster.shade = ShadeSummary.of(emptyList(), VisibilityState.UNKNOWN, null, com.riyo.app.storageReadWords(), false, now)
        poster.refreshDashboard()
        val d = dashboard()
        assertTrue("the summary is shown", d != null)
        assertEquals(w1, d!!.notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertTrue("it carries no relayed item", d.notification.extras.getLongArray(RelayPoster.EXTRA_IDS)?.isEmpty() != false)
        assertEquals("nothing read for it", 0, reads.get())
    }
}
