package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.MigrationTest.Companion.count
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.UsageSessionEntity
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.BehaviourRepository
import com.riyo.app.data.repository.LioRepository
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.domain.lio.CandidateState
import com.riyo.app.domain.lio.ConfirmationSource
import com.riyo.app.domain.lio.ExperienceType
import com.riyo.app.domain.lio.Rating
import com.riyo.app.domain.lio.SignalType
import com.riyo.app.domain.lio.ValueTag
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RawNotification
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/**
 * Lio end to end on the real pipeline: a synthetic bank notification → Riyo's own extractor → a candidate
 * → an answer → a memory (XF-02: Srio's screen sessions are present but not read). Plus forgetting, erasing and v13 → v14.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LioRepositoryTest {
    private val f = RepoFixture()
    @After fun tearDown() = f.close()
    @get:Rule val tmp = TemporaryFolder()
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)
    private val zone = ZoneId.systemDefault()
    private val day = LocalDate.now(zone).minusDays(1)
    private fun at(h: Int, m: Int = 0) = day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private val settings by lazy { SettingsRepository(ApplicationProvider.getApplicationContext(), PreferenceDataStoreFactory.create { tmp.newFile("p.preferences_pb") }) }
    private val lio by lazy { LioRepository(f.db, settings, { f.all() }, { _, _ -> emptyList() }) }

    private suspend fun pay(text: String, h: Int, m: Int) = f.repo.ingest(RawNotification("pay$h$m", "com.synthetic.bank", "Synthetic Bank", "Transaction alert", text, postedAt = at(h, m)))

    private suspend fun evening() {
        val S = BehaviourRepository.KIND_SCREEN
        f.db.usage().insertSessions(listOf(
            UsageSessionEntity(packageName = "", start = at(18, 20), end = at(18, 40), kind = S),
            UsageSessionEntity(packageName = "", start = at(19, 38), end = at(19, 41), kind = S),
            UsageSessionEntity(packageName = "", start = at(21, 5), end = at(21, 30), kind = S),
        ))
    }

    @Test fun aRealPaymentNotificationBecomesACandidateThenAMemory() = runBlocking {
        settings.setLio(enabled = true)
        pay("Rs.350.00 paid to LANTERN COFFEE HOUSE via UPI. Ref 000000000000", 19, 40)
        assertEquals("the real extractor read the merchant", EventType.DEBIT, f.all().single().event?.type)
        evening()   // Fio's own screen periods are stored, as on a phone with Behaviour on; XF-02: Lio reads none of them.
        assertEquals(1, lio.scan(now = at(23, 0)))
        val c = lio.observeOpen().first().single()
        assertEquals("Lantern Coffee House", c.placeLabel); assertEquals(ExperienceType.COFFEE, c.guess)
        assertEquals("the payment only, no quiet stretch", listOf(SignalType.PAYMENT), c.evidence.map { it.type })
        assertEquals("timed at the payment", at(19, 40), c.start); assertEquals(at(19, 40), c.end)
        val memId = lio.confirm(c.id, ExperienceType.COFFEE, ConfirmationSource.PROMPT_YES, now = at(23, 5))!!
        assertTrue(lio.observeOpen().first().isEmpty())
        val row = f.db.lio().memory(memId)!!
        assertNull("XF-Q1: no phone numbers stored, null not 0", row.phoneActiveMin); assertNull(row.unlocks)
        lio.rate(memId, Rating.LOVED); lio.setTags(memId, setOf(ValueTag.PEACE))
        val m = lio.memories().single()
        assertEquals(Rating.LOVED, m.rating); assertEquals(setOf(ValueTag.PEACE), m.valueTags)
        assertFalse("no amount in a memory", listOf(m.placeLabel, m.evidenceSummary).joinToString().contains("350"))
        // A second scan never re-asks about the same visit.
        assertEquals(0, lio.scan(now = at(23, 30)))
    }

    @Test fun lioIsOffUntilTurnedOn() = runBlocking {
        pay("Rs.350.00 paid to LANTERN COFFEE HOUSE via UPI.", 19, 40); evening()
        assertEquals(0, lio.scan(now = at(23, 0)))
        assertTrue(lio.observeOpen().first().isEmpty())
    }

    @Test fun ignoringTwiceMutesThePlaceAndForgetAllClearsIt() = runBlocking {
        settings.setLio(enabled = true)
        pay("Rs.350.00 paid to FERN KITCHEN via UPI.", 19, 40); evening()
        lio.scan(now = at(23, 0))
        assertFalse(lio.ignore(lio.observeOpen().first().single().id, now = at(23, 1)))
        pay("Rs.220.00 paid to FERN KITCHEN via UPI.", 13, 10)
        lio.scan(now = at(23, 2))
        val second = lio.observeOpen().first().single()
        assertTrue("second ignore mutes", lio.ignore(second.id, now = at(23, 3)))
        assertTrue(settings.current().noticedDeclined.any { it.startsWith("lio:place:") })
        lio.forgetAll()
        assertTrue(settings.current().noticedDeclined.none { it.startsWith("lio:place:") })
        assertEquals(mapOf("memories" to 0), lio.counts())
    }

    @Test fun forgetAndEraseEverything() = runBlocking {
        settings.setLio(enabled = true)
        pay("Rs.350.00 paid to LANTERN COFFEE HOUSE via UPI.", 19, 40); evening()
        lio.scan(now = at(23, 0))
        val id = lio.confirm(lio.observeOpen().first().single().id, ExperienceType.COFFEE, ConfirmationSource.PROMPT_YES)!!
        val gone = lio.forget(id)!!
        assertTrue(lio.memories().isEmpty())
        lio.restore(gone); assertEquals(1, lio.memories().size)
        NotificationRepository(f.db, settings = { RiyoSettings() }).resetEverything()
        assertTrue(lio.memories().isEmpty()); assertEquals(mapOf("memories" to 0), lio.counts())
    }

    @Test fun answersCloseTheCandidateAndDropItsEvidence() = runBlocking {
        settings.setLio(enabled = true)
        pay("Rs.350.00 paid to LANTERN COFFEE HOUSE via UPI.", 19, 40); evening()
        lio.scan(now = at(23, 0))
        val c = lio.observeOpen().first().single()
        lio.reject(c.id, now = at(23, 1))
        assertTrue(lio.observeOpen().first().isEmpty())
        assertEquals(1, lio.counts()["candidates_rejected"])
        lio.reopen(c.id)
        val back = lio.observeOpen().first().single()
        assertTrue("evidence was dropped when it closed", back.evidence.isEmpty())
        assertNull(lio.confirm(9_999, ExperienceType.OTHER, ConfirmationSource.MANUAL))
        assertEquals(CandidateState.CANDIDATE, back.state)
    }

    @Test fun v13ToV14AddsLioAndKeepsEverything() {
        val name = "v14-migration.db"
        helper.createDatabase(name, 13).use { d ->
            d.execSQL("INSERT INTO usage_days (day, screenTimeMs, sessions, unlocks, measuredFrom, complete, updatedAt) VALUES ('2026-09-29', 1000, 2, 3, 0, 1, 5)")
            d.execSQL("INSERT INTO people (name, relationship, label, important, note, contactKey, senderLabel, source, confidence, privacy, createdAt, updatedAt) VALUES ('P', 'FAMILY', NULL, 0, NULL, NULL, NULL, 'USER', 'HIGH', 'NORMAL', 1, 1)")
        }
        helper.runMigrationsAndValidate(name, 14, true, RiyoDatabase.MIGRATION_13_14).use { d ->
            assertEquals(1, d.count("usage_days")); assertEquals(1, d.count("people"))
            assertEquals(0, d.count("lio_candidates")); assertEquals(0, d.count("lio_memories"))
        }
    }
}
