package com.riyo.app.service

import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.data.local.NotificationEntity
import com.riyo.app.domain.engine.HomeRows
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.ui.dio.DioSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 0.57.4 (shade recount 8-10 s on the phone with 3,602 rows): a phone-sized store (3,600+ rows). The recount decodes only the rows
 * Home's bands can need, gives exactly the needs-you set the full pipeline gives, is computed once per input stamp for the shade
 * AND the widget, and stays inside a generous timing guard.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShadeLargeFixtureTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container

    @Before fun fill() = runBlocking {
        HomeSnapshot.resetForTests(); ShadeRefresher.resetForTests()
        c.settings.setCaptureLocked(false); c.settings.setProcessingEnabled(true)
        com.riyo.app.domain.engine.PrivacyPresentationPolicy.hideNames = false
        LargeFixture.fill(c, 3600)
        // The app's start-up backfill (RiyoApplication) runs asynchronously and rewrites any row written by an older extractor; the fixture
        // is current, and this makes the point deterministic whichever way the race would have gone.
        assertEquals(0, c.repository.backfillEvents())
    }
    @After fun stop() { runCatching { c.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() } }

    private suspend fun fullPipelineKeys(now: Long = System.currentTimeMillis()): Pair<List<String>, Long> {
        val t0 = System.nanoTime()
        val src = DioSource(c.repository.observeAll().first(), SpaceCatalog(c.repository.observeCustomSpaces().first()), now,
            c.repository.observeRules().first(), c.settings.current(), c.repository.observeReminders().first())
        val keys = ShadeRefresher.awareness(src).map { it.key }
        return keys to (System.nanoTime() - t0) / 1_000_000
    }

    @Test fun decodesOnlyWhatTheBandsNeed_andGivesTheSameSet() = runBlocking {
        val fixed = System.currentTimeMillis()
        HomeSnapshot.clockForTests = { fixed }                    // one clock for both pipelines
        val (fullKeys, fullMs) = fullPipelineKeys(fixed)
        assertTrue("the fixture has something that needs you: $fullKeys", fullKeys.isNotEmpty())
        val (snap, fresh) = HomeSnapshot.get(app)
        assertTrue(fresh)
        println("LARGE stored=${snap.stored} decoded=${snap.decoded} full_pipeline_ms=$fullMs load_ms=${snap.loadMs} bands_ms=${snap.bandsMs}")
        assertTrue("stored rows: ${snap.stored}", snap.stored >= 3600)
        assertTrue("decoded ${snap.decoded} of ${snap.stored}: not the whole table", snap.decoded <= snap.stored / 2)
        assertEquals("same needs-you set, same order, from far fewer rows; only-full=${fullKeys - snap.items.map { it.key }.toSet()} only-pruned=${snap.items.map { it.key } - fullKeys.toSet()}", fullKeys, snap.items.map { it.key })
        // The glance counts equal the original GlanceSummary.of over ALL rows (one pass over Home's plan, far fewer rows).
        val now = fixed
        val all = c.repository.observeAll().first()
        val prefs = c.settings.current()
        val ref = com.riyo.app.domain.engine.GlanceSummary.of(all, now, prefs.mode, java.time.ZoneId.systemDefault(),
            com.riyo.app.domain.engine.GlanceHealth.UNKNOWN, com.riyo.app.domain.engine.AttentionInputs.of(all, now, prefs, c.repository.observeReminders().first(), c.repository.observeRules().first()))
        assertEquals("waiting", ref.waiting, snap.glance.waiting); assertEquals("dueToday", ref.dueToday, snap.glance.dueToday)
        assertEquals("held", ref.held, snap.glance.held); assertEquals("live", ref.live, snap.glance.live)
    }

    /**
     * The pruned pipeline must never omit a needs-you object the full pipeline lists, at ANY clock: the same pinned `now` is read once by both,
     * and it is swept across the due-day window (the fixture bills fall due 2 h after the fixture was built), the 49 h edge of the row rule and
     * beyond. (Phase 2 asked for a loop under load; every iteration here is a fresh snapshot against the full pipeline.)
     */
    @Test fun prunedAndFullAgreeAtEveryClock_acrossTheDueWindowAndTheRowEdge() = runBlocking {
        val base = System.currentTimeMillis()
        val h = 3_600_000L
        val offsets = listOf(0L, h, 119 * 60_000L, 2 * h + 60_000L, 3 * h, 11 * h, 13 * h, 24 * h, 25 * h, 47 * h, 49 * h - 60_000L, 49 * h + 60_000L, 60 * h)
        offsets.forEach { off ->
            val fixed = base + off
            HomeSnapshot.resetForTests(); HomeSnapshot.clockForTests = { fixed }
            val (fullKeys, _) = fullPipelineKeys(fixed)
            val (snap, _) = HomeSnapshot.get(app)
            assertEquals("at +${off / 60_000} min: only-full=${fullKeys - snap.items.map { it.key }.toSet()} only-pruned=${snap.items.map { it.key } - fullKeys.toSet()}",
                fullKeys, snap.items.map { it.key })
        }
    }

    /**
     * ROOT CAUSE of the flake seen in loaded batches (the pruned set missing the old BILL_DUE rows the full pipeline listed). The old fixture
     * wrote rows with eventVersion 0, so the app's ASYNCHRONOUS start-up backfill (RiyoApplication -> backfillEvents) re-read each row's text and
     * erased the stored BILL_DUE type on rows whose text names no event. Whether that landed between the two pipelines depended on machine
     * load (cold full_pipeline_ms=6775 in the failing batch). Production reads one consistent store; this proves the mechanism.
     */
    @Test fun rootCause_aStartupBackfillRewritesRowsAnOlderExtractorWrote() = runBlocking {
        val dao = c.database.notifications()
        c.database.openHelper.writableDatabase.execSQL("DELETE FROM notifications")
        LargeFixture.fill(c, 3600, currentExtractor = false)
        fun typed() = c.database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM notifications WHERE eventType = 'BILL_DUE'").use { it.moveToFirst(); it.getInt(0) }
        val before = typed()
        assertTrue("the old-style fixture has typed bills: $before", before > 0)
        val rewritten = c.repository.backfillEvents()
        assertTrue("the backfill touched the old-extractor rows: $rewritten", rewritten >= 3600)
        assertEquals("their stored BILL_DUE types are gone (the text names no bill)", 0, typed())
        assertTrue(dao.count() >= 3600)
    }

    @Test fun theSqlRowSetEqualsThePureRule() = runBlocking {
        val now = System.currentTimeMillis()
        val all = c.repository.observeAll().first()
        val viaSql = c.repository.homeRows(now).map { it.id }.toSet()
        val viaRule = all.filter { HomeRows.keep(it, now) }.map { it.id }.toSet()
        assertEquals("onlyRule=${(viaRule - viaSql).size} onlySql=${(viaSql - viaRule).size} e.g. ${all.filter { it.id in (viaRule - viaSql) + (viaSql - viaRule) }.take(3).map { "${it.id}:${it.event?.type}:${it.event?.dueAt}:${it.postedAt}" }}", viaRule, viaSql)
        assertTrue(viaSql.size < all.size)
    }

    @Test fun shadeAndWidgetShareOneCompute_andAnUnchangedStampNeverRecomputes() = runBlocking {
        val (a, f1) = HomeSnapshot.get(app)          // the widget's refresh
        val (b, f2) = HomeSnapshot.get(app)          // the shade's, same stamp
        assertTrue(f1); assertFalse("no second compute", f2)
        assertTrue(a === b)
        val glance = summary(app)                    // the widget's own path
        assertEquals(a.items.size, glance.needYou)
        val shade = ShadeRefresher.compute(app)
        assertEquals(a.items.size, shade.itemCount)
        // a real change moves the stamp: recomputed once
        c.repository.ingest(RawNotification("k-new", "com.whatsapp", "WhatsApp", "Asha", "call me", sender = "Asha", androidCategory = "msg",
            postedAt = System.currentTimeMillis() - 5_000L, messageAt = System.currentTimeMillis() - 5_000L))
        val (_, f3) = HomeSnapshot.get(app)
        assertTrue(f3)
    }

    @Test fun timingGuard_aRecountOnAPhoneSizedStoreIsNotSeconds() = runBlocking {
        HomeSnapshot.get(app)                        // warm
        HomeSnapshot.resetForTests()
        val t0 = System.nanoTime()
        val (snap, _) = HomeSnapshot.get(app)
        val total = (System.nanoTime() - t0) / 1_000_000
        println("LARGE timing total_ms=$total load_ms=${snap.loadMs} bands_ms=${snap.bandsMs} decoded=${snap.decoded} stored=${snap.stored}")
        // Generous: the unpruned pipeline took ~1.4-2.1 s on this JVM (8-10 s on the phone, which is several times slower). The compute
        // stages (rows + bands + glance) must stay far below that; an order-of-magnitude regression fails. (Stamp queries are not counted:
        // they wait on Room's executors, which a busy build machine can delay.)
        assertTrue("recount stages took ${snap.loadMs + snap.bandsMs} ms", snap.loadMs + snap.bandsMs < 3_000)
    }
}

/** A phone-like store inserted straight into the table (ingest is far too slow for 3,600 rows): many apps, mostly old, a few old events. */
object LargeFixture {
    /** [currentExtractor] false = rows as an older extractor wrote them (eventVersion 0): the startup backfill rewrites them from their text. */
    suspend fun fill(c: com.riyo.app.AppContainer, rows: Int, currentExtractor: Boolean = true) {
        val now = System.currentTimeMillis()
        val dao = c.database.notifications()
        c.database.withTransaction {
            repeat(rows) { i ->
                val chat = i % 3 == 0
                val who = "Person${i % 57}"
                val at = now - i * 150_000L - 30_000L          // 3,600 rows over 6.25 days (inside the 7-day retention): two thirds are older than 49 h
                val old = at < now - 3 * 24 * 3_600_000L
                dao.insert(NotificationEntity(
                    sbnKey = "k$i", packageName = "com.synthetic.app${i % 40}", appName = "App${i % 40}",
                    title = if (chat) who else "Update $i", text = "body of item $i number ${i % 11}", subText = null,
                    sender = if (chat) who else null, isGroupConversation = false, androidCategory = if (chat) "msg" else null, appCategoryHint = 0,
                    postedAt = at, category = if (chat) "PERSONAL" else "OTHER", categoryConfidence = 0.5f, priorityScore = if (i % 25 == 0) 70 else 30,
                    priorityLevel = if (i % 25 == 0) "IMPORTANT" else if (i % 5 == 0) "LOW" else "NORMAL", scoreReasons = "", contentHash = i,
                    recentFromSameApp = 0, isRead = i % 4 != 0,
                    eventVersion = if (currentExtractor) com.riyo.app.domain.engine.RuleBasedEventExtractor.VERSION else 0,
                    // a few old rows that must be kept whole: dated events, a pinned one, a learning signal
                    eventType = if (old && i % 211 == 0) "BILL_DUE" else null, eventDueAt = if (old && i % 211 == 0) now + 2 * 3_600_000L else null,
                    isPinned = old && i % 307 == 0, feedback = if (old && i % 401 == 0) 1 else 0))
            }
        }
        // Something that really needs the user, ingested the normal way.
        val t = now - 20 * 60_000L
        c.repository.ingest(RawNotification("fraud-1", "com.synthetic.bank", "BankCo", "Bank", "Suspicious transaction on card 4421", postedAt = t))
        c.repository.ingest(RawNotification("dm-1", "com.whatsapp", "WhatsApp", "Asha", "can you call me", sender = "Asha", androidCategory = "msg", postedAt = t, messageAt = t))
    }
}
