package com.riyo.app.lio.stage1a

import com.riyo.app.data.local.DataInventory
import com.riyo.app.data.local.DataInventory.Owner
import com.riyo.app.data.local.DataInventory.SyncCandidacy
import com.riyo.app.data.local.DataInventory.Tier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Signed Lio Stage 1A R7, N35 (OQ-7 asked again [A16], the keys' class [B1], option (a)): the four tables are class A (device
 * only, never a sync candidate) and tier T3, owned by Lio and local only; none is in an export or backup file or read on Home;
 * the five Experience Book keys (R7's four and the signed nine-month amendment R2's eb_nine_month_anchor_year) sit in "your
 * preferences" and are recorded there as class A, a named exception to its class B.
 */
class LioStage1AInventoryTest {
    private val tables = listOf("memory_star", "book_exclusion", "collection", "collection_member")
    private val keys = listOf("eb_schedule_enabled", "eb_cadence", "eb_rolling_start_month", "eb_fallback_tz", "eb_nine_month_anchor_year")

    @Test fun stage1ATablesAreClassADeviceOnly_inNoExport_andNeverOnHome() {
        tables.forEach { t ->
            val e = DataInventory.tables.single { it.name == t }
            assertEquals(t, Owner.LIO, e.owner)
            assertEquals("$t is class A", SyncCandidacy.DEVICE_ONLY, e.sync)
            assertEquals("$t is tier T3", Tier.T3_PERSONAL_CONTENT, e.tier)
            assertEquals(DataInventory.Location.LOCAL_ONLY, e.location)
            assertTrue(e.userAuthored)
            assertFalse("never leaves the phone", DataInventory.mayLeaveDevice(e))
        }
        assertEquals("Moments stay class B (the tables are stricter than Moments)", SyncCandidacy.CANDIDATE, DataInventory.tables.single { it.name == "lio_memories" }.sync)
        val prefs = DataInventory.settings.single { it.name == "riyo_settings: your preferences" }
        assertTrue("the five keys are in 'your preferences'", prefs.keys.containsAll(keys))
        assertEquals("the group stays class B", SyncCandidacy.CANDIDATE, prefs.sync)
        assertEquals(Owner.CORE, prefs.owner); assertEquals(Tier.T3_PERSONAL_CONTENT, prefs.tier)
        keys.forEach { k -> assertEquals("$k is class A, a named exception", SyncCandidacy.DEVICE_ONLY, prefs.syncOf(k)) }
        assertEquals("exactly the five are named", keys.toSet(), prefs.keyClass.keys)
        assertEquals("the nine-month amendment R2: the anchor year is class A", SyncCandidacy.DEVICE_ONLY, prefs.syncOf("eb_nine_month_anchor_year"))
        listOf("lio_enabled", "lio_payments", "lio_calendar", "theme_mode").forEach { k -> assertEquals("$k keeps the group's class B", SyncCandidacy.CANDIDATE, prefs.syncOf(k)) }
        assertEquals("no other group names an exception", listOf(prefs.name), DataInventory.all.filter { it.keyClass.isNotEmpty() }.map { it.name })
        // In no export or backup file, and not read on Home.
        val main = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }
        val names = Regex(tables.joinToString("|") { "\\b$it\\b" } + "|" + keys.joinToString("|") + "|lioCentre|LioCentre")
        listOf("data/repository/RulesBackup.kt", "ui/HomeFlow.kt", "ui/HomeUiState.kt", "ui/screens/HomeScreen.kt", "service/Outside.kt", "service/HomeSnapshot.kt").forEach { f ->
            assertFalse(f, names.containsMatchIn(main.resolve(f).readText()))
        }
        val manifest = (listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.isFile }).readText()
        assertTrue("the backup rules still exclude everything (manifest unchanged)", manifest.contains("android:allowBackup=\"false\""))
    }
}
