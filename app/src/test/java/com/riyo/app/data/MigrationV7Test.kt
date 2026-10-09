package com.riyo.app.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.MigrationTest.Companion.count
import com.riyo.app.data.ModeMigrationTest.Companion.deals
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.repository.toDomain
import com.riyo.app.data.repository.toDomainRules
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.AttentionState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** v6 (0.7) → v7 (pre-Phase-3): two new tables and one nullable column; everything else untouched. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationV7Test {
    private val dbName = "v7-migration.db"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)

    /** A v6 database: the v4 install upgraded through v5 and v6, plus a conversation rule and an answered suggestion. */
    private fun seedV6() {
        helper.createDatabase(dbName, 4).use { ModeMigrationTest.seedV4(it) }
        helper.runMigrationsAndValidate(dbName, 5, true, RiyoDatabase.MIGRATION_4_5).close()
        helper.runMigrationsAndValidate(dbName, 6, true, RiyoDatabase.MIGRATION_5_6).use { db ->
            db.execSQL("UPDATE notifications SET modeAtArrival = 'WORK', heldByMode = 1 WHERE id = 4")
            db.execSQL("INSERT INTO rules (id, scope, action, packageName, sender, category, label, createdAt, targetSpace, origin) VALUES (3, 'CONVERSATION', 'PRIORITIZE', 'com.whatsapp', 'Sales Team', NULL, 'Sales Team (WhatsApp)', 7, NULL, 'LEARNED')")
            db.execSQL("INSERT INTO behavior (packageName, sender, appName, posted, opened, dismissed, useful, notUseful, updatedAt, handled, suggestion) VALUES ('com.whatsapp', 'conv:Sales Team', 'WhatsApp', 9, 3, 0, 1, 0, 9, 3, 1)")
        }
    }

    @Test fun v6ToV7KeepsEverything() {
        seedV6()
        helper.runMigrationsAndValidate(dbName, 7, true, RiyoDatabase.MIGRATION_6_7).use { db ->
            assertEquals(5, db.count("notifications"))
            assertEquals(3, db.count("rules"))
            assertEquals(2, db.count("behavior"))
            assertEquals(1, db.count("corrections"))
            assertEquals(1, db.count("spaces"))
            assertEquals(1, db.count("daily_stats"))
            assertEquals(0, db.count("reminders"))
            assertEquals(0, db.count("rule_log"))
            db.query("SELECT COUNT(*) FROM notifications WHERE expectedLabel IS NULL").use { c -> c.moveToFirst(); assertEquals(5, c.getInt(0)) }
        }
    }

    @Test fun appReadsAMigratedV6Database() = runBlocking {
        seedV6()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val room = Room.databaseBuilder(context, RiyoDatabase::class.java, dbName)
            .addMigrations(*RiyoDatabase.ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            val rows = room.notifications().getSince(0).map { it.toDomain() }.associateBy { it.id }
            assertEquals((1L..5L).toSet(), rows.keys)
            assertEquals(deals, rows.getValue(3).spaceId)
            assertTrue(rows.getValue(3).isPinned)
            assertEquals(AttentionState.DISMISSED, rows.getValue(4).state)
            assertEquals(AttentionMode.WORK, rows.getValue(4).modeAtArrival)
            assertEquals(AttentionState.HANDLED, rows.getValue(5).state)
            rows.values.forEach { assertNull(it.expectedLabel) }
            assertEquals("Sales Team", room.rules().getAll().toDomainRules().single { it.id == 3L }.conversation)
            assertEquals(1, room.behavior().get("com.whatsapp", "conv:Sales Team")?.suggestion)
            assertTrue(room.reminders().observeActive().first().isEmpty())
        } finally {
            room.close()
        }
    }

    @Test fun fullChainFromV2ReachesV7() {
        helper.createDatabase(dbName, 2).use { MigrationTest.seedV2(it) }
        helper.runMigrationsAndValidate(
            dbName, 7, true, RiyoDatabase.MIGRATION_2_3, RiyoDatabase.MIGRATION_3_4, RiyoDatabase.MIGRATION_4_5,
            RiyoDatabase.MIGRATION_5_6, RiyoDatabase.MIGRATION_6_7,
        ).use { db ->
            assertEquals(4, db.count("notifications"))
            assertEquals(2, db.count("rules"))
            assertEquals(2, db.count("behavior"))
        }
    }
}
