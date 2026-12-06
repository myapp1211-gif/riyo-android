package com.riyo.app.domain.zone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ZT15 and the Stage Z0 fences (OWNER-ZONE-STAGE1-GO-1024): the Zone package exists but nothing reaches it, it stores nothing, it
 * touches no network and adds no permission. Reads sources only.
 */
class ZoneTripwireTest {
    private val appDir: File = listOf(File("src"), File("app/src")).first { it.isDirectory }
    private val zoneMain = File(appDir, "main/java/com/riyo/app/domain/zone")
    private fun code(f: File) = f.readText().replace(Regex("(?s)/\\*.*?\\*/"), " ").lines().joinToString("\n") { it.substringBefore("//") }
    private val zoneFiles = zoneMain.walkTopDown().filter { it.extension == "kt" }.toList()

    @Test fun nothingOutsideTheZonePackageAndItsTestsReferencesIt() {
        val zoneTests = File(appDir, "test/java/com/riyo/app/domain/zone").canonicalPath
        val roots = listOf("main", "test", "androidTest").map { File(appDir, it) }.filter { it.isDirectory }
        val marker = Regex("""domain[./]zone\b""")
        val hits = roots.flatMap { r ->
            r.walkTopDown().filter { it.isFile && !it.canonicalPath.startsWith(zoneMain.canonicalPath) && !it.canonicalPath.startsWith(zoneTests) && it.length() < 4_000_000 }
                .filter { it.extension in setOf("kt", "xml", "java", "kts", "json", "pro", "txt") && marker.containsMatchIn(it.readText()) }.map { it.path }.toList()
        }
        assertTrue("referenced from outside the Zone package: $hits", hits.isEmpty())
        // No file elsewhere declares or imports a Zone type by name either.
        val names = Regex("""\b(ZoneBackend|ZonePublishValidator|ApprovedZoneMoment|ZoneKey|ZoneAlias)\b""")
        val named = roots.flatMap { r ->
            r.walkTopDown().filter { it.isFile && it.extension == "kt" && !it.canonicalPath.startsWith(zoneMain.canonicalPath) && !it.canonicalPath.startsWith(zoneTests) }
                .filter { names.containsMatchIn(code(it)) }.map { it.name }.toList()
        }
        assertTrue("Zone types named outside the package: $named", named.isEmpty())
    }

    @Test fun zr6_zr11_noBuddyNoUntraceableNoNothingLeavesYourPhone_anywhereInZone() {
        zoneFiles.forEach { f ->
            val raw = f.readText().lowercase()
            listOf("buddy", "buddies", "untraceable", "nothing leaves your phone").forEach { assertFalse("${f.name}: $it", raw.contains(it)) }
        }
    }

    @Test fun noRealBackendExists_theOnlyImplementationIsInTestSources() {
        val impl = Regex(""":\s*ZoneBackend\b|,\s*ZoneBackend\b|object\s*:\s*ZoneBackend""")
        assertTrue("main implements ZoneBackend", zoneFiles.none { impl.containsMatchIn(code(it)) })
        val allMain = File(appDir, "main/java").walkTopDown().filter { it.extension == "kt" }
        assertTrue(allMain.none { impl.containsMatchIn(code(it)) })
        assertTrue(File(appDir, "test/java/com/riyo/app/domain/zone/FakeZoneBackend.kt").readText().contains(") : ZoneBackend"))
        assertTrue("no publish() implementation", zoneFiles.none { Regex("""fun\s+publish\s*\(""").containsMatchIn(code(it)) })
    }

    @Test fun noAndroidNoNetworkNoStorageNoSchedulingInsideTheZonePackage() {
        val banned = listOf("android.", "androidx.", "java.net", "javax.net", "okhttp", "retrofit", "HttpURLConnection", "URLConnection", "Socket", "ktor",
            "WorkManager", "AlarmManager", "BroadcastReceiver", "JobScheduler", "ViewModel", "@Composable", "Room", "DataStore", "SharedPreferences", "java.io", "java.nio",
            "openFileOutput", "Log.", "firebase", "analytics", "Bluetooth", "WifiManager", "LocationManager", "kotlinx.coroutines", "Thread", "System.currentTimeMillis", "Instant.now", "Clock.system", "LocalDate.now", "Random(")
        zoneFiles.forEach { f ->
            val c = code(f)
            banned.forEach { b -> assertFalse("${f.name} contains $b", c.contains(b)) }
        }
        // Only the injected random source and the injected zone/clock supply randomness and time: no ambient time or random anywhere.
        zoneFiles.forEach { f -> assertFalse(f.name, Regex("""\b(Math\.random|UUID|SecureRandom)\b""").containsMatchIn(code(f))) }
    }

    @Test fun zoneCodeNeverReadsMomentTextLabelsPeopleOrLocationClasses() {
        val banned = listOf("LioMemory", "lio_memories", "MomentEntity", "MemoryEntity", "UserLabel", "PersonEntity", "PlaceEntity", "ContactsContract", "InstallId", "installationId",
            "AccountId", "deviceId", "ANDROID_ID", "Settings.Secure", "SettingsRepository", "DataInventory", "NotificationRepository", "EvidenceRepository")
        zoneFiles.forEach { f -> val c = code(f); banned.forEach { b -> assertFalse("${f.name} references $b", c.contains(b)) } }
    }

    @Test fun manifestAndBuildGuardsAreUntouched() {
        val m = File(appDir, "main/AndroidManifest.xml").readText().replace(Regex("(?s)<!--.*?-->"), "")
        val perms = Regex("""<uses-permission[^>]*android:name="([^"]+)"""").findAll(m).map { it.groupValues[1] }.toSet()
        // The baseline at main 23de306 (0.57.8). A Zone stage that adds anything fails here.
        val baseline = setOf("android.permission.PACKAGE_USAGE_STATS", "android.permission.READ_CONTACTS", "android.permission.READ_CALENDAR", "android.permission.POST_NOTIFICATIONS",
            "android.permission.ACTIVITY_RECOGNITION", "android.permission.ACCESS_COARSE_LOCATION", "android.permission.health.READ_SLEEP", "android.permission.health.READ_STEPS",
            "android.permission.health.READ_EXERCISE",
            "android.permission.USE_BIOMETRIC",   // Core Amendment D (app lock), owner's build line of 25 Nov 2026; not a Zone stage
            "android.permission.RECORD_AUDIO")   // Contract v2.3 #53 (voice Moments, owner-approved 5 Dec 2026): asked only when you first record; not a Zone stage
        assertEquals(baseline, perms)
        assertFalse(m.contains("android.permission.INTERNET"))
        assertFalse("zone is not a manifest component", m.contains("zone", ignoreCase = true) && m.contains("domain.zone"))
        val gradle = File(appDir.parentFile, "build.gradle.kts").readText()
        assertTrue("the INTERNET guard is still wired", gradle.contains("verifyNoInternet") && gradle.contains("android\\.permission\\.INTERNET"))
        assertTrue("the network-library guard is still wired", gradle.contains("verifyNoNetworkLibraries") && gradle.contains("networkLibraries"))
        assertFalse("no network library was added", Regex("""(okhttp|retrofit|ktor|volley)""", RegexOption.IGNORE_CASE).containsMatchIn(gradle.substringAfter("dependencies {")))
    }

    @Test fun dataInventoryAndEraseEverythingHaveNoZoneEntry_nothingIsStored() {
        val inv = File(appDir, "main/java").walkTopDown().filter { it.name.contains("DataInventory") && it.extension == "kt" }.toList()
        assertTrue(inv.isNotEmpty())
        inv.forEach { assertFalse(it.name, Regex("""zone""", RegexOption.IGNORE_CASE).containsMatchIn(code(it).replace("ZoneId", "").replace("zoneId", ""))) }
        // No Room entity, DAO or schema file mentions the package; the exported schema is untouched.
        val entities = File(appDir, "main/java/com/riyo/app/data/local").walkTopDown().filter { it.extension == "kt" }
        assertTrue(entities.none { code(it).contains("domain.zone") })
        assertTrue(zoneFiles.none { Regex("""@(Entity|Dao|Database|Serializable)""").containsMatchIn(code(it)) })
    }
}
