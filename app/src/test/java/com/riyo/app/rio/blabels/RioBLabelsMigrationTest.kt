package com.riyo.app.rio.blabels

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.LIO_STAGE1A_FROM
import com.riyo.app.data.local.LIO_STAGE1A_TO
import com.riyo.app.data.local.RIO_CIRCLES_FROM
import com.riyo.app.data.local.RIO_CIRCLES_TO
import com.riyo.app.data.local.RIO_LABELS_FROM
import com.riyo.app.data.local.RIO_LABELS_TO
import com.riyo.app.data.local.RIYO_DB_VERSION
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.repository.RelationshipRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Signed RIO Amendment B, labels part: the v31 migration (storage S1 by the owner's G1-Q2; the owner's line "a v31 migration
 * with migration tests"). Additive only: two nullable columns; label 1 word for word; Core's legacy `people.label` untouched
 * (G1-Q6); nothing converted, no table added (clause (8)). Every number comes from the constants, so a merge-order renumber
 * (D-15 a) needs no edit here. Framework SQLite under Robolectric; the real SQLCipher migration is not run here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RioBLabelsMigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)

    private val uid = "11111111-1111-4111-8111-111111111111"
    private fun tables(d: androidx.sqlite.db.SupportSQLiteDatabase) =
        d.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT IN ('room_master_table', 'android_metadata') ORDER BY name")
            .use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() }
    private fun columns(d: androidx.sqlite.db.SupportSQLiteDatabase, t: String) =
        d.query("PRAGMA table_info(`$t`)").use { c -> generateSequence { if (c.moveToNext()) c.getString(1) to (c.getString(2) to c.getInt(3)) else null }.toList() }
    private fun count(d: androidx.sqlite.db.SupportSQLiteDatabase, t: String) = d.query("SELECT COUNT(*) FROM `$t`").use { it.moveToFirst(); it.getLong(0) }

    private fun seed(d: androidx.sqlite.db.SupportSQLiteDatabase) {
        d.execSQL("INSERT INTO people (id, name, label, note, source, privacy, createdAt, updatedAt, uid) VALUES (7, 'Amma', 'Legacy', 'old note', 'USER', 'NORMAL', 1, 2, '$uid')")
        d.execSQL("INSERT INTO relationship_context (personUid, label, contextNote, season, seasonSetAt, suggestions, pausedUntilDay, updatedAt) " +
            "VALUES ('$uid', 'José (as stored)', 'Calls on Sundays', 'CLOSE', 5, 'PAUSED', '2026-12-01', 5)")
        d.execSQL("INSERT INTO daily_stats (day, captured) VALUES ('2026-10-10', 5)")
    }

    @Test fun t32_migration30to31_isAdditive_label1WordForWord_label2And3Null_everyOtherRowKept() {
        // Restated at equal strength in the Lio Stage 1A build (owner's typed Stage 1A pins line, 27 Nov 2026, "because v32 adds a migration"): the B labels step ends where
        // the Lio Stage 1A step begins, and that one ends at the database version. The second assertion is unchanged.
        // Restated at equal strength in the circles build (circles phase 0 R4 section 5, under the owner's standing build delegation (Master's pin P-09); v33 adds a migration): the Lio Stage 1A step ends where circles begins,
        // and circles ends at the database version. The first and third assertions are unchanged. (P-09)
        assertEquals(LIO_STAGE1A_FROM, RIO_LABELS_TO); assertEquals(RIO_CIRCLES_FROM, LIO_STAGE1A_TO); assertEquals(RIYO_DB_VERSION, RIO_CIRCLES_TO)
        assertEquals(RIO_LABELS_FROM + 1, RIO_LABELS_TO)
        assertEquals(RIO_LABELS_FROM, RiyoDatabase.MIGRATION_RIO_LABELS.startVersion); assertEquals(RIO_LABELS_TO, RiyoDatabase.MIGRATION_RIO_LABELS.endVersion)
        // Restated at equal strength in the Lio Stage 1A build (owner's typed Stage 1A pins line, 27 Nov 2026, "because v32 adds a migration").
        // Restated at equal strength in the circles build (circles phase 0 R4 section 5, under the owner's standing build delegation (Master's pins P-10 and P-11); v33 adds a migration). (P-10, P-11)
        assertTrue("the step before Lio Stage 1A", RiyoDatabase.ALL_MIGRATIONS[RiyoDatabase.ALL_MIGRATIONS.size - 3] === RiyoDatabase.MIGRATION_RIO_LABELS)
        assertTrue("then Lio Stage 1A", RiyoDatabase.ALL_MIGRATIONS[RiyoDatabase.ALL_MIGRATIONS.size - 2] === RiyoDatabase.MIGRATION_LIO_STAGE1A)
        assertTrue("then circles, last", RiyoDatabase.ALL_MIGRATIONS.last() === RiyoDatabase.MIGRATION_RIO_CIRCLES)
        var before: List<String> = emptyList(); var colsBefore = emptyList<Pair<String, Pair<String, Int>>>(); val counts = HashMap<String, Long>()
        helper.createDatabase("blabels", RIO_LABELS_FROM).use { d ->
            seed(d); before = tables(d); colsBefore = columns(d, "relationship_context"); before.forEach { counts[it] = count(d, it) }
        }
        helper.runMigrationsAndValidate("blabels", RIO_LABELS_TO, true, RiyoDatabase.MIGRATION_RIO_LABELS).use { d ->
            assertEquals("no table added or dropped", before, tables(d))
            before.forEach { assertEquals("$it keeps every row", counts[it], count(d, it)) }
            assertEquals("only two nullable TEXT columns added, at the end", colsBefore + listOf("label2" to ("TEXT" to 0), "label3" to ("TEXT" to 0)), columns(d, "relationship_context"))
            d.query("SELECT label, label2, label3, contextNote, season, seasonSetAt, suggestions, pausedUntilDay, updatedAt FROM relationship_context WHERE personUid = '$uid'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("label 1 word for word, not even re-cleaned", "José (as stored)", c.getString(0))
                assertTrue(c.isNull(1)); assertTrue(c.isNull(2))
                assertEquals(listOf("Calls on Sundays", "CLOSE", "5", "PAUSED", "2026-12-01", "5"), (3..8).map { c.getString(it) })
            }
            d.query("SELECT label, note FROM people WHERE id = 7").use { c -> c.moveToFirst(); assertEquals("G1-Q6: legacy label untouched", "Legacy", c.getString(0)); assertEquals("old note", c.getString(1)) }
        }
    }

    @Test fun t33_exportedSchema31_differsFrom30OnlyByTheTwoLabelColumns() {
        val dir = listOf(File("schemas"), File("app/schemas")).first { it.isDirectory }.resolve("com.riyo.app.data.local.RiyoDatabase")
        fun entities(n: Int): Map<String, String> {
            val text = dir.resolve("$n.json").readText()
            assertTrue("$n.json is version $n", Regex("\"version\":\\s*$n,").containsMatchIn(text))
            return Regex("\"tableName\": \"([^\"]+)\",\\s*\"createSql\": \"([^\"]*)\"").findAll(text).associate { it.groupValues[1] to it.groupValues[2] }
        }
        val v30 = entities(RIO_LABELS_FROM); val v31 = entities(RIO_LABELS_TO)
        assertTrue(v30.size > 40)
        assertEquals("clause (8): no table added (no private note, no label table)", v30.keys, v31.keys)
        assertEquals("every other table identical", v30 - "relationship_context", v31 - "relationship_context")
        assertEquals("CREATE TABLE IF NOT EXISTS `\${TABLE_NAME}` (`personUid` TEXT NOT NULL, `label` TEXT, `contextNote` TEXT, `season` TEXT, `seasonSetAt` INTEGER, " +
            "`suggestions` TEXT, `pausedUntilDay` TEXT, `updatedAt` INTEGER NOT NULL, `label2` TEXT, `label3` TEXT, PRIMARY KEY(`personUid`))", v31.getValue("relationship_context"))
        // Restated at equal strength in the Lio Stage 1A build (owner's typed Stage 1A pins line, 27 Nov 2026, "because v32 adds a migration"): the schema after v31 is Lio
        // Stage 1A's v32, which is v31 plus only its four tables, with relationship_context word for word; nothing after v32.
        val next = entities(RIO_LABELS_TO + 1)
        assertEquals(LIO_STAGE1A_TO, RIO_LABELS_TO + 1)
        assertEquals("v32 is v31 plus only the four Lio Stage 1A tables", v31.keys + setOf("memory_star", "book_exclusion", "collection", "collection_member"), next.keys)
        assertEquals("relationship_context unchanged in v32", v31.getValue("relationship_context"), next.getValue("relationship_context"))
        // Restated at equal strength in the circles build (circles phase 0 R4 section 5, under the owner's standing build delegation (Master's pin P-12); v33 adds a migration): circles' v33 follows v32; nothing after v33. (P-12)
        assertEquals(RIO_CIRCLES_TO, LIO_STAGE1A_TO + 1)
        assertFalse("no exported schema after v33", dir.resolve("${RIO_CIRCLES_TO + 1}.json").exists())
    }

    @Test fun t34_aV30DatabaseOpensWithAllMigrations_andThreeLabelsCanBeSaved() = runBlocking {
        helper.createDatabase("blabels-open", RIO_LABELS_FROM).use { seed(it) }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val room = Room.databaseBuilder(context, RiyoDatabase::class.java, "blabels-open").addMigrations(*RiyoDatabase.ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            val rio = RelationshipRepository(room)
            assertEquals(listOf("José (as stored)"), rio.get(uid)!!.labels)
            assertTrue(rio.addRelationshipLabel(uid, "Mentor", 10)); assertTrue(rio.addRelationshipLabel(uid, "Friend", 10))
            assertEquals(listOf("José (as stored)", "Mentor", "Friend"), rio.get(uid)!!.labels)
            rio.setSeason(uid, null, 11)
            assertEquals("a later save never rewrites a stored label", "José (as stored)", rio.get(uid)!!.label)
            assertTrue(rio.removeContext(uid))
            assertNull(rio.get(uid))
            assertEquals("the person stays", "Amma", room.people().person(7)!!.name)
        } finally { room.close() }
    }
}
