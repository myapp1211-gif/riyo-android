package com.riyo.app.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.MigrationTest.Companion.count
import com.riyo.app.data.ModeMigrationTest.Companion.deals
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.repository.toDomain
import com.riyo.app.data.repository.toDomainRules
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.CategorySource
import com.riyo.app.domain.model.RuleOrigin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** v5 (0.5, modes) → v6 (2C V2): one additive column; every row, rule, state and learning survives. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationV6Test {
    private val dbName = "v6-migration.db"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)

    /** A v5 database: the v4 install, upgraded, plus a mode-held item, a sender rule and sender learning. */
    private fun seedV5() {
        helper.createDatabase(dbName, 4).use { ModeMigrationTest.seedV4(it) }
        helper.runMigrationsAndValidate(dbName, 5, true, RiyoDatabase.MIGRATION_4_5).use { db: SupportSQLiteDatabase ->
            db.execSQL("UPDATE notifications SET modeAtArrival = 'FOCUS', heldByMode = 1 WHERE id = 4")
            db.execSQL("INSERT INTO rules (id, scope, action, packageName, sender, category, label, createdAt, targetSpace, origin) VALUES (3, 'SENDER', 'PRIORITIZE', 'com.whatsapp', 'Amma', NULL, 'Amma (WhatsApp)', 7, NULL, 'USER')")
            db.execSQL("INSERT INTO behavior (packageName, sender, appName, posted, opened, dismissed, useful, notUseful, updatedAt, handled) VALUES ('com.whatsapp', 'Amma', 'WhatsApp', 12, 8, 0, 2, 0, 9, 3)")
            db.execSQL("UPDATE daily_stats SET modeChanges = 2, quietedByMode = 1")
        }
    }

    @Test fun v5ToV6KeepsEverything() {
        seedV5()
        helper.runMigrationsAndValidate(dbName, 6, true, RiyoDatabase.MIGRATION_5_6).use { db ->
            assertEquals(5, db.count("notifications"))
            assertEquals(3, db.count("rules"))
            assertEquals(2, db.count("behavior"))
            assertEquals(1, db.count("corrections"))
            assertEquals(1, db.count("spaces"))
            assertEquals(1, db.count("daily_stats"))
            db.query("SELECT COUNT(*) FROM behavior WHERE suggestion = 0").use { c -> c.moveToFirst(); assertEquals(2, c.getInt(0)) }
            db.query("SELECT modeChanges, quietedByMode FROM daily_stats").use { c -> c.moveToFirst(); assertEquals(2, c.getInt(0)); assertEquals(1, c.getInt(1)) }
        }
    }

    @Test fun appReadsAMigratedV5Database() = runBlocking {
        seedV5()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val room = Room.databaseBuilder(context, RiyoDatabase::class.java, dbName)
            .addMigrations(*RiyoDatabase.ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            val rows = room.notifications().getSince(0).map { it.toDomain() }.associateBy { it.id }
            assertEquals((1L..5L).toSet(), rows.keys)                                    // IDs preserved
            assertEquals(deals, rows.getValue(3).spaceId)
            assertEquals(CategorySource.OVERRIDE, rows.getValue(3).categorySource)
            assertEquals(AttentionState.DISMISSED, rows.getValue(4).state)
            assertEquals(AttentionMode.FOCUS, rows.getValue(4).modeAtArrival)
            assertTrue(rows.getValue(4).heldByMode)
            assertEquals(AttentionState.HANDLED, rows.getValue(5).state)
            val rules = room.rules().getAll().toDomainRules().associateBy { it.id }
            assertEquals(deals, rules.getValue(1).customSpaceId)
            assertEquals("Amma", rules.getValue(3).sender)
            assertEquals(RuleOrigin.USER, rules.getValue(3).origin)
            assertEquals(3, room.behavior().get("com.whatsapp", "Amma")?.handled)
            assertEquals(0, room.behavior().get("com.whatsapp", "Amma")?.suggestion)
            assertEquals(2, room.corrections().get("naukriApp.appModules.login", "", deals)?.count)
        } finally {
            room.close()
        }
    }

    @Test fun fullChainFromV2ReachesV6() {
        helper.createDatabase(dbName, 2).use { MigrationTest.seedV2(it) }
        helper.runMigrationsAndValidate(
            dbName, 6, true, RiyoDatabase.MIGRATION_2_3, RiyoDatabase.MIGRATION_3_4, RiyoDatabase.MIGRATION_4_5, RiyoDatabase.MIGRATION_5_6,
        ).use { db ->
            assertEquals(4, db.count("notifications"))
            assertEquals(2, db.count("rules"))
            assertEquals(2, db.count("behavior"))
        }
    }
}
