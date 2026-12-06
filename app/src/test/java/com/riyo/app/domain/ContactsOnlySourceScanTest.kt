package com.riyo.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** A19-8, A19-13, A19-14, A19-3(c): what the code must not contain. C-54, C-56, C-57, C-58, C-62, C-66, C-67. */
class ContactsOnlySourceScanTest {
    private val appDir: File = listOf(File("src"), File("app/src")).first { it.isDirectory }
    private val main = File(appDir, "main/java")
    private fun code(f: File) = f.readText().replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ").lines().joinToString("\n") { it.substringBefore("//") }
    private val allMain = main.walkTopDown().filter { it.extension == "kt" }.toList()

    @Test fun c56_noDoNotDisturbWrite_noCallScreening_noCallLog_noPhoneState() {
        val banned = listOf("setInterruptionFilter", "NotificationManager.Policy", "ACCESS_NOTIFICATION_POLICY", "CallScreeningService", "ROLE_CALL_SCREENING",
            "READ_CALL_LOG", "READ_PHONE_STATE", "TelecomManager", "setNotificationPolicy")
        val manifest = File(appDir, "main/AndroidManifest.xml").readText()
        banned.forEach { b ->
            val hits = allMain.filter { code(it).contains(b) }.map { it.name }
            assertTrue("$b in $hits", hits.isEmpty())
            assertFalse("$b in the manifest", manifest.contains(b))
        }
    }

    @Test fun c54_permissionRequestsLiveOnlyInTheAccessScreen() {
        val sites = allMain.filter { Regex("""RequestPermission|requestPermissions\(""").containsMatchIn(code(it)) }.map { it.name }
        listOf("ContactsOnly", "AllowedContacts").forEach { n ->
            allMain.filter { it.name.startsWith(n) }.forEach { assertFalse("${it.name} asks for a permission", Regex("""RequestPermission|requestPermissions""").containsMatchIn(code(it))) }
        }
        assertTrue("sites: $sites", sites.none { it.startsWith("ContactsOnly") || it.startsWith("Modes") || it.endsWith("TileService.kt") })
    }

    @Test fun c57_noNewPermission_theOnlyNewComponentIsTheTile() {
        val m = File(appDir, "main/AndroidManifest.xml").readText()
        val perms = Regex("""uses-permission[^>]*android:name="([^"]+)"""").findAll(m).map { it.groupValues[1] }.toSet()
        val baseline = setOf("android.permission.PACKAGE_USAGE_STATS", "android.permission.READ_CONTACTS", "android.permission.READ_CALENDAR", "android.permission.POST_NOTIFICATIONS",
            "android.permission.ACTIVITY_RECOGNITION", "android.permission.ACCESS_COARSE_LOCATION", "android.permission.health.READ_SLEEP", "android.permission.health.READ_STEPS",
            "android.permission.health.READ_EXERCISE",
            "android.permission.USE_BIOMETRIC",   // Core Amendment D (app lock), owner's build line of 25 Nov 2026; not A19's
            "android.permission.RECORD_AUDIO")   // Contract v2.3 #53 (voice Moments, owner-approved 5 Dec 2026): asked only when you first record; not A19's
        assertEquals("a new uses-permission appeared", emptySet<String>(), perms - baseline)
        assertTrue(m.contains(".service.ContactsOnlyTileService") && m.contains("android.permission.BIND_QUICK_SETTINGS_TILE"))
        assertFalse(m.contains("android.permission.INTERNET\"")) // comments say "NO android.permission.INTERNET."
    }

    @Test fun c58_noNetworkNoAnalytics() {
        val a19 = allMain.filter { it.name.startsWith("ContactsOnly") || it.name == "AllowedContacts.kt" }
        assertTrue(a19.size >= 3)
        a19.forEach { f -> listOf("java.net", "okhttp", "HttpURLConnection", "firebase", "analytics").forEach { assertFalse("${f.name}: $it", code(f).lowercase().contains(it.lowercase())) } }
    }

    @Test fun c67_policyAndReceiversDoNoContactsWork() {
        listOf("domain/engine/RelayPolicy.kt", "domain/engine/ContactsOnly.kt").forEach { r ->
            val c = code(File(main, "com/riyo/app/$r"))
            listOf("ContactsContract", "contentResolver", "activeNotifications", "AllowedContacts").forEach { assertFalse("$r uses $it", c.contains(it)) }
        }
        assertFalse("the poster must not query Contacts", code(File(main, "com/riyo/app/service/RelayPoster.kt")).contains("ContactsContract"))
    }

    @Test fun c62_noPhoneNumberIsPersisted_theResolvedSetIsNeverSerialised() {
        val settings = code(File(main, "com/riyo/app/data/prefs/SettingsRepository.kt"))
        assertFalse(settings.contains("PhoneLookup"))
        val resolver = code(File(main, "com/riyo/app/data/repository/AllowedContacts.kt"))
        assertFalse(Regex("""Serializable|writeObject|openFileOutput|DataStore|\.edit\s*\{""").containsMatchIn(resolver))
    }

    @Test fun noShippedStringCarriesAProposedMarker() {
        val lit = Regex("\"(?:[^\"\\\\\\n]|\\\\.)*\"")
        val hits = allMain.flatMap { f -> code(f).lines().mapIndexedNotNull { i, l -> if (lit.findAll(l).any { it.value.contains("[PROPOSED") }) "${f.name}:${i + 1}" else null } }
        assertTrue("a string literal still carries a [PROPOSED marker (keep the status in a code comment): $hits", hits.isEmpty())
    }

    @Test fun theTileLogsOnlyTheExceptionClass() {
        val tile = code(File(main, "com/riyo/app/service/ContactsOnlyTileService.kt"))
        assertFalse("no throwable (its message could carry a name) is passed to Log", Regex("""Log\.\w\([^)]*,\s*e\)""").containsMatchIn(tile))
    }

    @Test fun c66_roomIsUntouched() {
        val db = File(main, "com/riyo/app/data/local/RiyoDatabase.kt").readText()
        // Version numbers are assigned at merge time (Mio A22 round B holds v30 provisionally): Contacts-only itself adds no schema.
        assertTrue(Regex("""version\s*=\s*(29|RIYO_DB_VERSION)""").containsMatchIn(db))
        val own = File(main, "com/riyo/app/ui/screens").listFiles().orEmpty().filter { it.name.startsWith("ContactsOnly") }
        assertTrue(own.isNotEmpty())
        assertTrue(own.none { Regex("""@Entity|@Dao|@Database""").containsMatchIn(it.readText()) })
    }
}
