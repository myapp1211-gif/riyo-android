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
