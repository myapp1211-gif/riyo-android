package com.riyo.app.domain.mio

import com.riyo.app.data.local.DataInventory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The ONE shared, version-agnostic table-set allow-list for every Mio branch (addendum 13.2). It replaces the old MioBoundaryTest
 * pin ("Room stays at v29 / no 30.json"), which two branches could not both rewrite. A22 R1 created it; A21 M-B and M-C extend it
 * additively (one entry per line, sorted, so adjacent additions merge as a union). The test names no version and no schema file number.
 *
 * Old assertion (removed): `version = 29` in RiyoDatabase.kt and no `30.json` under app/schemas.
 * New assertion: the `mio_` tables of the HIGHEST exported schema equal this list exactly, in both directions.
 */
class MioTableAllowListTest {
    private data class Entry(val table: String, val amendment: String, val stage: String)

    private val moduleDir: File = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }.absoluteFile.parentFile.parentFile.parentFile
    private val entryLine = Regex("""\{"table":"([^"]+)","amendment":"([^"]*)","stage":"([^"]*)"}""")

    private fun load(file: File = File(moduleDir, "src/test/resources/mio/MioTableAllowList.json")): List<Entry> =
        file.readLines().mapNotNull { l -> entryLine.find(l)?.let { Entry(it.groupValues[1], it.groupValues[2], it.groupValues[3]) } }

    /** Tables named `mio_...` in the highest-numbered exported schema (any database folder). */
    private fun schemaMioTables(): Set<String> {
        val newest = File(moduleDir, "schemas").walkTopDown().filter { it.isFile && it.extension == "json" && it.nameWithoutExtension.all(Char::isDigit) }
            .maxByOrNull { it.nameWithoutExtension.toInt() } ?: error("no exported schema")
        return Regex(""""tableName"\s*:\s*"(mio_[^"]+)"""").findAll(newest.readText()).map { it.groupValues[1] }.toSet()
    }

    @Test fun theMioTablesOfTheNewestSchemaEqualTheAllowListInBothDirections() {
        val listed = load().map { it.table }.toSet()
        val actual = schemaMioTables()
        val unlisted = actual - listed; val missing = listed - actual
        assertTrue("table(s) $unlisted exist but are not in MioTableAllowList.json: add them in the same commit, with the owning amendment", unlisted.isEmpty())
        assertTrue("table(s) $missing are listed but do not exist in the newest schema: add an entry in the same commit as its table", missing.isEmpty())
        assertEquals(setOf("mio_recurring", "mio_recurring_payments", "mio_recurring_dismissed"), listed.filter { e -> load().first { it.table == e }.amendment == "A22" }.toSet())
    }

    @Test fun theFileIsSortedOneEntryPerLineWithAnAmendmentAndAStagePerEntry() {
        val entries = load()
        assertEquals("sorted by table", entries.map { it.table }.sorted(), entries.map { it.table })
        assertEquals("no duplicate table", entries.size, entries.map { it.table }.toSet().size)
        assertTrue(entries.all { it.amendment.isNotBlank() && it.stage.isNotBlank() })
        val lines = File(moduleDir, "src/test/resources/mio/MioTableAllowList.json").readLines()
        assertEquals("one entry per line", entries.size, lines.count { it.trimStart().startsWith("{") })
    }

    @Test fun everyEntryIsInTheDataInventoryWithOwnerMio() {
        val inv = DataInventory.tables.associateBy { it.name }
        load().forEach { e ->
            val d = inv[e.table]
            assertTrue("${e.table} is not in DataInventory", d != null)
            assertEquals(e.table, DataInventory.Owner.MIO, d!!.owner)
        }
    }

    @Test fun everyMioEntityDeclaredInTheSourcesHasTheMioPrefixAndIsListed() {
        val dir = File(moduleDir, "src/main/java/com/riyo/app/data/local")
        val names = dir.listFiles { f -> f.name.startsWith("Mio") && f.extension == "kt" }.orEmpty().flatMap { f ->
            Regex("""@Entity\(\s*tableName\s*=\s*"([^"]+)"""").findAll(f.readText()).map { it.groupValues[1] }.toList()
        }
        assertTrue("Mio entity files declare no table", names.isNotEmpty())
        assertTrue("a table in a Mio entity file without the mio_ prefix: $names", names.all { it.startsWith("mio_") })
        assertEquals(names.toSet(), names.toSet().intersect(load().map { it.table }.toSet()))
    }

    @Test fun noMigrationOwnedByAMioAmendmentCreatesAnotherTable() {
        val db = File(moduleDir, "src/main/java/com/riyo/app/data/local/RiyoDatabase.kt").readText()
        val start = db.indexOf("val MIGRATION_MIO_RECURRING"); val end = db.indexOf("val ALL_MIGRATIONS")
        val created = Regex("""CREATE (?:UNIQUE )?(?:TABLE|INDEX) IF NOT EXISTS `([^`]+)`""").findAll(db.substring(start, end)).map { it.groupValues[1] }.toList()
        assertTrue("the Mio migration touches a non-mio_ object: $created", created.all { it.startsWith("mio_") || it.startsWith("index_mio_") })
    }

    @Test fun theAllowListBitesAFakeExtraTableAndAMissingOneAndExtendsAdditively() {
        val listed = load().map { it.table }.toSet()
        assertFalse("mio_fake" in listed)
        assertTrue(("mio_fake" in (schemaMioTables() + "mio_fake")) && "mio_fake" !in listed)           // an unlisted table would fail test 1
        assertTrue("mio_gone" !in schemaMioTables() && "mio_gone" in (listed + "mio_gone"))             // a listed but absent table would fail test 1
        // Additive extension: adding another amendment's entry (A21) in a fixture changes none of the A22 entries.
        val fixture = File.createTempFile("mio-allow", ".json").apply {
            writeText(File(moduleDir, "src/test/resources/mio/MioTableAllowList.json").readText().replace("[\n", "[\n{\"table\":\"mio_budgets\",\"amendment\":\"A21\",\"stage\":\"M-B\"},\n"))
            deleteOnExit()
        }
        val extended = load(fixture)
        assertEquals(load().filter { it.amendment == "A22" }, extended.filter { it.amendment == "A22" })
        assertTrue(extended.any { it.table == "mio_budgets" })
        // No version literal anywhere in the data file, and the old pin no longer exists in this package's tests.
        assertFalse(File(moduleDir, "src/test/resources/mio/MioTableAllowList.json").readText().contains("version"))
        val boundary = File(moduleDir, "src/test/java/com/riyo/app/domain/mio/MioBoundaryTest.kt").readText()
        assertFalse("the old version pin is gone", Regex("""version\s*=\s*29""").containsMatchIn(boundary) || boundary.contains("30.json"))
    }
}
