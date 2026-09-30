package com.riyo.app.data

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.RiyoDatabase
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Room migrations against the exported schemas in app/schemas, on the JVM (Robolectric).
 * Rows are synthetic; no real notification content is ever used here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationTest {
    private val dbName = "migration-test.db"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)

    @Test fun v2SchemaHoldsV02Data() {
        helper.createDatabase(dbName, 2).use { db ->
            seedV2(db)
            assertEquals(4, db.count("notifications"))
            assertEquals(2, db.count("rules"))
            assertEquals(2, db.count("behavior"))
        }
    }

    companion object {
        /** A v0.2 database as a real user would have it: handled, dismissed, pinned, events, reactions, rules, learning. */
        fun seedV2(db: SupportSQLiteDatabase) {
            fun n(id: Int, pkg: String, title: String, text: String, category: String, level: String, score: Int,
                  archived: Int = 0, pinned: Int = 0, feedback: Int = 0, event: String? = null, amount: Double? = null,
                  dueAt: Long? = null, reaction: Int = 0) {
                db.execSQL(
                    """INSERT INTO notifications (id, sbnKey, packageName, appName, title, text, subText, sender,
                       isGroupConversation, androidCategory, appCategoryHint, postedAt, category, categoryConfidence,
                       priorityScore, priorityLevel, scoreReasons, contentHash, recentFromSameApp, isRead, isArchived,
                       isPinned, feedback, removedFromShade, isDemo, eventType, eventTitle, eventAmount, eventDueAt,
                       eventCounterparty, eventAction, eventVersion, shadeReaction, reactedAt)
                       VALUES (?, ?, ?, ?, ?, ?, NULL, NULL, 0, NULL, -1, ?, ?, 0.9, ?, ?, 'Category: test', 0, 0, 0, ?, ?, ?,
                       ?, 0, ?, ?, ?, ?, NULL, NULL, 1, ?, ?)""",
                    arrayOf<Any?>(id, "k$id", pkg, pkg, title, text, 1_000L * id, category, score, level, archived, pinned,
                        feedback, if (reaction != 0) 1 else 0, event, event?.let { "$it title" }, amount, dueAt, reaction,
                        if (reaction != 0) 2_000L * id else null),
                )
            }
            n(1, "com.snapwork.hdfc", "HDFC Bank", "Card payment of Rs 12,480 due tomorrow", "FINANCE", "IMPORTANT", 70,
                event = "CARD_DUE", amount = 12480.0, dueAt = 99_000L)
            n(2, "com.bank", "Bank", "Rs 500 debited", "FINANCE", "IMPORTANT", 68, archived = 1, event = "DEBIT", amount = 500.0)
            n(3, "com.instagram.android", "Instagram", "x liked your photo", "SOCIAL", "NOISE", 8, archived = 1, feedback = -1,
                reaction = 2)
            n(4, "naukriApp.appModules.login", "Naukri", "New jobs for you", "WORK", "LOW", 35, pinned = 1, feedback = -1)

            db.execSQL("INSERT INTO rules (id, scope, action, packageName, sender, category, label, createdAt) VALUES (1, 'APP', 'MUTE', 'com.instagram.android', NULL, NULL, 'Instagram', 5)")
            db.execSQL("INSERT INTO rules (id, scope, action, packageName, sender, category, label, createdAt) VALUES (2, 'SENDER', 'PRIORITIZE', 'com.whatsapp', 'Amma', NULL, 'Amma', 6)")
            db.execSQL("INSERT INTO behavior (packageName, sender, appName, posted, opened, dismissed, useful, notUseful, updatedAt) VALUES ('com.instagram.android', '', 'Instagram', 40, 2, 20, 0, 3, 7)")
            db.execSQL("INSERT INTO behavior (packageName, sender, appName, posted, opened, dismissed, useful, notUseful, updatedAt) VALUES ('com.whatsapp', 'Amma', 'WhatsApp', 10, 9, 0, 2, 0, 8)")
        }

        fun SupportSQLiteDatabase.count(table: String): Int =
            query("SELECT COUNT(*) FROM $table").use { it.moveToFirst(); it.getInt(0) }
    }
}
