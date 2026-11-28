package com.riyo.app.lio.stage1a

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.IdentityTriggers
import com.riyo.app.data.local.LIO_STAGE1A_FROM
import com.riyo.app.data.local.LIO_STAGE1A_TO
import com.riyo.app.data.local.RIO_CIRCLES_FROM
import com.riyo.app.data.local.RIO_CIRCLES_TO
import com.riyo.app.data.local.RIO_LABELS_TO
import com.riyo.app.data.local.RIYO_DB_VERSION
import com.riyo.app.data.local.RiyoDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Signed Lio Stage 1A R7, section 3.4 (N01): the v31 to v32 migration adds exactly the four Stage 1A tables, `CREATE TABLE IF
 * NOT EXISTS` only, and touches no existing row: Moments, labels, Moment-person links and B labels rows are kept as they are.
 * Every number comes from the constants. Framework SQLite under Robolectric; the real SQLCipher migration is not run here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LioStage1AMigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)
    private val four = setOf("memory_star", "book_exclusion", "collection", "collection_member")
    private val uid = "22222222-2222-4222-8222-222222222222"

    private fun tables(d: androidx.sqlite.db.SupportSQLiteDatabase) =
        d.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT IN ('room_master_table', 'android_metadata') ORDER BY name")
            .use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() }
    private fun rows(d: androidx.sqlite.db.SupportSQLiteDatabase, t: String): List<String> = d.query("SELECT * FROM `$t`").use { c ->
        generateSequence { if (c.moveToNext()) (0 until c.columnCount).joinToString("|") { runCatching { c.getString(it) }.getOrNull().toString() } else null }.toList().sorted()
    }

    private fun seed(d: androidx.sqlite.db.SupportSQLiteDatabase) {
        d.execSQL("INSERT INTO lio_memories (id, start, `end`, placeKey, placeLabel, experienceType, category, valueTags, rating, repeatIntent, notes, evidenceSummary, " +
            "confirmationSource, phoneActiveMin, unlocks, createdAt, updatedAt, meaning, title, occurredOffsetMinutes, timeSource, uid) VALUES (5, 1000, 1000, NULL, NULL, 'OTHER', NULL, '', " +
            "NULL, NULL, 'synthetic words', '', 'MANUAL', NULL, NULL, 1000, 1000, 'JOY', 'Synthetic title', 330, 'RECORDED_NOW', '$uid')")
        d.execSQL("INSERT INTO user_labels (id, kind, text, textKey, createdAt, lastUsedAt, uid) VALUES (3, 'PLACE', 'Home', 'home', 1, 1, '33333333-3333-4333-8333-333333333333')")
        d.execSQL("INSERT INTO moment_labels (memoryId, kind, labelId) VALUES (5, 'PLACE', 3)")
        d.execSQL("INSERT INTO people (id, name, label, note, source, privacy, createdAt, updatedAt, uid) VALUES (7, 'Amma', NULL, NULL, 'USER', 'NORMAL', 1, 2, '44444444-4444-4444-8444-444444444444')")
        d.execSQL("INSERT INTO moment_people (memoryId, personUid) VALUES (5, '44444444-4444-4444-8444-444444444444')")
        d.execSQL("INSERT INTO relationship_context (personUid, label, contextNote, season, seasonSetAt, suggestions, pausedUntilDay, updatedAt, label2, label3) " +
            "VALUES ('44444444-4444-4444-8444-444444444444', 'Mom', 'Calls on Sundays', 'CLOSE', 5, 'PAUSED', '2026-12-01', 5, 'Mentor', 'Friend')")
    }

    @Test fun migrationFromBaseAddsOnlyTheStage1ATables() {
        // The constants: B labels ends at 31, Lio Stage 1A is the one step from 31 to the database version 32.
        // Restated at equal strength in the circles build (circles phase 0 R4 section 5, under the owner's standing build delegation (Master's pin P-13); v33 adds a migration): Lio Stage 1A still ends at the literal 32, and the next step
        // (circles) starts there. The first two assertions are unchanged. (P-13)
        assertEquals(31, RIO_LABELS_TO); assertEquals(RIO_LABELS_TO, LIO_STAGE1A_FROM); assertEquals(32, LIO_STAGE1A_TO); assertEquals(LIO_STAGE1A_TO, RIO_CIRCLES_FROM)
        assertEquals(LIO_STAGE1A_FROM, RiyoDatabase.MIGRATION_LIO_STAGE1A.startVersion); assertEquals(LIO_STAGE1A_TO, RiyoDatabase.MIGRATION_LIO_STAGE1A.endVersion)
        // Restated at equal strength in the circles build (circles phase 0 R4 section 5, under the owner's standing build delegation (Master's pin P-14); v33 adds a migration). (P-14)
        assertTrue(RiyoDatabase.ALL_MIGRATIONS[RiyoDatabase.ALL_MIGRATIONS.size - 2] === RiyoDatabase.MIGRATION_LIO_STAGE1A)
        assertTrue(RiyoDatabase.ALL_MIGRATIONS.last() === RiyoDatabase.MIGRATION_RIO_CIRCLES)
        var before: List<String> = emptyList(); val content = HashMap<String, List<String>>()
        helper.createDatabase("s1a", LIO_STAGE1A_FROM).use { d -> seed(d); before = tables(d); before.forEach { content[it] = rows(d, it) } }
        helper.runMigrationsAndValidate("s1a", LIO_STAGE1A_TO, true, RiyoDatabase.MIGRATION_LIO_STAGE1A).use { d ->
            assertEquals("exactly four tables added, none dropped", (before + four).sorted(), tables(d))
            before.forEach { assertEquals("$it: every row exactly as it was", content[it], rows(d, it)) }
            four.forEach { assertEquals("$it starts empty", emptyList<String>(), rows(d, it)) }
            d.query("SELECT title, notes, uid FROM lio_memories WHERE id = 5").use { c ->
                assertTrue(c.moveToFirst()); assertEquals("Synthetic title", c.getString(0)); assertEquals("synthetic words", c.getString(1)); assertEquals(uid, c.getString(2))
            }
        }
    }

    @Test fun aV31DatabaseOpensWithAllMigrations_andCollectionGetsItsIdentityTriggers() {
        helper.createDatabase("s1a-open", LIO_STAGE1A_FROM).use { seed(it) }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val room = Room.databaseBuilder(context, RiyoDatabase::class.java, "s1a-open").addMigrations(*RiyoDatabase.ALL_MIGRATIONS)
            .addCallback(RiyoDatabase.OPEN_CALLBACK).allowMainThreadQueries().build()
        try {
            val w = room.openHelper.writableDatabase
            w.execSQL("INSERT INTO `collection` (name, position, createdAt) VALUES ('Synthetic', 0, 1)")
            val given = w.query("SELECT uid FROM `collection`").use { it.moveToFirst(); it.getString(0) }
            assertTrue("a blank uid is filled on insert (M1, LATER)", given.matches(Regex("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")))
            w.execSQL("UPDATE `collection` SET uid = 'changed', name = 'Renamed'")
            w.query("SELECT uid, name FROM `collection`").use { it.moveToFirst(); assertEquals("the uid never changes", given, it.getString(0)); assertEquals("Renamed", it.getString(1)) }
            assertEquals(1, w.query("SELECT COUNT(*) FROM lio_memories").use { it.moveToFirst(); it.getInt(0) })
        } finally { room.close() }
        assertTrue("collection is in LATER", "collection" in IdentityTriggers.LATER)
        assertEquals("TABLES never changes", listOf("lio_memories", "user_labels", "people", "life_moments", "behaviour_goals", "behaviour_experiments", "rules", "reminders"), IdentityTriggers.TABLES)
    }

    @Test fun exportedSchema32_differsFrom31OnlyByTheFourTables() {
        val dir = listOf(File("schemas"), File("app/schemas")).first { it.isDirectory }.resolve("com.riyo.app.data.local.RiyoDatabase")
        fun entities(n: Int): Map<String, String> {
            val text = dir.resolve("$n.json").readText()
            assertTrue("$n.json is version $n", Regex("\"version\":\\s*$n,").containsMatchIn(text))
            return Regex("\"tableName\": \"([^\"]+)\",\\s*\"createSql\": \"([^\"]*)\"").findAll(text).associate { it.groupValues[1] to it.groupValues[2] }
        }
        val v31 = entities(LIO_STAGE1A_FROM); val v32 = entities(LIO_STAGE1A_TO)
        assertEquals(v31.keys + four, v32.keys)
        assertEquals("every other table identical", v31, v32 - four)
        assertEquals("CREATE TABLE IF NOT EXISTS `\${TABLE_NAME}` (`memoryUid` TEXT NOT NULL, PRIMARY KEY(`memoryUid`))", v32["memory_star"])
        assertEquals("CREATE TABLE IF NOT EXISTS `\${TABLE_NAME}` (`bookKey` TEXT NOT NULL, `memoryUid` TEXT NOT NULL, PRIMARY KEY(`bookKey`, `memoryUid`))", v32["book_exclusion"])
        assertEquals("CREATE TABLE IF NOT EXISTS `\${TABLE_NAME}` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `uid` TEXT NOT NULL DEFAULT '', `name` TEXT NOT NULL, " +
            "`position` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)", v32["collection"])
        assertEquals("CREATE TABLE IF NOT EXISTS `\${TABLE_NAME}` (`collectionId` INTEGER NOT NULL, `memoryUid` TEXT NOT NULL, PRIMARY KEY(`collectionId`, `memoryUid`))", v32["collection_member"])
        val text = dir.resolve("32.json").readText()
        assertTrue("the one unique index uid needs", text.contains("CREATE UNIQUE INDEX IF NOT EXISTS `index_collection_uid` ON `\${TABLE_NAME}` (`uid`)"))
        assertNotEquals("the identity hash moved", Regex("\"identityHash\": \"([^\"]+)\"").find(dir.resolve("31.json").readText())!!.groupValues[1],
            Regex("\"identityHash\": \"([^\"]+)\"").find(text)!!.groupValues[1])
        // Restated at equal strength in the circles build (circles phase 0 R4 section 5, under the owner's standing build delegation (Master's pin P-15); v33 adds a migration): v33 is circles' own (its content is checked by
        // RioCirclesMigrationTest T-M3); nothing after v33. (P-15)
        assertTrue("v33 is circles' own", dir.resolve("${LIO_STAGE1A_TO + 1}.json").exists())
        assertFalse("no schema after v33", dir.resolve("${RIO_CIRCLES_TO + 1}.json").exists())
    }
}
