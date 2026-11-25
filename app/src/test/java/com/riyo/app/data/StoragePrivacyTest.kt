package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.MigrationTest.Companion.count
import com.riyo.app.data.local.BehaviorEntity
import com.riyo.app.data.local.IdHash
import com.riyo.app.data.local.LedgerEventEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.SecretBox
import com.riyo.app.data.local.SourceDayEntity
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.LedgerRepository
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.data.repository.Retention
import com.riyo.app.data.repository.toDomain
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.service.EraseEverything
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

/** Contract v4 Decisions 5, 6, 7: hashed identifiers, sealed settings, the retention table, a true erase, migration 16 → 17. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StoragePrivacyTest {
    @get:Rule val tmp = TemporaryFolder()
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private lateinit var db: RiyoDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var store: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>
    private val now = System.currentTimeMillis()
    private val day = 86_400_000L

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java).allowMainThreadQueries().build()
        store = PreferenceDataStoreFactory.create { File(tmp.root, "prefs.preferences_pb") }
        settings = SettingsRepository(context, store)
    }
    @After fun tearDown() = db.close()

    private fun raw(): String = File(tmp.root, "prefs.preferences_pb").readBytes().toString(Charsets.ISO_8859_1)

    @Test fun sensitiveSettingsAreSealed_neverPlaintextOnDisk() = runBlocking {
        settings.setUserName("Riyaz Ahmed")
        settings.setLifePlace(12.97, 77.59)
        settings.declineNoticed("p:" + IdHash.of("s:com.whatsapp:+91 73311 32223"))
        val s = settings.current()
        assertEquals("Riyaz Ahmed", s.userName); assertEquals(13.0, s.lifeLat!!, 0.01)
        val disk = raw()
        assertFalse("name is sealed", disk.contains("Riyaz"))
        assertFalse("no raw number anywhere", disk.contains("73311"))
        assertFalse("no raw coordinates", disk.contains("12.9") || disk.contains("13.0"))
    }

    @Test fun regression18_rawSenderIdentifiersNeverPersistInDeclinedOrForgottenKeys() = runBlocking {
        // An older version stored them raw: the one-time migration hashes and seals them.
        store.edit {
            it[stringSetPreferencesKey("noticed_declined")] = setOf("p:s:com.whatsapp:+91 73311 32223", "digest")
            it[stringSetPreferencesKey("forgotten_learning")] = setOf("daily:com.game")
            it[stringPreferencesKey("user_name")] = "Riyaz"
        }
        settings.migrateToV4()
        val s = settings.current()
        assertTrue("digest" in s.noticedDeclined)
        assertTrue("p:" + IdHash.of("s:com.whatsapp:+91 73311 32223") in s.noticedDeclined)
        assertTrue(IdHash.of("daily:com.game") in s.forgottenLearning)
        assertEquals("Riyaz", s.userName)
        val disk = raw()
        assertFalse(disk.contains("73311")); assertFalse(disk.contains("Riyaz")); assertFalse(disk.contains("com.game"))
    }

    /** X1 (KEY_SIDE_FINDINGS_X1_X4_2026-11-25 section 2.6): old sender keys are hashed only with the phone's own salt, never another. */
    @Test fun migrateToV4_withoutThePhonesSalt_leavesOldSenderKeysAsTheyWere_thenMovesThemWithTheSalt() = runBlocking {
        val declined = setOf("p:s:com.whatsapp:+91 73311 32223", "digest")
        store.edit {
            it[stringSetPreferencesKey("noticed_declined")] = declined
            it[stringSetPreferencesKey("forgotten_learning")] = setOf("daily:com.game")
        }
        IdHash.uninstallForTests()                                                   // a start in the storage-error state
        try {
            settings.migrateToV4()
            val p = store.data.first()
            assertEquals("left exactly as the older version wrote them", declined, p[stringSetPreferencesKey("noticed_declined")])
            assertEquals(setOf("daily:com.game"), p[stringSetPreferencesKey("forgotten_learning")])
            assertNull("nothing hashed with another salt", p[stringPreferencesKey("e_noticed_declined")])
            assertNull(p[stringPreferencesKey("e_forgotten_learning")])
        } finally { IdHash.install(ByteArray(32) { 3 }) }                             // the salt TestRiyoApplication installs
        settings.migrateToV4()                                                       // the next start, with the salt
        val s = settings.current()
        assertTrue("digest" in s.noticedDeclined)
        assertTrue("p:" + IdHash.of("s:com.whatsapp:+91 73311 32223") in s.noticedDeclined)
        assertTrue(IdHash.of("daily:com.game") in s.forgottenLearning)
        assertNull(store.data.first()[stringSetPreferencesKey("noticed_declined")])
        val disk = raw()
        assertFalse(disk.contains("73311")); assertFalse(disk.contains("com.game"))
    }

    /** "Same bill?" answers hold card digits in their pair key: only the hash is stored, sealed; reset learning forgets them. */
    @Test fun billAnswers_storedHashedAndSealed_forgottenOnReset() = runBlocking {
        val pair = "CARD_DUE|com.phonepe.app|idfc|4321|credit card payment~CARD_DUE|net.one97.paytm|idfc|4321|credit card payment"
        settings.linkBills(pair, same = true)
        assertEquals(true, settings.current().billLinks[IdHash.of(pair)])
        settings.linkBills(pair, same = false)                                       // a later answer replaces it
        assertEquals(mapOf(IdHash.of(pair) to false), settings.current().billLinks)
        val disk = raw()
        assertFalse("no card digits on disk", disk.contains("4321"))
        assertFalse("no app names on disk", disk.contains("phonepe"))
        settings.resetLearningKeys()
        assertTrue(settings.current().billLinks.isEmpty())
    }

    @Test fun declinedKeysExpireAfter180DaysUntouched() = runBlocking {
        val old = LocalDate.now().minusDays(181).toEpochDay()
        store.edit { it[stringPreferencesKey("e_noticed_declined")] = SecretBox.seal("old@$old\nfresh@${LocalDate.now().toEpochDay()}")!! }
        assertEquals(setOf("fresh"), settings.current().noticedDeclined)
        settings.pruneLearningKeys()
        assertEquals(setOf("fresh"), settings.current().noticedDeclined)
    }

    @Test fun sourceDays_perSenderRowsHoldOnlyAHash() = runBlocking {
        val repo = NotificationRepository(db, settings = { com.riyo.app.data.prefs.RiyoSettings(processingEnabled = true) })
        repo.ingest(RawNotification("k1", "com.whatsapp", "WhatsApp", "Mom", "Call me", sender = "+91 73311 32223", postedAt = now - 60_000L))
        LedgerRepository(db).sync(db.notifications().getSince(0).map { it.toDomain() }, now)
        val rows = db.ledger().sourceDaysSince("2000-01-01")
        val person = rows.first { it.isPerson }
        assertTrue(IdHash.isHashed(person.source))
        assertFalse(person.source.contains("73311"))
    }

    @Test fun retentionTable() = runBlocking {
        val repo = NotificationRepository(db, settings = { settings.current() })
        val today = LocalDate.now()
        db.ledger().insertEvent(LedgerEventEntity(kind = "RIDE", stage = "RIDE_BOOKED", packageName = "p", appName = "A", startedAt = now - 100 * day, updatedAt = now - 91 * day, updates = 1, done = true, memberIds = ""))
        db.ledger().insertEvent(LedgerEventEntity(kind = "RIDE", stage = "RIDE_BOOKED", packageName = "p", appName = "A", startedAt = now - 10 * day, updatedAt = now - 10 * day, updates = 1, done = true, memberIds = ""))
        db.ledger().upsertSourceDays(listOf(
            SourceDayEntity(today.minusDays(95).toString(), "a:p", "p", "A", "A", false, 1, 0, now),
            SourceDayEntity(today.minusDays(20).toString(), "a:p", "p", "A", "A", false, 1, 0, now),
            SourceDayEntity(today.minusDays(8).toString(), IdHash.of("s:p:mom"), "p", "A", "Mom", true, 1, 0, now),     // older than 7-day content retention
            SourceDayEntity(today.minusDays(2).toString(), IdHash.of("s:p:mom"), "p", "A", "Mom", true, 1, 0, now),
        ))
        db.behavior().upsert(BehaviorEntity("p", "old", "A", updatedAt = now - 181 * day))
        db.behavior().upsert(BehaviorEntity("p", "new", "A", updatedAt = now - day))
        Retention(db, settings, repo).run(now)
        assertEquals(1, db.ledger().eventsSince(0).size)
        val days = db.ledger().sourceDaysSince("2000-01-01")
        assertEquals("per-app: 90 days", 1, days.count { !it.isPerson })
        assertEquals("per-sender: no longer than notification content", 1, days.count { it.isPerson })
        assertNull(db.behavior().get("p", "old")); assertTrue(db.behavior().get("p", "new") != null)
    }

    @Test fun regression19_eraseEverythingTrulyClearsAllRiyoData() = runBlocking {
        val repo = NotificationRepository(db, settings = { settings.current() })
        repo.ingest(RawNotification("k1", "com.whatsapp", "WhatsApp", "Mom", "Call me", sender = "Mom", postedAt = now - 60_000L))
        db.behavior().upsert(BehaviorEntity("p", "x", "A", updatedAt = now))
        settings.setUserName("Riyaz"); settings.setOnboardingDone(true)
        assertTrue(com.riyo.app.data.repository.ProfileRepository(db).save("Riyaz", java.time.LocalDate.of(1990, 3, 12)))
        File(context.filesDir, "pilot").apply { mkdirs() }.resolve("health.log").writeText("1\tapp_start\t\n")
        val report = EraseEverything(context, db, settings, relay = null, deleteDatabaseFiles = { emptyList() }).run()
        assertTrue(report.remaining.joinToString(), report.ok)
        assertEquals(0, db.notifications().getSince(0).size)
        assertTrue(db.behavior().getAll().isEmpty())
        assertNull("your profile is erased (contract v1.9)", db.profile().get())
        val s = settings.current()
        assertEquals("", s.userName); assertFalse("back to first run", s.onboardingDone)
        assertTrue("capture paused until onboarding", s.captureLocked)
        assertEquals("only the capture lock remains", 1, store.data.first().asMap().size)
        assertFalse(File(context.filesDir, "pilot").exists())
        // Nothing is captured until onboarding completes again.
        val after = NotificationRepository(db, settings = { settings.current() })
        assertNull(after.ingest(RawNotification("k2", "com.whatsapp", "WhatsApp", "Mom", "Hi", sender = "Mom", postedAt = now)))
        assertEquals(true, EraseEverything.lastReport(context)?.first?.ok)
    }

    @Test fun migration16To17_addsVisibilityTables_dropsRawPerSenderRows() {
        val name = "v17-migration.db"
        helper.createDatabase(name, 16).use { d ->
            d.execSQL("INSERT INTO source_days (day, source, packageName, appName, label, isPerson, received, mattered, updatedAt) VALUES ('2026-10-01', 's:com.whatsapp:+91 73311 32223', 'com.whatsapp', 'WhatsApp', 'Mom', 1, 3, 1, 5)")
            d.execSQL("INSERT INTO source_days (day, source, packageName, appName, label, isPerson, received, mattered, updatedAt) VALUES ('2026-10-01', 'a:com.whatsapp', 'com.whatsapp', 'WhatsApp', 'WhatsApp', 0, 3, 1, 5)")
        }
        helper.runMigrationsAndValidate(name, 17, true, RiyoDatabase.MIGRATION_16_17).use { d ->
            assertEquals("raw per-sender rows are gone; per-app rows stay", 1, d.count("source_days"))
            assertEquals(0, d.count("blind_periods")); assertEquals(0, d.count("liveness"))
        }
    }
}
