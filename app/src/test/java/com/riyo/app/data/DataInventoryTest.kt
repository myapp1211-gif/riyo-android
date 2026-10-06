package com.riyo.app.data

import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.DataInventory
import com.riyo.app.data.local.DataInventory.DataClass
import com.riyo.app.data.local.DataInventory.Kind
import com.riyo.app.data.local.RiyoDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Cloud-readiness G1: every persistent store is classified. Fails when a table, a settings key or a place that writes to
 * app storage is added without an entry, or when an entry no longer matches the code.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DataInventoryTest {
    private val src = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }

    /** The tables Room actually creates, read from SQLite itself (not a hand-kept list). */
    private fun roomTables(): Set<String> {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build()
        try {
            return db.openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { c ->
                generateSequence { if (c.moveToNext()) c.getString(0) else null }.toSet()
            } - setOf("room_master_table", "android_metadata", "sqlite_sequence")
        } finally { db.close() }
    }

    /** Every DataStore key declared in SettingsRepository, read by reflection from its private Keys object. */
    private fun settingsKeys(): Set<String> {
        val keys = Class.forName("com.riyo.app.data.prefs.SettingsRepository\$Keys")
        val instance = keys.getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null)
        return keys.declaredFields.filter { Preferences.Key::class.java.isAssignableFrom(it.type) }.map { f ->
            f.isAccessible = true
            (f.get(instance) as Preferences.Key<*>).name
        }.toSet()
    }

    @Test fun everyRoomTable_isClassified_andEveryEntryIsARealTable() {
        val actual = roomTables()
        val listed = DataInventory.tables.map { it.name }
        assertEquals("no duplicates", listed.size, listed.toSet().size)
        assertEquals("unclassified tables: ${actual - listed.toSet()}; entries without a table: ${listed.toSet() - actual}", actual, listed.toSet())
        assertTrue(DataInventory.tables.all { it.kind == Kind.ROOM_TABLE })
        assertTrue("sanity: the database has its tables", actual.size >= 40)
    }

    @Test fun everySettingsKey_belongsToExactlyOneGroup() {
        val declared = settingsKeys()
        assertTrue("sanity: keys were found", declared.size >= 60)
        val grouped = DataInventory.settings.flatMap { it.keys }
        assertEquals("keys in two groups: ${grouped.groupBy { it }.filter { it.value.size > 1 }.keys}", grouped.size, grouped.toSet().size)
        assertEquals("unclassified keys: ${declared - grouped.toSet()}; listed but not declared: ${grouped.toSet() - declared}", declared, grouped.toSet())
    }

    @Test fun everyPlaceThatWritesToAppStorage_isInTheInventory() {
        val persist = Regex("""filesDir|cacheDir|noBackupFilesDir|codeCacheDir|getDatabasePath|getSharedPreferences|preferencesDataStore|dataStore\(|openFileOutput|getExternalFilesDir|externalCacheDir|externalMediaDirs|databaseBuilder|getDir\(""")
        val refs = DataInventory.all.flatMap { e -> e.code.map { it.substringBefore(':') to it.substringAfter(':') } }
        val sites = src.walkTopDown().filter { it.extension == "kt" && it.name != "DataInventory.kt" }.flatMap { f ->
            f.readLines().filter { persist.containsMatchIn(it) && !it.trim().let { t -> t.startsWith("*") || t.startsWith("//") || t.startsWith("import ") } }.map { f.name to it }
        }.toList()
        assertTrue("sanity: storage call sites found", sites.size >= 10)
        val unclassified = sites.filter { (file, line) -> refs.none { (f, token) -> f == file && line.contains(token) } }
        assertTrue("unclassified storage call sites:\n" + unclassified.joinToString("\n") { "${it.first}: ${it.second.trim()}" }, unclassified.isEmpty())
        // And every reference still points at real code (entries can't go stale).
        val stale = refs.filter { (f, token) -> sites.none { it.first == f && it.second.contains(token) } }
        assertTrue("inventory references with no matching code: $stale", stale.isEmpty())
    }

    @Test fun everyEntry_isFullyClassified() {
        DataInventory.all.forEach { e ->
            assertTrue("name: $e", e.name.isNotBlank())
            assertTrue("retention days given for FIXED_DAYS: ${e.name}",
                e.retention.rule != DataInventory.RetentionRule.FIXED_DAYS || (e.retention.days ?: 0) > 0)
            assertTrue("user-authored entries are personal: ${e.name}", !e.userAuthored || e.sensitivity.personal)
        }
        assertEquals("entry names are unique", DataInventory.all.size, DataInventory.all.map { it.name }.toSet().size)
        assertTrue(DataInventory.settings.isNotEmpty() && DataInventory.preferencesAndFiles.any { it.kind == Kind.SHARED_PREFERENCES } &&
            DataInventory.preferencesAndFiles.any { it.kind == Kind.FILE })
    }

    @Test fun personalDataIsNeverC_nothingIsCYet_andNothingMayLeaveTheDevice() {
        assertTrue("personal data marked C: ${DataInventory.all.filter { it.sensitivity.personal && it.dataClass == DataClass.C_ANALYTICS }.map { it.name }}",
            DataInventory.all.none { it.sensitivity.personal && it.dataClass == DataClass.C_ANALYTICS })
        assertTrue("no analytics contract exists (OD-8): nothing is C", DataInventory.all.none { it.dataClass == DataClass.C_ANALYTICS })
        assertTrue("no contract lets anything leave the device", DataInventory.all.none(DataInventory::mayLeaveDevice))
    }

    @Test fun theAssessmentsFindings_holdInTheInventory() {
        fun cls(name: String) = DataInventory.tables.single { it.name == name }.dataClass
        // Notification content and raw usage stay on the phone; Moments and People are B-candidates; Tio is derived.
        assertEquals(DataClass.A_DEVICE_LOCAL, cls("notifications"))
        listOf("usage_sessions", "usage_days", "usage_app_days").forEach { assertEquals(it, DataClass.A_DEVICE_LOCAL, cls(it)) }
        listOf("lio_memories", "people", "life_moments").forEach { assertEquals(it, DataClass.B_CANDIDATE, cls(it)) }
        DataInventory.tables.filter { it.owner == DataInventory.Owner.TIO && !it.userAuthored }.forEach { assertEquals(it.name, DataClass.A_DEVICE_LOCAL, it.dataClass) }
        // Evidence is device-derived (OD-3); keys never leave; the profile is local by contract #33.
        listOf("evidence_items", "evidence_links", "evidence_outbox", "consent_registry", "user_profile").forEach { assertEquals(it, DataClass.A_DEVICE_LOCAL, cls(it)) }
        assertTrue(DataInventory.all.filter { it.sensitivity == DataInventory.Sensitivity.SECRET }.all { it.dataClass == DataClass.A_DEVICE_LOCAL })
        assertFalse("Mio is not built: nothing is owned by Mio", DataInventory.all.any { it.owner == DataInventory.Owner.MIO })
    }
}
