package com.riyo.app.data

import android.app.NotificationManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.service.RelayPoster
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * relay_represent_ms: a numbers-only health line for a slow or cut-short represent() run, and the cost shape of that run
 * (relay rows read, dashboard rebuilds) against the number of relayed apps. Synthetic data only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RelayRepresentCostTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val nm get() = context.getSystemService(NotificationManager::class.java)
    private lateinit var db: RiyoDatabase
    private lateinit var repo: NotificationRepository
    private lateinit var poster: RelayPoster
    private val health = java.util.Collections.synchronizedList(ArrayList<Pair<String, String>>())
    private val alarms = ArrayList<Long?>()

    @Before fun setUp() {
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        db = Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build()
        repo = NotificationRepository(db, settings = { RiyoSettings(processingEnabled = true, relayOnSince = 0L) })
        poster = RelayPoster(context, repo, CoroutineScope(Dispatchers.Unconfined), expiryAlarm = { alarms += it }, healthLog = { k, d -> health += k to d })
    }
    @After fun tearDown() { nm.cancelAll(); db.close() }

    /** [apps] relayed apps with [perApp] waiting rows each (marked relayed, as the poster leaves them). */
    private suspend fun seed(apps: Int, perApp: Int) {
        val t = System.currentTimeMillis()
        for (a in 0 until apps) for (r in 0 until perApp) {
            val key = "k$a-$r"
            repo.ingest(RawNotification(key, "com.sample.app$a", "App $a", "Person $r", "Message $r", sender = "Person $r", androidCategory = "msg",
                postedAt = t - 60_000L - r * 1_000L, messageAt = t - 60_000L - r * 1_000L))
            repo.markRelayed(key)
        }
    }

    private fun line(): String = health.last { it.first == "relay_represent_ms" }.second
    private fun field(name: String): Long = Regex("$name=(\\d+)").find(line())!!.groupValues[1].toLong()

    @Test fun aSlowRun_leavesOneNumbersOnlyLine() = runBlocking {
        seed(apps = 3, perApp = 2)
        poster.slowRunMs = -1
        poster.represent()
        val l = health.single { it.first == "relay_represent_ms" }.second
        assertTrue("numbers only: $l", Regex("^total_ms=\\d+ lock_ms=\\d+ next_expiry_ms=\\d+ dashboard_ms=\\d+ dashboard_runs=\\d+ rows=\\d+ pkgs=3 cut=0$").matches(l))
    }

    @Test fun aFastRun_leavesNoLine() = runBlocking {
        seed(apps = 3, perApp = 2)
        poster.represent()
        assertTrue(health.none { it.first == "relay_represent_ms" })
    }

    @Test fun aCutShortRun_leavesALine_withTheLockWaitCounted() = runBlocking {
        seed(apps = 2, perApp = 1)
        poster.lock.lock()
        val job = launch(Dispatchers.Default) { poster.represent() }
        delay(150); job.cancel(); job.join()
        poster.lock.unlock()
        assertEquals(1L, field("cut"))
        assertTrue("it waited for the lock the whole time", field("lock_ms") >= 100)
        assertEquals("never reached the work", 0L, field("rows"))
    }

    @Test fun representRebuildsTheDashboardOnce_notOncePerApp() = runBlocking {
        seed(apps = 6, perApp = 2)
        poster.slowRunMs = -1
        poster.represent()
        assertEquals("one summary rebuild for the whole run", 1L, field("dashboard_runs"))
    }

    @Test fun rowsRead_growWithTheRows_notWithRowsTimesApps() = runBlocking {
        seed(apps = 20, perApp = 25)
        poster.slowRunMs = -1
        poster.represent()
        assertTrue("500 rows, read a few times each at most (${field("rows")})", field("rows") <= 4 * 500)
    }

    private fun carriedIds(): Set<Long> = nm.activeNotifications.filter { it.packageName == context.packageName }
        .flatMap { it.notification.extras.getLongArray(RelayPoster.EXTRA_IDS)?.toList().orEmpty() }.toSet()

    @Test fun severalApps_representCarriesExactlyWhatStillWaits_andRetiresTheRest() = runBlocking {
        val t = System.currentTimeMillis()
        val ids = HashMap<String, List<Long>>()
        for (a in 0 until 3) ids["app$a"] = (0 until 2).map { r ->
            val key = "k$a-$r"
            val id = repo.ingest(RawNotification(key, "com.sample.app$a", "App $a", "P$r", "M$r", sender = "P$r", androidCategory = "msg",
                postedAt = t - 60_000L - r * 1_000L, messageAt = t - 60_000L - r * 1_000L))!!.id
            repo.markRelayed(key); assertTrue(poster.deliver(repo.get(id)!!, com.riyo.app.domain.engine.RelayKind.BUNDLE)); id
        }
        assertEquals(ids.values.flatten().toSet(), carriedIds())
        repo.markAllSeen(ids["app1"]!!)                                   // app1 is read elsewhere; one item of app2 too
        repo.markAllSeen(listOf(ids["app2"]!![0]))
        poster.represent()
        assertEquals(setOf(ids["app0"]!![0], ids["app0"]!![1], ids["app2"]!![1]), carriedIds())
        assertTrue("the summary stands", nm.activeNotifications.any { it.tag == RelayPoster.DASHBOARD_TAG })
        assertTrue("no per-app lines in Pull mode", nm.activeNotifications.none { it.tag?.startsWith(RelayPoster.BUNDLE_PREFIX) == true && it.packageName == context.packageName })
    }

    @Test fun measure_costShape() = runBlocking {
        for ((apps, per) in listOf(5 to 20, 20 to 25, 40 to 25)) {
            nm.cancelAll(); health.clear()
            db.clearAllTables()
            seed(apps, per)
            poster.slowRunMs = -1
            val t0 = System.nanoTime(); poster.represent(); val ms = (System.nanoTime() - t0) / 1_000_000
            println("MEASURED apps=$apps rows=${apps * per}: wall_ms=$ms ${line()}")
        }
    }
}
