package com.riyo.app.domain

import com.riyo.app.domain.engine.CaptureClass
import com.riyo.app.domain.engine.CaptureClassifier
import com.riyo.app.domain.engine.CaptureDisposition
import com.riyo.app.domain.engine.CaptureInput
import com.riyo.app.domain.engine.CaptureVerdictCache
import com.riyo.app.domain.engine.EventExtractor
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.RuleBasedEventExtractor
import com.riyo.app.domain.engine.TextSignals
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.ExtractedEvent
import com.riyo.app.domain.model.RawNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S1 hookup: timer-driven updates (a ride card re-posted every few seconds with the same words) are not re-run through
 * the extractor. The cache is in memory only, bounded, keyed by notification key with a fingerprint of the classified
 * fields; it holds no title or text. Synthetic texts only.
 */
class CaptureVerdictCacheTest {
    private val own = "com.riyo.app"

    private class Counting : EventExtractor {
        private val real = RuleBasedEventExtractor()
        var calls = 0
        override fun extract(notification: RawNotification, space: Category, signals: TextSignals): ExtractedEvent? { calls++; return real.extract(notification, space, signals) }
    }

    private fun ride(text: String = "Your driver is heading to the drop point", title: String = "Trip started") =
        CaptureInput("com.ubercab", true, CaptureInput.FLAG_ONGOING_EVENT or CaptureInput.FLAG_FOREGROUND_SERVICE, null, title, text, postedAt = 1_760_000_000_000L)

    @Test fun anIdenticalUpdateReusesTheVerdictWithoutTheExtractor() {
        val x = Counting()
        val cache = CaptureVerdictCache(CaptureClassifier(NotificationProcessor(extractor = x)))
        val first = cache.classify("k1", ride(), own, D1)
        val callsAfterFirst = x.calls
        assertTrue("the first post is classified", callsAfterFirst > 0)
        assertFalse(first.reused)
        assertEquals(CaptureDisposition.KEEP_LIVE, first.verdict.disposition)
        repeat(5) {
            val again = cache.classify("k1", ride().copy(postedAt = 1_760_000_000_000L + (it + 1) * 5_000L), own, D1)
            assertTrue("same fields: reused", again.reused)
            assertEquals(first.verdict, again.verdict)
        }
        assertEquals("the extractor was not run again", callsAfterFirst, x.calls)
    }

    @Test fun aChangedTextOrFlagReclassifies() {
        val x = Counting()
        val cache = CaptureVerdictCache(CaptureClassifier(NotificationProcessor(extractor = x)))
        cache.classify("k1", ride(), own, D1)
        val n = x.calls
        val changed = cache.classify("k1", ride(text = "Your driver is 2 mins away from the drop point"), own, D1)
        assertFalse("new words: classified again", changed.reused)
        assertTrue(x.calls > n)
        val m = x.calls
        val ended = cache.classify("k1", ride(title = "Thanks for riding", text = "Rate your trip").copy(flags = 0, isOngoing = false), own, D1)
        assertFalse(ended.reused)
        assertEquals("the key's verdict follows the latest fields", CaptureDisposition.KEEP, ended.verdict.disposition)
        assertEquals("a plain item is not a live-card candidate: no extractor", m, x.calls)
        // Another key with the same fields is its own entry.
        assertFalse(cache.classify("k2", ride(), own, D1).reused)
    }

    @Test fun aChangeToAnyClassifiedFieldMissesTheCache() {
        val cache = CaptureVerdictCache(CaptureClassifier())
        val base = ride()
        cache.classify("k", base, own, D1)
        listOf(
            base.copy(category = CaptureInput.CATEGORY_PROGRESS), base.copy(title = "Trip started!"), base.copy(sender = "A person"),
            base.copy(isGroupConversation = true), base.copy(flags = CaptureInput.FLAG_ONGOING_EVENT),
        ).forEach { changed ->
            assertFalse("$changed", cache.classify("k", changed, own, D1).reused)
            cache.classify("k", base, own, D1)
        }
    }

    @Test fun theCacheIsBounded() {
        val cache = CaptureVerdictCache(CaptureClassifier(), maxEntries = 8)
        repeat(50) { cache.classify("k$it", ride(), own, D1) }
        assertEquals(8, cache.size)
        assertTrue("the newest stays", cache.classify("k49", ride(), own, D1).reused)
        assertFalse("the oldest was dropped", cache.classify("k0", ride(), own, D1).reused)
    }

    @Test fun theCacheHoldsNoContent() {
        val cache = CaptureVerdictCache(CaptureClassifier())
        val secret = ride(title = "Trip started with Zyxwv", text = "Driver Qwertz is heading to the drop point")
        cache.classify("k", secret, own, D1)
        val dump = cache.toString()
        listOf("Zyxwv", "Qwertz", "drop point", "Trip started").forEach { assertFalse("no content in the cache: $it", dump.contains(it)) }
    }

    // ---- Distinct posts (OWNER-S1-DISTINCT-POSTS-1012): what is counted, per notification key.

    private fun change(cache: CaptureVerdictCache, key: String, i: CaptureInput, day: String = D1) = cache.classify(key, i, own, day).change
    private fun arriving(min: Int) = ride(title = "Driver arriving", text = "Your driver is $min mins away")
    private fun parcel(text: String, category: String? = null) =
        CaptureInput("com.flipkart.android", true, CaptureInput.FLAG_ONGOING_EVENT, category, "Your order", text, postedAt = 1_760_000_000_000L)
    private val add = { c: CaptureClass -> CaptureVerdictCache.TallyChange.Add(c) }
    private val none = CaptureVerdictCache.TallyChange.None

    @Test fun rule1_aNewPostCountsItsClass() {
        val cache = CaptureVerdictCache(CaptureClassifier())
        assertEquals(add(CaptureClass.KEEP_LIVE), change(cache, "k", ride()))
        assertEquals("another key is another post", add(CaptureClass.KEEP_LIVE), change(cache, "k2", ride()))
    }

    @Test fun rule2_anIdenticalRedeliveryIsNotCountedAgain() {
        val cache = CaptureVerdictCache(CaptureClassifier())
        change(cache, "k", ride())
        repeat(3) { assertEquals(none, change(cache, "k", ride())) }
    }

    @Test fun rule3_aTimerOnlyUpdateIsNotCounted() {
        val cache = CaptureVerdictCache(CaptureClassifier())
        assertEquals(add(CaptureClass.KEEP_LIVE), change(cache, "k", arriving(4)))
        assertEquals("4 min to 3 min: same ride stage", none, change(cache, "k", arriving(3)))
        assertEquals(none, change(cache, "k", arriving(2)))
    }

    @Test fun rule3_aProgressOnlyUpdateIsNotCounted() {
        val cache = CaptureVerdictCache(CaptureClassifier())
        val dl = { pct: Int -> CaptureInput("com.example.files", true, CaptureInput.FLAG_ONGOING_EVENT, CaptureInput.CATEGORY_PROGRESS, "Downloading", "$pct%") }
        assertEquals(add(CaptureClass.PROGRESS), change(cache, "d", dl(10)))
        assertEquals(none, change(cache, "d", dl(40)))
        assertEquals(none, change(cache, "d", dl(90)))
        // A live card marked progress, whose words change only in a figure: same delivery stage.
        assertEquals(add(CaptureClass.KEEP_LIVE), change(cache, "p", parcel("Package with order ID OD1234567890 is out for delivery, 5 stops away", CaptureInput.CATEGORY_PROGRESS)))
        assertEquals(none, change(cache, "p", parcel("Package with order ID OD1234567890 is out for delivery, 2 stops away", CaptureInput.CATEGORY_PROGRESS)))
    }

    @Test fun rule4_aMeaningfulLiveCardChangeIsCounted() {
        val cache = CaptureVerdictCache(CaptureClassifier())
        assertEquals(add(CaptureClass.KEEP_LIVE), change(cache, "r", arriving(2)))
        assertEquals("arriving to trip started: a new stage", add(CaptureClass.KEEP_LIVE), change(cache, "r", ride()))
        assertEquals(add(CaptureClass.KEEP_LIVE), change(cache, "p", parcel("Package with order ID OD1234567890 is out for delivery")))
        assertEquals("out for delivery to delivered", add(CaptureClass.KEEP_LIVE), change(cache, "p", parcel("Package with order ID OD1234567890 has been delivered")))
    }

    @Test fun rule5_aClassChangeWithoutANewEventMovesTheCount() {
        val cache = CaptureVerdictCache(CaptureClassifier())
        val caller = CaptureInput("com.truecaller", true, CaptureInput.FLAG_ONGOING_EVENT, null, "Caller ID", "Caller ID is active")
        assertEquals(add(CaptureClass.ONGOING_UNCLASSIFIED), change(cache, "t", caller))
        assertEquals("moved, not doubled", CaptureVerdictCache.TallyChange.Move(CaptureClass.ONGOING_UNCLASSIFIED, CaptureClass.SERVICE_SYSTEM, D1),
            change(cache, "t", caller.copy(flags = caller.flags or CaptureInput.FLAG_FOREGROUND_SERVICE)))
        assertEquals(none, change(cache, "t", caller.copy(flags = caller.flags or CaptureInput.FLAG_FOREGROUND_SERVICE)))
    }

    @Test fun rule5_losingRecognitionIsAReclassificationNotANewPost() {
        val cache = CaptureVerdictCache(CaptureClassifier())
        assertEquals(add(CaptureClass.KEEP_LIVE), change(cache, "r", ride()))
        val hidden = ride(title = "Uber", text = "Sensitive notification content hidden")
        assertEquals(CaptureVerdictCache.TallyChange.Move(CaptureClass.KEEP_LIVE, CaptureClass.SERVICE_SYSTEM, D1), change(cache, "r", hidden))
        assertEquals("recognised again, same stage: moved back", CaptureVerdictCache.TallyChange.Move(CaptureClass.SERVICE_SYSTEM, CaptureClass.KEEP_LIVE, D1), change(cache, "r", ride()))
    }

    @Test fun rule5_aClassChangeOnALaterDayCountsTheNewClassThatDay() {
        val cache = CaptureVerdictCache(CaptureClassifier())
        val caller = CaptureInput("com.truecaller", true, CaptureInput.FLAG_ONGOING_EVENT, null, "Caller ID", "Caller ID is active")
        change(cache, "t", caller, D1)
        assertEquals("the earlier day is left as it was", add(CaptureClass.SERVICE_SYSTEM),
            change(cache, "t", caller.copy(flags = caller.flags or CaptureInput.FLAG_FOREGROUND_SERVICE), D2))
        assertEquals(none, change(cache, "t", caller.copy(flags = caller.flags or CaptureInput.FLAG_FOREGROUND_SERVICE), D2))
    }

    @Test fun removalThenRepostUnderTheSameKeyIsANewPost() {
        val cache = CaptureVerdictCache(CaptureClassifier())
        change(cache, "k", ride())
        cache.forget("k")
        assertEquals(add(CaptureClass.KEEP_LIVE), change(cache, "k", ride()))
    }

    @Test fun anOverflowedKeyCountsAgainAsNew() {
        // Documented limitation: past the bound, the oldest key is forgotten and its next post counts as new.
        val cache = CaptureVerdictCache(CaptureClassifier(), maxEntries = 2)
        change(cache, "a", ride()); change(cache, "b", ride()); change(cache, "c", ride())
        assertEquals(add(CaptureClass.KEEP_LIVE), change(cache, "a", ride()))
    }

    @Test fun reprocessingIsAvoidedEvenWhenCountingSkips() {
        val x = Counting()
        val cache = CaptureVerdictCache(CaptureClassifier(NotificationProcessor(extractor = x)))
        change(cache, "k", arriving(4))
        val n = x.calls
        change(cache, "k", arriving(4))
        assertEquals("identical fields: no extractor", n, x.calls)
        change(cache, "k", arriving(3))
        assertTrue("changed words: classified again (and still not counted)", x.calls > n)
    }

    @Test fun concurrentIdenticalPostsForOneKeyCountOnce() {
        // N3: the verdict reuse and the Add/Move/None decision are one atomic step per key.
        repeat(20) { round ->
            val cache = CaptureVerdictCache(CaptureClassifier())
            val threads = 32
            val start = java.util.concurrent.CountDownLatch(1)
            val pool = java.util.concurrent.Executors.newFixedThreadPool(threads)
            try {
                val results = (1..threads).map { pool.submit<CaptureVerdictCache.TallyChange> { start.await(); change(cache, "k", ride()) } }
                start.countDown()
                val changes = results.map { it.get(10, java.util.concurrent.TimeUnit.SECONDS) }
                assertEquals("round $round: one count for $threads identical callbacks", 1, changes.count { it is CaptureVerdictCache.TallyChange.Add })
                assertEquals(threads - 1, changes.count { it == none })
            } finally { pool.shutdownNow() }
        }
    }

    private companion object { const val D1 = "2026-10-12"; const val D2 = "2026-10-13" }
}
