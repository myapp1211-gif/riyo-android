package com.riyo.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.domain.engine.NoiseFingerprint
import com.riyo.app.domain.model.RawNotification
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Collections
import java.util.concurrent.Executors

/**
 * 0.56.0 ANR: NotificationRepository.rescore ran the fingerprint regexes on the main thread over ~4,000 rows. Now the work
 * runs on an injected compute dispatcher, and the per-row fingerprint is computed once (Index) with identical answers.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RescoreOffMainTest {
    @Test fun indexAnswersExactlyLikeTheListVersion_overAThousandsRowGoldenSet() {
        val now = 1_700_000_000_000L
        val rnd = java.util.Random(20261018)
        val titles = listOf("Order #", "Your ride #", "Daily summary", "Payment of Rs # received", "New message", "Offer ends in # hours")
        val rows = (0 until 3000).map { i ->
            com.riyo.app.domain.model.RiyoNotification(
                id = i.toLong() + 1, key = "k$i", packageName = "p", appName = "P",
                title = titles[rnd.nextInt(titles.size)] + rnd.nextInt(900), text = "Ships in ${rnd.nextInt(5)} days!",
                sender = null,
                // spread across ~20 days so the 14-day window edge, equal timestamps and "later than me" all occur
                postedAt = now - (rnd.nextInt(20 * 24 * 60) / 3) * 3 * 60_000L,
                category = com.riyo.app.domain.model.Category.OTHER, score = 50, level = com.riyo.app.domain.model.PriorityLevel.NORMAL, reasons = emptyList(),
                isRead = rnd.nextInt(9) == 0, isPinned = rnd.nextInt(40) == 0, feedback = if (rnd.nextInt(30) == 0) 1 else 0, isDemo = false,
            )
        }
        val idx = NoiseFingerprint.Index(rows)
        var withRepeats = 0
        rows.forEach { n ->
            val expected = legacy(n.title, n.text, n.postedAt, rows, n.id)
            assertEquals("row ${n.id}", expected, NoiseFingerprint.repeatsOf(n.title, n.text, n.postedAt, idx, n.id))
            if (expected.first > 0) withRepeats++
        }
        assertTrue("the golden set exercises repeats ($withRepeats)", withRepeats > 500)
        assertEquals(legacy("Order #3", "Ships in 2 days!", now + 5, rows, -1), idx.repeatsOf("Order #3", "Ships in 2 days!", now + 5))
    }

    private fun legacy(title: String, text: String, postedAt: Long, history: List<com.riyo.app.domain.model.RiyoNotification>, selfId: Long): Pair<Int, Boolean> {
        val fp = NoiseFingerprint.of(title, text)
        val same = history.filter { it.id != selfId && it.postedAt < postedAt && postedAt - it.postedAt <= NoiseFingerprint.WINDOW_MS && NoiseFingerprint.of(it.title, it.text) == fp }
        return same.size to same.any(NoiseFingerprint::engaged)
    }

    @Test fun rescoreOfThousandsOfRowsRunsOnTheInjectedDispatcher_notTheCallersThread() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build()
        val exec = Executors.newSingleThreadExecutor { Thread(it, "rescore-compute") }
        val threads = Collections.synchronizedSet(mutableSetOf<String>())
        val repo = NotificationRepository(db, settings = { RiyoSettings(processingEnabled = true) },
            contacts = { threads += Thread.currentThread().name; null }, computeDispatcher = exec.asCoroutineDispatcher())
        val now = System.currentTimeMillis()
        val first = repo.ingest(RawNotification("k0", "com.shop", "Shop", "Order #1", "Ships in 2 days", sender = "Ravi", postedAt = now - 5_000))!!
        val template = db.notifications().getById(first.id)!!
        repeat(3000) { i -> db.notifications().insert(template.copy(id = 0, postedAt = now - 10_000L - i * 60_000L, title = "Order #$i", sbnKey = "k${i + 1}")) }
        threads.clear()
        val callerThread = Thread.currentThread().name
        repo.rescoreAll()
        assertTrue("work ran on the compute dispatcher: $threads", threads.isNotEmpty() && threads.all { it.startsWith("rescore-compute") })
        assertTrue(!callerThread.startsWith("rescore-compute"))
        // Rescoring again changes nothing (same inputs, same results).
        val a = db.notifications().getSince(0)
        repo.rescoreAll()
        assertEquals(a.map { it.priorityScore to it.reasonCodes }, db.notifications().getSince(0).map { it.priorityScore to it.reasonCodes })
        exec.shutdown(); db.close()
    }
}
