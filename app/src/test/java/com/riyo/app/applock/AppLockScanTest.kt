package com.riyo.app.applock

import com.riyo.app.RecentsProtection
import com.riyo.app.ui.lock.AppLockWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Core Amendment D, the rules a source scan can hold (readiness 2.6 tests 3, 5, 8, 9, 10, 11 and 12), plus the screenshot
 * switch's window rules for every SDK (test 8). JVM only.
 */
class AppLockScanTest {
    private val app = listOf(File("."), File("app")).first { File(it, "src/main/AndroidManifest.xml").isFile }
    private val main = File(app, "src/main/java/com/riyo/app")
    private fun code(rel: String) = main.resolve(rel).readText()
    /** Code without comments (so a comment that names a forbidden thing does not count). */
    private fun bare(rel: String) = code(rel).replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ").lines().joinToString("\n") { it.substringBefore("//") }
    private val lockFiles = listOf("domain/lock/AppLock.kt", "service/AppLockController.kt", "service/SystemPhoneCredential.kt",
        "ui/lock/AppLockGate.kt", "ui/lock/AppLockSettings.kt", "ui/lock/AppLockWords.kt")

    // ---- clause (2) / (5): one gate, around both screens, in every activity Riyo has

    @Test fun clause5_everyActivityInTheManifest_putsItsWholeScreenInsideTheGate() {
        val manifest = File(app, "src/main/AndroidManifest.xml").readText().replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
        val activities = Regex("<activity\\s[^>]*?android:name=\"\\.?([\\w.]+)\"").findAll(manifest).map { it.groupValues[1] }.toSet()
        assertEquals("a new activity is a new way in: it must go through the gate", setOf("MainActivity", "HealthRationaleActivity"), activities)
        Regex("<activity-alias\\s[^>]*?android:targetActivity=\"\\.?([\\w.]+)\"").findAll(manifest).forEach {
            assertTrue("an alias opens a gated activity", it.groupValues[1] in activities)
        }
        val mainActivity = bare("MainActivity.kt")
        assertTrue("both screens inside one gate", Regex("""AppLockGate\(lockUi\)\s*\{\s*if \(problem != null\) StorageErrorScreen\(problem\) \{ restart\(\) \} else RiyoApp\(\)\s*}""").containsMatchIn(mainActivity))
        assertEquals("setContent is called once", 1, Regex("setContent\\s*\\{").findAll(mainActivity).count())
        val health = bare("HealthRationaleActivity.kt")
        assertTrue("Q-D1 gate: the Health Connect page is inside the gate", health.contains("AppLockGate(lockUi) {"))
        assertEquals(1, Regex("setContent\\s*\\{").findAll(health).count())
    }

    @Test fun clause5_everyRiyoPendingIntentOpensAGatedActivity() {
        // Every Intent naming an activity class names MainActivity (receivers and services are not ways onto the screen).
        val activityNames = setOf("MainActivity", "HealthRationaleActivity")
        val named = main.walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { f ->
            Regex("""Intent\(\s*\w+(?:\.\w+)*\s*,\s*(?:[\w.]+\.)?(\w+)::class\.java""").findAll(f.readText()).map { f.name to it.groupValues[1] }
        }.filter { (_, cls) -> cls.endsWith("Activity") }.toList()
        assertTrue("sanity: the widget and alerts open Riyo", named.any { it.first == "Outside.kt" })
        named.forEach { (f, cls) -> assertTrue("$f opens $cls", cls in activityNames) }
    }

    @Test fun launcherHasOneEntry_noDisguise_clause10() {
        val manifest = File(app, "src/main/AndroidManifest.xml").readText().replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
        assertEquals("one launcher entry (no alternative icon or decoy)", 1, Regex("android.intent.category.LAUNCHER").findAll(manifest).count() - Regex("<queries>.*?android.intent.category.LAUNCHER.*?</queries>", RegexOption.DOT_MATCHES_ALL).findAll(manifest).count())
        assertFalse("no setComponentEnabledSetting icon switching", main.walkTopDown().filter { it.extension == "kt" }.any { it.readText().contains("setComponentEnabledSetting") })
    }

    // ---- clause (3): the phone's own prompt only, no Riyo secret, no library

    @Test fun clause3_noRiyoSecret_noLibrary_onlyThePhonesPrompt() {
        lockFiles.forEach { f ->
            val t = bare(f)
            listOf("KeyStore", "Keystore", "SecretBox", "Secrets", "MessageDigest", "Mac.getInstance", "Cipher", "CryptoObject(").forEach { bad ->
                assertFalse("$f uses $bad", t.contains(bad))
            }
            assertFalse("$f stores a PIN", Regex("""(?i)pin\s*=|savePin|pinHash|verifier""").containsMatchIn(t))
        }
        val gradle = File(app, "build.gradle.kts").readText()
        assertFalse("no androidx.biometric library (owner: NO NEW LIBRARY)", gradle.contains("androidx.biometric"))
        val system = bare("service/SystemPhoneCredential.kt")
        assertTrue(system.contains("android.hardware.biometrics.BiometricPrompt"))
        assertTrue(system.contains("createConfirmDeviceCredentialIntent"))
        assertFalse("no key binding: the prompt is never given a CryptoObject", system.contains("CryptoObject"))
        // The lock's stored values are two booleans in the existing settings file.
        val settings = code("data/prefs/SettingsRepository.kt")
        assertTrue(settings.contains("val appLock = booleanPreferencesKey(\"app_lock_enabled\")"))
        assertTrue(settings.contains("val screenshotBlock = booleanPreferencesKey(\"screenshot_block\")"))
    }

    // ---- clause (6): a door, not encryption

    @Test fun clause6_theDatabaseKeyIsNotBoundToAuthentication_andTheLockNeverTouchesIt() {
        val secrets = bare("data/local/Secrets.kt")
        assertTrue("sanity: the key spec is here", secrets.contains("KeyGenParameterSpec.Builder"))
        listOf("setUserAuthenticationRequired", "setUserAuthenticationParameters", "setUserAuthenticationValidityDurationSeconds", "setInvalidatedByBiometricEnrollment").forEach {
            assertFalse("the database key must stay unbound ($it)", secrets.contains(it))
        }
        lockFiles.forEach { f -> listOf("DatabaseStorage", "Secrets", "passphrase", "RiyoDatabase", ".database").forEach { bad -> assertFalse("$f touches $bad", bare(f).contains(bad)) } }
        // Restated at equal strength in the B labels build (owner's typed MQ-1 line, 26 Nov 2026, "because v31 adds a migration"):
        // the lock still adds no schema. No schema exists after v31, and 31.json is 30.json plus only B labels' two columns.
        val schemaDir = File(app, "schemas/com.riyo.app.data.local.RiyoDatabase")
        // Restated at equal strength in the Lio Stage 1A build (owner's typed Stage 1A pins line, 27 Nov 2026, "because v32 adds a migration"): the lock still adds no schema.
        // No schema exists after v32, and 32.json is 31.json plus only Lio Stage 1A's four tables.
        fun createSql(n: Int) = Regex("\"tableName\": \"([^\"]+)\",\\s*\"createSql\": \"([^\"]*)\"")
            .findAll(File(schemaDir, "$n.json").readText()).associate { it.groupValues[1] to it.groupValues[2] }
        // Restated at equal strength in the circles build (circles phase 0 R4 section 5, under the owner's standing build delegation (Master's pin P-07); v33 adds a migration): the lock still adds no schema. No schema exists
        // after v33, and 33.json is 32.json plus only circles' two tables: 33 is circles' own. (P-07)
        assertFalse("no Room schema change", File(schemaDir, "34.json").exists())
        assertEquals("no Room schema change", createSql(32).keys + setOf("rio_circles", "rio_circle_members"), createSql(33).keys)
        assertEquals("no Room schema change", createSql(32), createSql(33) - setOf("rio_circles", "rio_circle_members"))
        val v32 = createSql(32)
        assertEquals("no Room schema change", createSql(31).keys + setOf("memory_star", "book_exclusion", "collection", "collection_member"), v32.keys)
        assertEquals("no Room schema change", createSql(31), v32 - setOf("memory_star", "book_exclusion", "collection", "collection_member"))
        val v30 = createSql(30); val v31 = createSql(31)
        assertTrue("no Room schema change (sanity: tables read)", v30.size > 40 && "relationship_context" in v30)
        assertEquals("no Room schema change", v30.keys, v31.keys)
        assertEquals("no Room schema change", v30 - "relationship_context", v31 - "relationship_context")
        assertEquals("no Room schema change: v31 is only B labels' two columns",
            v30.getValue("relationship_context").replace("`updatedAt` INTEGER NOT NULL, PRIMARY KEY", "`updatedAt` INTEGER NOT NULL, `label2` TEXT, `label3` TEXT, PRIMARY KEY"),
            v31.getValue("relationship_context"))
    }

    // ---- clause (7): failure never deletes

    @Test fun clause7_theLockCodeNeverDeletesOrCounts() {
        lockFiles.forEach { f ->
            val t = bare(f).replace(Regex("\"[^\"]*\""), "\"\"")      // words shown to the user may say "Nothing has been deleted"
            listOf("eraseAll", "EraseEverything", "delete", "clear()", "discardAndStartFresh", "attempts", "failCount", "wipe").forEach { bad ->
                assertFalse("$f contains $bad", t.contains(bad, ignoreCase = bad.first().isLowerCase() && bad != "clear()"))
            }
        }
    }

    // ---- clause (9): the screenshot switch, every SDK, debug and release, lock on and off

    @Test fun clause9_switchOn_setsFlagSecure_everywhere_lockOnOrOff_debugToo() {
        for (sdk in 26..35) for (debug in listOf(true, false)) for (lockOn in listOf(true, false)) {
            assertTrue("sdk $sdk debug $debug lock $lockOn", RecentsProtection.protectionFor(sdk, debug, screenshotBlock = true, lockOn = lockOn).secureFlag)
            assertTrue("Health Connect page too", RecentsProtection.protectionFor(sdk, debug, screenshotBlock = true, lockOn = lockOn, hardeningD8 = false).secureFlag)
        }
    }

    @Test fun clause9_switchOffAndLockOff_isExactlyHardeningD8OptionC() {
        for (sdk in 26..35) for (debug in listOf(true, false)) {
            val p = RecentsProtection.protectionFor(sdk, debug, screenshotBlock = false, lockOn = false)
            val today = RecentsProtection.modeFor(sdk, debug)
            assertEquals("sdk $sdk debug $debug", today == RecentsProtection.Mode.SECURE_FLAG, p.secureFlag)
            assertEquals("sdk $sdk debug $debug", today == RecentsProtection.Mode.HIDE_RECENTS_THUMBNAIL, p.hideThumbnail)
            val health = RecentsProtection.protectionFor(sdk, debug, screenshotBlock = false, lockOn = false, hardeningD8 = false)
            assertEquals("the Health Connect page is unchanged too", RecentsProtection.Protection(secureFlag = false, hideThumbnail = false), health)
        }
    }

    @Test fun qd3_whileTheLockIsOn_theRecentsPictureIsHidden_debugBuildsToo() {
        for (sdk in 33..35) for (debug in listOf(true, false)) {
            val p = RecentsProtection.protectionFor(sdk, debug, screenshotBlock = false, lockOn = true)
            assertTrue("API $sdk: thumbnail hidden", p.hideThumbnail)
            assertFalse("API $sdk: screenshots still work with the switch off (D-8 option C)", p.secureFlag)
        }
        for (sdk in 26..32) for (debug in listOf(true, false)) {
            assertTrue("API $sdk: FLAG_SECURE is the only tool", RecentsProtection.protectionFor(sdk, debug, screenshotBlock = false, lockOn = true).secureFlag)
        }
        // Switching off restores today's state on the window (the release flag on API 26-32 is not cleared).
        for (sdk in 26..32) assertTrue(RecentsProtection.protectionFor(sdk, debuggable = false, screenshotBlock = false, lockOn = false).secureFlag)
    }

    // ---- clause (10): wording

    @Test fun clause10_noWordClaimsSafety() {
        AppLockWords.ALL.forEach { w ->
            listOf("secure", "safe", "only you", "protected", "private").forEach { bad -> assertFalse("\"$w\" says $bad", w.contains(bad, ignoreCase = true)) }
        }
        assertEquals("every string is in ALL", 17, AppLockWords.ALL.size)
        val words = code("ui/lock/AppLockWords.kt")
        words.lines().filter { it.contains("const val") }.forEach { assertTrue("marked PROPOSED: $it", it.contains("PROPOSED wording, owner approval pending")) }
        assertEquals(17, words.lines().count { it.contains("const val") })
    }

    // ---- clause (11): what keeps running is untouched, and the screen says so

    @Test fun clause11_notificationsWidgetAndTiles_areUntouched_andTheLimitsSaySo() {
        listOf("service/RiyoWidget.kt", "service/ModeTileService.kt", "service/ContactsOnlyTileService.kt", "service/RelayPoster.kt", "service/Outside.kt",
            "service/BirthdayAlerts.kt", "service/TrustNotice.kt", "service/RiyoNotificationListener.kt").filter { main.resolve(it).isFile }.forEach { f ->
            assertFalse("$f is not changed by the lock", code(f).contains("AppLock") || code(f).contains("domain.lock"))
        }
        listOf("1 minute", "notifications", "widget", "Quick Settings tiles", "does not change how your data is stored").forEach {
            assertTrue("the limits text says: $it", AppLockWords.LIMITS.contains(it))
        }
        assertTrue("the limits text is on the Settings card", code("ui/lock/AppLockSettings.kt").contains("AppLockWords.LIMITS"))
        assertTrue("the card is in Settings", code("ui/screens/SettingsScreen.kt").contains("com.riyo.app.ui.lock.AppLockSettingsCard()"))
    }

    // ---- clause (12): Erase only after unlocking

    @Test fun clause12_eraseLivesOnlyInsideTheGate() {
        // Erase Everything is reached from the Privacy Center (inside RiyoApp) and the storage error screen (inside the gate).
        val users = main.walkTopDown().filter { it.isFile && it.extension == "kt" }.filter { Regex("""EraseEverything\(""").containsMatchIn(it.readText()) }.map { it.name }.toSet()
        assertTrue("sanity", users.isNotEmpty())
        users.forEach { assertTrue("$it calls Erase: it must be a screen inside the gate or the erase service itself", it in setOf("PrivacyCenterScreen.kt", "ViewModels.kt", "EraseEverything.kt", "DataInventory.kt", "RiyoApp.kt", "MainActivity.kt")) }
        assertTrue(bare("MainActivity.kt").contains("discardAndStartFresh()"))
    }

    // ---- clause (13): the one permission

    @Test fun clause13_theManifestAddsExactlyUseBiometric() {
        val xml = File(app, "src/main/AndroidManifest.xml").readText().replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
        val declared = Regex("<uses-permission[^>]*?android:name\\s*=\\s*\"([^\"]+)\"").findAll(xml).map { it.groupValues[1] }.toSet()
        assertTrue(declared.contains("android.permission.USE_BIOMETRIC"))
        assertFalse("no USE_FINGERPRINT (only the library would add it)", declared.contains("android.permission.USE_FINGERPRINT"))
        assertFalse(declared.any { it.endsWith(".INTERNET") })
        assertTrue(File(app, "build.gradle.kts").readText().contains("\"android.permission.USE_BIOMETRIC\","))
    }
}
