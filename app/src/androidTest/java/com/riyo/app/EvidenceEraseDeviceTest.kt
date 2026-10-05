package com.riyo.app

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.EvidenceTriggers
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.EvidenceRepository
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.service.EraseEverything
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.ZoneId

/**
 * Phase 2A exit: Erase Everything leaves no Phase 2 row, on the REAL SQLCipher library (the JVM test covers plain
 * SQLite). Erase is run twice to show it is safe to resume. Synthetic data only.
 *
 * Works only on its own files ([NAME], [PREFS]); never the app's `riyo.db`, key or settings. Runs under
 * [StorageTestRunner], so the app's own startup never runs. EMULATOR ONLY: `connectedDebugAndroidTest` uninstalls the
 * app afterwards, which deletes its data.
 */
@RunWith(AndroidJUnit4::class)
class EvidenceEraseDeviceTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val tables = listOf("evidence_items", "coverage_intervals", "coverage_transitions", "evidence_links", "evidence_outbox", "consent_registry")
    private fun files() = listOf("", "-wal", "-shm", "-journal").map { File(context.getDatabasePath(NAME).path + it) } + File(context.filesDir, PREFS)

    @Before fun clean() {
        check(NAME != RiyoDatabase.NAME) { "this test must never touch the app's own database" }
        files().forEach { it.delete() }
    }
    @After fun tidy() = clean()

    @Test fun eraseEverything_onEncryptedStorage_leavesNoPhase2Rows_andCanBeRunAgain() = runBlocking {
        System.loadLibrary("sqlcipher")
        val db = Room.databaseBuilder(context, RiyoDatabase::class.java, NAME)
            .openHelperFactory(net.zetetic.database.sqlcipher.SupportOpenHelperFactory("synthetic-test-key".toByteArray()))
            .addMigrations(*RiyoDatabase.ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            EvidenceTriggers.install(db.openHelper.writableDatabase)
            val now = System.currentTimeMillis()
            val notifications = NotificationRepository(db, settings = { RiyoSettings(processingEnabled = true) })
            repeat(3) { i -> notifications.ingest(RawNotification("k$i", "com.synthetic.app", "Synthetic", "T$i", "synthetic", sender = "S$i", postedAt = now - (90 + i) * 60_000L)) }
            val layer = EvidenceRepository(db, retentionDays = { 7 }, dioPermitted = { true }, fioPermitted = { true }, zone = { ZoneId.of("Asia/Kolkata") })
            val store = PreferenceDataStoreFactory.create { File(context.filesDir, PREFS) }
            val settings = SettingsRepository(context, store)
            // 2B-lite: a Moment with your own title and labels (synthetic), so Erase is shown to remove them too.
            val lio = com.riyo.app.data.repository.LioRepository(db, settings, { emptyList() }, { _, _ -> emptyList() })
            val moment = lio.log(com.riyo.app.domain.lio.MomentMeaning.JOY, "synthetic words", now = now - 3_600_000L)
            lio.setTitle(moment, "Synthetic title")
            lio.setLabel(moment, com.riyo.app.domain.lio.LabelKind.PLACE, "Synthetic place", now)
            // 2C-1: a Mirror note (user content) and a switched-off template, so Erase is shown to remove Mirror data too.
            val mirror = com.riyo.app.data.repository.MirrorRepository(db, layer)
            mirror.setNote(java.time.LocalDate.of(2026, 9, 28), "Synthetic note", now)
            db.mirror().switchOff(com.riyo.app.data.local.MirrorTemplateOffEntity("C1", now))
            layer.reconcile(now); layer.processDue(now)
            assertTrue("the layer holds rows before Erase", count(db, "evidence_items") > 0 && count(db, "consent_registry") > 0)
            assertTrue("Moments and labels exist before Erase", count(db, "lio_memories") == 1 && count(db, "user_labels") == 1 && count(db, "moment_labels") == 1 && count(db, "mirror_notes") == 1 && count(db, "mirror_template_off") == 1)

            val erase = EraseEverything(context, db, settings, relay = null, deleteDatabaseFiles = { emptyList() })
            assertTrue(erase.run().ok)
            assertTrue("resumable: a second run also succeeds", erase.run().ok)
            (tables + listOf("notifications", "lio_memories", "user_labels", "moment_labels", "mirror_weeks", "mirror_statements", "mirror_not_true", "mirror_template_off", "mirror_notes")).forEach { assertEquals("$it after Erase", 0, count(db, it)) }
        } finally {
            db.close()
        }
    }

    private fun count(db: RiyoDatabase, table: String) =
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table").use { it.moveToFirst(); it.getInt(0) }

    private companion object {
        const val NAME = "evidence-erase-device-test.db"
        const val PREFS = "evidence-erase-device-test.preferences_pb"
    }
}
