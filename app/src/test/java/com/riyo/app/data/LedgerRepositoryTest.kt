package com.riyo.app.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.MigrationTest.Companion.count
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.repository.LedgerRepository
import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.EventStage
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.ShadeReaction
import com.riyo.app.service.ReminderAlerts
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Phase 5A: the content-free ledger outlives retention; v10 → v11 keeps everything (synthetic data). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LedgerRepositoryTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build()
    @After fun tearDown() = db.close()
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)
    private val repo = LedgerRepository(db)
    private val amazon = "in.amazon.mShop.android.shopping"
    /**
     * Days to read back. observeEvents and observeSourceDays cut their window by the real clock, but the synthetic
     * notifications sit at Fixtures.now (30 Sep 2026): 400 days, plus every day since that fixture day, keeps it inside
     * the window whatever day the test runs (400 alone ran out on 4 Nov 2027).
     */
    private val window = 400 + maxOf(0L, ChronoUnit.DAYS.between(Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), LocalDate.now(zone))).toInt()

    @Test fun anEventSurvivesWhenItsNotificationsAreGone() = runBlocking {
        val shipped = Msg.run(Msg.app(amazon, "Amazon", "Shipped", "Order #402-5551234-7654321 has been shipped", 2 * 24 * 60))
        val out = Msg.run(Msg.app(amazon, "Amazon", "Arriving today", "Your package is out for delivery. Order #402-5551234-7654321", 60))
        repo.sync(listOf(shipped, out), now, zone)
        var e = repo.observeEvents(window).first().single()
        assertEquals(EventKind.DELIVERY, e.kind); assertEquals(EventStage.OUT_FOR_DELIVERY, e.stage); assertEquals(2, e.updates)

        // Retention removed "Shipped"; the parcel is delivered. Same event, one more update, never fewer.
        val delivered = Msg.run(Msg.app(amazon, "Amazon", "Delivered", "Your package was delivered. Order #402-5551234-7654321", 5))
        repo.sync(listOf(out, delivered), now, zone)
        e = repo.observeEvents(window).first().single()
        assertEquals(EventStage.DELIVERED, e.stage); assertTrue(e.done); assertEquals(3, e.updates)

        // Syncing again changes nothing; the ledger holds no text or order number.
        repo.sync(listOf(out, delivered), now, zone)
        assertEquals(1, repo.observeEvents(window).first().size)
        db.query("SELECT * FROM event_ledger", null).use { c ->
            c.moveToFirst()
            val row = (0 until c.columnCount).joinToString { i -> runCatching { c.getString(i) }.getOrDefault("") }
            assertFalse(row.contains("402-5551234")); assertFalse(row.contains("package"))
        }
    }

    @Test fun sourceDaysCountWhatMatteredAndNeverShrink() = runBlocking {
        val asha = (1..3).map { note(space = Category.PERSONAL, title = "Asha", sender = "Asha", app = "WhatsApp", pkg = "com.whatsapp", minutesAgo = 30L * it) }
        // Contract v4 Decision 8: only explicit evidence matters (👍 here); opening it in the app does not.
        val opened = asha.mapIndexed { i, n -> when (i) { 0 -> n.copy(feedback = 1); 1 -> n.copy(reaction = ShadeReaction.OPENED, reactedAt = n.postedAt + MIN); else -> n } }
        repo.sync(opened, now, zone)
        val row = repo.observeSourceDays(window, zone).first().single { it.label == "Asha" }
        assertEquals(3, row.received); assertEquals(1, row.mattered); assertTrue(row.isPerson)
        // Retention removed two of them: the day keeps its counts.
        repo.sync(opened.take(1), now, zone)
        assertEquals(3, repo.observeSourceDays(window, zone).first().single { it.label == "Asha" }.received)
    }

    // Entity boundary (session 24): a per-person row stored before 0.37.4 for a brand is removed once Riyo re-derives the day.
    @Test fun aBrandStoredAsAPersonIsRemovedOnSync() = runBlocking {
        val brand = note(space = Category.PERSONAL, title = "Domino’s Pizza India", text = "Dear Customer, your wallet has been credited",
            sender = "Domino’s Pizza India", app = "WhatsApp Business", pkg = "com.whatsapp.w4b", minutesAgo = 30)
        val asha = note(space = Category.PERSONAL, title = "Asha", sender = "Asha", app = "WhatsApp", pkg = "com.whatsapp", minutesAgo = 20)
        val day = java.time.Instant.ofEpochMilli(brand.postedAt).atZone(zone).toLocalDate().toString()
        db.ledger().upsertSourceDays(listOf(com.riyo.app.data.local.SourceDayEntity(day, com.riyo.app.data.local.IdHash.of("old-brand-key"),
            "com.whatsapp.w4b", "WhatsApp Business", "Domino’s Pizza India", true, 3, 0, now, 0)))
        repo.sync(listOf(brand, asha), now, zone)
        val rows = repo.observeSourceDays(window, zone).first()
        assertEquals(listOf("Asha"), rows.filter { it.isPerson }.map { it.label })
        assertTrue(rows.any { !it.isPerson && it.label == "WhatsApp Business" })
    }

    @Test fun reminderTextNamesTheSourceNeverTheMessage() {
        val chat = note(space = Category.PERSONAL, title = "Mom", sender = "Mom", text = "Where are you? Call me.", app = "WhatsApp", pkg = "com.whatsapp")
        assertEquals("Mom · WhatsApp", ReminderAlerts.line(chat))
        val bill = note(title = "BESCOM", text = "Pay Rs 1,240", event = Fixtures.event(com.riyo.app.domain.model.EventType.BILL_DUE, amount = 1240.0), app = "Messages")
        assertEquals("Bill due · Messages", ReminderAlerts.line(bill))
    }

    @Test fun v10ToV11AddsTheLedgerAndKeepsEverything() {
        val name = "v11-migration.db"
        helper.createDatabase(name, 10).use { d ->
            d.execSQL("INSERT INTO usage_days (day, screenTimeMs, sessions, unlocks, measuredFrom, complete, updatedAt) VALUES ('2026-09-29', 1000, 2, 3, 0, 1, 5)")
        }
        helper.runMigrationsAndValidate(name, 11, true, RiyoDatabase.MIGRATION_10_11).use { d ->
            assertEquals(1, d.count("usage_days")); assertEquals(0, d.count("event_ledger")); assertEquals(0, d.count("source_days"))
        }
    }
}
