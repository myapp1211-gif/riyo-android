package com.riyo.app.data

import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.DataInventory
import com.riyo.app.data.local.DataInventory.Location
import com.riyo.app.data.local.DataInventory.SyncCandidacy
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
        // src/tools (debug-only developer tools) is app code too: its storage sites must be classified like any other.
        val tools = listOf(File("src/tools/java"), File("app/src/tools/java")).firstOrNull { it.exists() }
        val sites = (src.walkTopDown() + (tools?.walkTopDown() ?: emptySequence())).filter { it.extension == "kt" && it.name != "DataInventory.kt" }.flatMap { f ->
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

    @Test fun everythingIsLocalOnly_nothingMayLeave_andAnalyticsNeverHoldsPersonalData() {
        assertTrue("M1: every entry is LOCAL_ONLY", DataInventory.all.all { it.location == Location.LOCAL_ONLY })
        assertTrue(DataInventory.all.none { it.sensitivity.personal && it.location == Location.ANALYTICS })
        assertTrue("no contract lets anything leave the device", DataInventory.all.none(DataInventory::mayLeaveDevice))
    }

    @Test fun everyEntryHasATier_t4OnlyWhereTheModelSays_andAmbiguityIsFlagged() {
        val names = DataInventory.all.map { it.name }.toSet()
        assertEquals("tiers for unknown entries: ${DataInventory.tierNames - names}", names, DataInventory.tierNames)
        assertTrue("review flags name real entries", names.containsAll(DataInventory.reviewNames))
        DataInventory.all.forEach { it.tier }          // throws if one is missing
        fun tier(name: String) = DataInventory.all.single { it.name == name }.tier
        // T4: relationship data, health, raw location, raw notification text and senders, keys.
        listOf("notifications", "source_days", "rules", "people", "life_moments", "step_hours", "riyo_settings: sealed personal values",
            "files/riyo_db.key", "files/riyo_id_salt", "system: Riyo's own notifications in the shade")
            .forEach { assertEquals(it, DataInventory.Tier.T4_HIGHEST, tier(it)) }
        // Owner decision Q3: a Moment with user-authored Place/Activity labels is T3, not T4.
        listOf("lio_memories", "user_labels", "moment_labels").forEach { assertEquals(it, DataInventory.Tier.T3_PERSONAL_CONTENT, tier(it)) }
        assertTrue("secrets are T4", DataInventory.all.filter { it.sensitivity == DataInventory.Sensitivity.SECRET }.all { it.tier == DataInventory.Tier.T4_HIGHEST })
        assertTrue("third-party content is T4", DataInventory.all.filter { it.sensitivity == DataInventory.Sensitivity.THIRD_PARTY_CONTENT }.all { it.tier == DataInventory.Tier.T4_HIGHEST })
        assertTrue("the merchant-derived place fields are flagged, not silently settled", DataInventory.all.single { it.name == "lio_memories" }.review != null)
    }

    @Test fun theAssessmentsFindings_holdInTheInventory() {
        fun cls(name: String) = DataInventory.tables.single { it.name == name }.sync
        assertEquals(SyncCandidacy.DEVICE_ONLY, cls("notifications"))
        listOf("usage_sessions", "usage_days", "usage_app_days").forEach { assertEquals(it, SyncCandidacy.DEVICE_ONLY, cls(it)) }
        listOf("lio_memories", "people", "life_moments").forEach { assertEquals(it, SyncCandidacy.CANDIDATE, cls(it)) }
        DataInventory.tables.filter { it.owner == DataInventory.Owner.TIO && !it.userAuthored }.forEach { assertEquals(it.name, SyncCandidacy.DEVICE_ONLY, it.sync) }
        listOf("evidence_items", "evidence_links", "evidence_outbox", "consent_registry", "purpose_consents", "user_profile")
            .forEach { assertEquals(it, SyncCandidacy.DEVICE_ONLY, cls(it)) }
        assertTrue(DataInventory.all.filter { it.sensitivity == DataInventory.Sensitivity.SECRET }.all { it.sync == SyncCandidacy.DEVICE_ONLY })
        // Old assertion (M-A): "Mio is not built: nothing is owned by Mio". New (A22 R1): Mio owns exactly the three tables of the signed
        // A22 amendment (the shared allow-list test MioTableAllowListTest keeps this equal to the schema), and nothing else.
        assertEquals(setOf("mio_recurring", "mio_recurring_payments", "mio_recurring_dismissed"),
            DataInventory.all.filter { it.owner == DataInventory.Owner.MIO }.map { it.name }.toSet())
        // Gate 3: RIO owns exactly its relationship context; the People Directory is Core's; remembered dates stay Lio's.
        // Restated at equal strength in the circles build (circles phase 0 R4 section 5, under the owner's standing build delegation (Master's pin P-17)): plus signed A's circles. (P-17)
        assertEquals(setOf("relationship_context", "relationship_intentions", "intention_people", "relationship_anchors", "anchor_people", "relationship_suggestion_suppressions",
            "rio_circles", "rio_circle_members"),
            DataInventory.all.filter { it.owner == DataInventory.Owner.RIO }.map { it.name }.toSet())
        assertEquals(DataInventory.Owner.CORE, DataInventory.all.single { it.name == "people" }.owner)
        assertEquals(DataInventory.Owner.LIO, DataInventory.all.single { it.name == "life_moments" }.owner)
        assertEquals("copies outside Riyo's files are registered", setOf(Kind.MEMORY, Kind.SYSTEM_COPY), DataInventory.copies.map { it.kind }.toSet())
        listOf("memory: active notification cache", "memory: relay state", "system: Riyo's own notifications in the shade", "system: home-screen widget",
            "system: Recents thumbnail", "system: logcat").forEach { n -> assertTrue(n, DataInventory.all.any { it.name == n }) }
    }
}
