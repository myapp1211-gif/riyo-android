package com.riyo.app.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.MigrationTest.Companion.count
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.repository.toDomain
import com.riyo.app.data.repository.toDomainRules
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.CategorySource
import com.riyo.app.domain.model.RuleOrigin
import com.riyo.app.domain.model.ShadeReaction
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** v3 (0.3.0) → v4 (custom Spaces). Synthetic rows shaped like a real 0.3 install. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CustomSpaceMigrationTest {
    private val dbName = "custom-space-migration.db"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)

    private fun seedV3(db: SupportSQLiteDatabase) {
        fun n(id: Int, pkg: String, category: String, system: String, source: String, state: String = "OPEN",
              feedback: Int = 0, reaction: Int = 0, event: String? = null) {
            db.execSQL(
                """INSERT INTO notifications (id, sbnKey, packageName, appName, title, text, subText, sender,
                   isGroupConversation, androidCategory, appCategoryHint, postedAt, category, categoryConfidence,
                   priorityScore, priorityLevel, scoreReasons, contentHash, recentFromSameApp, isRead, isArchived,
                   isPinned, feedback, removedFromShade, isDemo, eventType, eventTitle, eventAmount, eventDueAt,
                   eventCounterparty, eventAction, eventVersion, shadeReaction, reactedAt, attentionState, stateChangedAt,
                   reasonCodes, systemCategory, categorySource)
                   VALUES (?, ?, ?, ?, 'T', 'X', NULL, NULL, 0, NULL, -1, ?, ?, 0.9, 50, 'NORMAL', 'Category: test', 0, 0, 0, 0,
                   0, ?, ?, 0, ?, NULL, NULL, NULL, NULL, NULL, 2, ?, NULL, ?, NULL, 'MONEY_OUT', ?, ?)""",
                arrayOf<Any?>(id, "k$id", pkg, pkg, 1_000L * id, category, feedback, if (reaction != 0) 1 else 0, event,
                    reaction, state, system, source),
            )
        }
        n(1, "com.snapwork.hdfc", "FINANCE", "FINANCE", "SYSTEM", event = "DEBIT")
        n(2, "naukriApp.appModules.login", "PERSONAL", "WORK", "OVERRIDE")                      // moved by hand in 0.3
        n(3, "in.amazon.mShop.android.shopping", "FINANCE", "SHOPPING", "RULE", state = "HANDLED")
        n(4, "com.instagram.android", "SOCIAL", "SOCIAL", "SYSTEM", state = "DISMISSED", feedback = -1, reaction = 2)
        db.execSQL("INSERT INTO rules (id, scope, action, packageName, sender, category, label, createdAt, targetSpace, origin) VALUES (1, 'APP', 'MOVE_TO_SPACE', 'in.amazon.mShop.android.shopping', NULL, NULL, 'Amazon', 5, 'FINANCE', 'LEARNED')")
        db.execSQL("INSERT INTO rules (id, scope, action, packageName, sender, category, label, createdAt, targetSpace, origin) VALUES (2, 'APP', 'MUTE', 'com.instagram.android', NULL, NULL, 'Instagram', 6, NULL, 'USER')")
        db.execSQL("INSERT INTO behavior (packageName, sender, appName, posted, opened, dismissed, useful, notUseful, updatedAt, handled) VALUES ('com.instagram.android', '', 'Instagram', 40, 2, 20, 0, 3, 7, 1)")
        db.execSQL("INSERT INTO corrections (packageName, sender, toSpace, appName, count, declined, updatedAt) VALUES ('naukriApp.appModules.login', '', 'PERSONAL', 'Naukri', 2, 0, 9)")
        db.execSQL("INSERT INTO daily_stats (day, captured, ignoredByPolicy, filteredAtSource, grouped) VALUES ('2026-09-30', 4, 0, 3, 1)")
    }

    @Test fun v3ToV4KeepsEverythingAndRemembersManualMoves() {
        helper.createDatabase(dbName, 3).use { seedV3(it) }
        helper.runMigrationsAndValidate(dbName, 4, true, RiyoDatabase.MIGRATION_3_4).use { db ->
            assertEquals(4, db.count("notifications"))
            assertEquals(2, db.count("rules"))
            assertEquals(1, db.count("behavior"))
            assertEquals(1, db.count("corrections"))
            assertEquals(1, db.count("daily_stats"))
            assertEquals(0, db.count("spaces"))                                 // no custom Spaces until the user makes one
            // Only the 0.3 manual move becomes a remembered per-item choice.
            db.query("SELECT id, overrideSpace FROM notifications ORDER BY id").use { c ->
                val overrides = buildMap { while (c.moveToNext()) put(c.getInt(0), c.getString(1)) }
                assertEquals(mapOf(1 to null, 2 to "PERSONAL", 3 to null, 4 to null), overrides)
            }
        }
    }

    @Test fun appReadsAMigratedV3DatabaseWithDefaultSpacesIntact() = runBlocking {
        helper.createDatabase(dbName, 3).use { seedV3(it) }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val room = Room.databaseBuilder(context, RiyoDatabase::class.java, dbName)
            .addMigrations(*RiyoDatabase.ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            val rows = room.notifications().getSince(0).map { it.toDomain() }.associateBy { it.id }
            assertEquals(Category.FINANCE, rows.getValue(1).category)
            assertNull(rows.getValue(1).customSpaceId)
            assertEquals(Category.PERSONAL.name, rows.getValue(2).spaceId)
            assertEquals(Category.WORK, rows.getValue(2).systemCategory)
            assertEquals(CategorySource.OVERRIDE, rows.getValue(2).categorySource)
            assertEquals(AttentionState.HANDLED, rows.getValue(3).state)
            assertEquals(AttentionState.DISMISSED, rows.getValue(4).state)
            assertEquals(ShadeReaction.DISMISSED, rows.getValue(4).reaction)
            val rules = room.rules().getAll().toDomainRules().associateBy { it.id }
            assertEquals(Category.FINANCE, rules.getValue(1).targetSpace)
            assertEquals(RuleOrigin.LEARNED, rules.getValue(1).origin)
            assertNull(rules.getValue(1).customSpaceId)
            assertEquals(1, room.behavior().get("com.instagram.android", "")?.handled)
            assertEquals(2, room.corrections().get("naukriApp.appModules.login", "", "PERSONAL")?.count)
        } finally {
            room.close()
        }
    }

    @Test fun fullChainFromV2StillWorks() {
        helper.createDatabase(dbName, 2).use { MigrationTest.seedV2(it) }
        helper.runMigrationsAndValidate(dbName, 4, true, RiyoDatabase.MIGRATION_2_3, RiyoDatabase.MIGRATION_3_4).use { db ->
            assertEquals(4, db.count("notifications"))
            assertEquals(2, db.count("rules"))
            assertEquals(2, db.count("behavior"))
        }
    }
}
