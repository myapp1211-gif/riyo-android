package com.riyo.app.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.MigrationTest.Companion.count
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.repository.toDomain
import com.riyo.app.data.repository.toDomainRules
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.CategorySource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** v4 (0.4, custom Spaces) → v5 (attention modes). Additive; synthetic rows shaped like a real 0.4 install. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ModeMigrationTest {
    private val dbName = "mode-migration.db"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)

    companion object {
    const val deals = "custom:0000-deals"

    /** A v4 (0.4) database shaped like a real install: custom Space, rules, learning, states. Synthetic. */
    fun seedV4(db: SupportSQLiteDatabase) {
        fun n(id: Int, pkg: String, category: String, system: String, source: String, state: String = "OPEN",
              override: String? = null, pinned: Int = 0) {
            db.execSQL(
                """INSERT INTO notifications (id, sbnKey, packageName, appName, title, text, subText, sender,
                   isGroupConversation, androidCategory, appCategoryHint, postedAt, category, categoryConfidence,
                   priorityScore, priorityLevel, scoreReasons, contentHash, recentFromSameApp, isRead, isArchived,
                   isPinned, feedback, removedFromShade, isDemo, eventType, eventTitle, eventAmount, eventDueAt,
                   eventCounterparty, eventAction, eventVersion, shadeReaction, reactedAt, attentionState, stateChangedAt,
                   reasonCodes, systemCategory, categorySource, overrideSpace)
                   VALUES (?, ?, ?, ?, 'T', 'X', NULL, NULL, 0, NULL, -1, ?, ?, 0.9, 50, 'NORMAL', 'Category: test', 0, 0, 0, 0,
                   ?, 0, 0, 0, NULL, NULL, NULL, NULL, NULL, NULL, 2, 0, NULL, ?, NULL, 'MONEY_OUT', ?, ?, ?)""",
                arrayOf<Any?>(id, "k$id", pkg, pkg, 1_000L * id, category, pinned, state, system, source, override),
            )
        }
        db.execSQL("INSERT INTO spaces (id, name, icon, accent, sortOrder, enabled, createdAt, updatedAt) VALUES ('$deals', 'Deals', 'tag', 'amber', 0, 1, 1, 1)")
        n(1, "com.snapwork.hdfc", "FINANCE", "FINANCE", "SYSTEM")
        n(2, "in.amazon.mShop.android.shopping", deals, "SHOPPING", "RULE")
        n(3, "naukriApp.appModules.login", deals, "WORK", "OVERRIDE", override = deals, pinned = 1)
        n(4, "com.instagram.android", "SOCIAL", "SOCIAL", "SYSTEM", state = "DISMISSED")
        n(5, "com.google.android.youtube", "ENTERTAINMENT", "ENTERTAINMENT", "SYSTEM", state = "HANDLED")
        db.execSQL("INSERT INTO rules (id, scope, action, packageName, sender, category, label, createdAt, targetSpace, origin) VALUES (1, 'APP', 'MOVE_TO_SPACE', 'in.amazon.mShop.android.shopping', NULL, NULL, 'Amazon', 5, '$deals', 'USER')")
        db.execSQL("INSERT INTO rules (id, scope, action, packageName, sender, category, label, createdAt, targetSpace, origin) VALUES (2, 'APP', 'MUTE', 'com.instagram.android', NULL, NULL, 'Instagram', 6, NULL, 'USER')")
        db.execSQL("INSERT INTO behavior (packageName, sender, appName, posted, opened, dismissed, useful, notUseful, updatedAt, handled) VALUES ('com.instagram.android', '', 'Instagram', 40, 2, 20, 0, 3, 7, 1)")
        db.execSQL("INSERT INTO corrections (packageName, sender, toSpace, appName, count, declined, updatedAt) VALUES ('naukriApp.appModules.login', '', '$deals', 'Naukri', 2, 0, 9)")
        db.execSQL("INSERT INTO daily_stats (day, captured, ignoredByPolicy, filteredAtSource, grouped) VALUES ('2026-09-30', 5, 1, 3, 1)")
    }
    }

    @Test fun v4ToV5KeepsEveryRowAndDefaultsToNormal() {
        helper.createDatabase(dbName, 4).use { seedV4(it) }
        helper.runMigrationsAndValidate(dbName, 5, true, RiyoDatabase.MIGRATION_4_5).use { db ->
            assertEquals(5, db.count("notifications"))
            assertEquals(1, db.count("spaces"))
            assertEquals(2, db.count("rules"))
            assertEquals(1, db.count("behavior"))
            assertEquals(1, db.count("corrections"))
            assertEquals(1, db.count("daily_stats"))
            db.query("SELECT COUNT(*) FROM notifications WHERE modeAtArrival = 'NORMAL' AND heldByMode = 0").use { c ->
                c.moveToFirst(); assertEquals(5, c.getInt(0))
            }
            db.query("SELECT captured, modeChanges, quietedByMode, surfacedDespiteMode, overridesAfterMode FROM daily_stats").use { c ->
                c.moveToFirst()
                assertEquals(listOf(5, 0, 0, 0, 0), (0..4).map { c.getInt(it) })
            }
        }
    }

    @Test fun appReadsAMigratedV4DatabaseWithSpacesRulesAndStatesIntact() = runBlocking {
        helper.createDatabase(dbName, 4).use { seedV4(it) }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val room = Room.databaseBuilder(context, RiyoDatabase::class.java, dbName)
            .addMigrations(*RiyoDatabase.ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            val rows = room.notifications().getSince(0).map { it.toDomain() }.associateBy { it.id }
            rows.values.forEach {
                assertEquals(AttentionMode.NORMAL, it.modeAtArrival)
                assertFalse(it.heldByMode)
            }
            assertEquals(deals, rows.getValue(2).spaceId)
            assertEquals(CategorySource.RULE, rows.getValue(2).categorySource)
            assertEquals(deals, rows.getValue(3).spaceId)
            assertEquals(Category.WORK, rows.getValue(3).systemCategory)
            assertEquals(true, rows.getValue(3).isPinned)
            assertEquals(AttentionState.DISMISSED, rows.getValue(4).state)
            assertEquals(AttentionState.HANDLED, rows.getValue(5).state)
            assertEquals(listOf("Deals"), room.spaces().observeAll().first().map { it.name })
            val rules = room.rules().getAll().toDomainRules().associateBy { it.id }
            assertEquals(deals, rules.getValue(1).customSpaceId)
            assertEquals(2, room.corrections().get("naukriApp.appModules.login", "", deals)?.count)
            assertEquals(1, room.behavior().get("com.instagram.android", "")?.handled)
        } finally {
            room.close()
        }
    }

    @Test fun fullChainFromV2ReachesV5() {
        helper.createDatabase(dbName, 2).use { MigrationTest.seedV2(it) }
        helper.runMigrationsAndValidate(
            dbName, 5, true, RiyoDatabase.MIGRATION_2_3, RiyoDatabase.MIGRATION_3_4, RiyoDatabase.MIGRATION_4_5,
        ).use { db ->
            assertEquals(4, db.count("notifications"))
            assertEquals(2, db.count("rules"))
        }
    }
}
