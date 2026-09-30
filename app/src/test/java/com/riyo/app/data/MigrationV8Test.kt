package com.riyo.app.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.MigrationTest.Companion.count
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.UsageAppDayEntity
import com.riyo.app.data.local.UsageDayEntity
import com.riyo.app.data.local.UsageSessionEntity
import com.riyo.app.data.repository.toDomain
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** v7 (0.8) → v8 (Phase 3A): three new tables; every Phase 2 row survives untouched. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationV8Test {
    private val dbName = "v8-migration.db"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)

    private fun seedV7() {
        helper.createDatabase(dbName, 4).use { ModeMigrationTest.seedV4(it) }
        helper.runMigrationsAndValidate(dbName, 5, true, RiyoDatabase.MIGRATION_4_5).close()
        helper.runMigrationsAndValidate(dbName, 6, true, RiyoDatabase.MIGRATION_5_6).close()
        helper.runMigrationsAndValidate(dbName, 7, true, RiyoDatabase.MIGRATION_6_7).use { db ->
            db.execSQL("UPDATE notifications SET expectedLabel = 'NOW' WHERE id = 1")
            db.execSQL("INSERT INTO reminders (notificationId, threadKey, remindAt, createdAt, kind, cancelled) VALUES (1, NULL, 999, 1, 'REMIND', 0)")
            db.execSQL("INSERT INTO rule_log (at, change, ruleId, scope, action, packageName, sender, category, label, targetSpace, origin, undone) VALUES (5, 'ADDED', 2, 'APP', 'MUTE', 'com.instagram.android', NULL, NULL, 'Instagram', NULL, 'USER', 0)")
        }
    }

    @Test fun v7ToV8KeepsEverything() {
        seedV7()
        helper.runMigrationsAndValidate(dbName, 8, true, RiyoDatabase.MIGRATION_7_8).use { db ->
            assertEquals(5, db.count("notifications"))
            assertEquals(2, db.count("rules"))
            assertEquals(1, db.count("reminders"))
            assertEquals(1, db.count("rule_log"))
            assertEquals(0, db.count("usage_sessions"))
            assertEquals(0, db.count("usage_days"))
            assertEquals(0, db.count("usage_app_days"))
        }
    }

    @Test fun appReadsAMigratedV7Database() = runBlocking {
        seedV7()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val room = Room.databaseBuilder(context, RiyoDatabase::class.java, dbName)
            .addMigrations(*RiyoDatabase.ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            val rows = room.notifications().getSince(0).map { it.toDomain() }.associateBy { it.id }
            assertEquals((1L..5L).toSet(), rows.keys)
            assertEquals("NOW", rows.getValue(1).expectedLabel?.name)
            assertEquals(1, room.reminders().getActive().size)
            assertTrue(room.usage().getDays().isEmpty())
        } finally {
            room.close()
        }
    }

    @Test fun fullChainFromV2ReachesV8() {
        helper.createDatabase(dbName, 2).use { MigrationTest.seedV2(it) }
        helper.runMigrationsAndValidate(
            dbName, 8, true, RiyoDatabase.MIGRATION_2_3, RiyoDatabase.MIGRATION_3_4, RiyoDatabase.MIGRATION_4_5,
            RiyoDatabase.MIGRATION_5_6, RiyoDatabase.MIGRATION_6_7, RiyoDatabase.MIGRATION_7_8,
        ).use { db -> assertEquals(4, db.count("notifications")) }
    }

    @Test fun behaviourTablesHoldNoContent() {
        // Package names, times and counts only: no title, text, sender, class or URL fields.
        val banned = setOf("title", "text", "sender", "className", "content", "url", "body")
        listOf(UsageSessionEntity::class.java, UsageDayEntity::class.java, UsageAppDayEntity::class.java).forEach { c ->
            c.declaredFields.map { it.name.lowercase() }.forEach { f -> assertFalse("${c.simpleName}.$f", banned.any { f == it.lowercase() }) }
        }
    }
}
