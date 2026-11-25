package com.riyo.app.domain.access

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ONE SETUP. CLEAR PURPOSE. USER CHOICE. QUIET OPERATION. Riyo asks for access in one place, remembers
 * your answer, and never asks from inside a feature.
 */
class AccessTest {
    private val src = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }
    private val manifest = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.exists() }.readText()
    private fun kotlin() = src.walkTopDown().filter { it.extension == "kt" }.toList()

    @Test fun freshInstallNothingIsAssumed() {
        // First launch: never asked, not granted → "Not set up", and the row offers to allow it.
        val s = AccessPolicy.status(granted = false, applicable = true, asked = false, canAskAgain = true, runtime = true)
        assertEquals(AccessStatus.NOT_SET, s)
        assertEquals(AccessStep.ASK, AccessPolicy.step(s, runtime = true))
        assertEquals("Allow", AccessPolicy.action(s, runtime = true))
    }

    @Test fun grantedDeniedAndBlockedAreToldApart() {
        assertEquals(AccessStatus.ON, AccessPolicy.status(true, true, asked = true, canAskAgain = false, runtime = true))
        assertNull("granted: nothing to press", AccessPolicy.action(AccessStatus.ON, runtime = true))
        val denied = AccessPolicy.status(false, true, asked = true, canAskAgain = true, runtime = true)
        assertEquals(AccessStatus.OFF, denied)
        val blocked = AccessPolicy.status(false, true, asked = true, canAskAgain = false, runtime = true)
        assertEquals(AccessStatus.BLOCKED, blocked)
        // Blocked is never re-asked: Android's own settings instead.
        assertEquals(AccessStep.OPEN_APP_SETTINGS, AccessPolicy.step(blocked, runtime = true))
    }

    @Test fun specialAccessGoesToAndroidSettingsAndComesBackRead() {
        assertEquals(AccessStatus.NOT_SET, AccessPolicy.status(false, true, asked = false, canAskAgain = true, runtime = false))
        assertEquals(AccessStatus.OFF, AccessPolicy.status(false, true, asked = true, canAskAgain = true, runtime = false))
        assertEquals(AccessStep.OPEN_SPECIAL_SETTINGS, AccessPolicy.step(AccessStatus.NOT_SET, runtime = false))
        assertEquals("Manage", AccessPolicy.action(AccessStatus.ON, runtime = false))
        assertEquals(AccessStatus.NOT_NEEDED, AccessPolicy.status(false, applicable = false, asked = false, canAskAgain = true, runtime = true))
        assertNull(AccessPolicy.action(AccessStatus.NOT_NEEDED, runtime = true))
    }

    @Test fun purposeFirstAndCalmWhenMissing() {
        AccessKind.entries.forEach { k ->
            assertFalse("${k.name}: purpose, not an Android name", k.title.contains("_") || k.title.contains("PERMISSION"))
            listOf(k.what, k.why, k.where, k.privacy).forEach { assertTrue(it.isNotBlank()) }
            val m = AccessPolicy.missing(k)
            assertFalse("never pressure: $m", Regex("(?i)must|required|need to allow|can't use riyo").containsMatchIn(m))
        }
        assertEquals("Phone usage data isn't available yet.", AccessPolicy.missing(AccessKind.PHONE_USAGE))
        assertEquals(listOf(AccessKind.NOTIFICATIONS), AccessKind.entries.filter { it.core })
    }

    @Test fun onlyPermissionsForFeaturesThatExist() {
        // Every runtime permission Riyo can ask for is declared, and every declared one has a purpose here.
        val declared = Regex("""uses-permission\s+android:name="([^"]+)"""").findAll(manifest).map { it.groupValues[1] }.toSet()
        val asked = AccessKind.entries.mapNotNull { it.permission }.toSet()
        val health = declared.filter { it.startsWith("android.permission.health.") }.toSet()
        assertEquals("Health Connect: exactly what Riyo reads, nothing more", com.riyo.app.data.repository.HealthType.entries.map { it.permission }.toSet(), health)
        // USE_BIOMETRIC (Core Amendment D, app lock) is granted at install and never asked for, so it has no Riyo access entry.
        assertEquals(declared - "android.permission.PACKAGE_USAGE_STATS" - "android.permission.USE_BIOMETRIC" - health, asked)
        assertFalse("no heart rate or other health data", declared.any { it.contains("HEART") || it.contains("WRITE_") })
        assertFalse("no internet, ever", declared.any { it.endsWith("INTERNET") })
        assertFalse("no precise location", declared.any { it.endsWith("FINE_LOCATION") || it.endsWith("BACKGROUND_LOCATION") })
    }

    /**
     * Cloud-readiness G2: no network library is declared, and the build guard that checks the *resolved* classpath
     * (transitive dependencies included, `verifyNoNetworkLibraries<Variant>`, run by every assemble) stays in place
     * with the full list. That guard is the strong check; this test fails fast in the unit-test run.
     */
    @Test fun noNetworkLibraries_andTheBuildGuardStaysInPlace() {
        val build = listOf(File("build.gradle.kts"), File("app/build.gradle.kts")).first { it.exists() && it.readText().contains("dependencies {") }.readText()
        val declared = Regex("""(?m)^\s*(?:implementation|api|runtimeOnly|compileOnly)\("([^"]+)"\)""").findAll(build).map { it.groupValues[1] }.toList()
        assertTrue("sanity: dependencies were read", declared.any { it.startsWith("androidx.room:room-runtime") })
        val families = listOf("com.squareup.okhttp", "com.squareup.retrofit", "io.ktor", "com.google.firebase", "supabase", "com.amazonaws",
            "software.amazon.awssdk", "io.grpc", "cronet", "org.chromium.net")
        val network = declared.filter { d -> families.any { d.contains(it) } }
        assertTrue("network libraries declared: $network", network.isEmpty())
        // The guard exists, covers every family named in the assessment, and is wired to assemble.
        assertTrue(build.contains("verifyNoNetworkLibraries") && build.contains("runtimeConfiguration.incoming.resolutionResult"))
        listOf("com.squareup.okhttp3", "com.squareup.retrofit2", "io.ktor", "com.google.firebase", "io.github.jan-tennert.supabase",
            "com.amazonaws", "software.amazon.awssdk", "io.grpc", "org.chromium.net").forEach { assertTrue("guard list misses $it", build.contains("\"$it\"")) }
        assertTrue(Regex("""dependsOn\(netGuard\)""").containsMatchIn(build))
        // The INTERNET guard on the merged manifest stays too.
        assertTrue(build.contains("verifyNoInternet") && build.contains("android\\.permission\\.INTERNET"))
    }

    @Test fun noFeatureAsksForPermissionItself() {
        // Android's permission dialog is launched from exactly one composable: the Riyo access list.
        val launchers = kotlin().filter { it.readText().contains("ActivityResultContracts.RequestPermission") }.map { it.name }
        assertEquals(listOf("RiyoAccess.kt"), launchers)
        // Android's special-access screens are opened only by the access reader (and onboarding's notification step).
        val special = Regex("ACTION_USAGE_ACCESS_SETTINGS|ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS|ACTION_APP_NOTIFICATION_SETTINGS")
        assertEquals(listOf("AccessReader.kt"), kotlin().filter { special.containsMatchIn(it.readText()) }.map { it.name })
        val listenerSettings = kotlin().filter { it.readText().contains("NotificationAccess.openSettings(") }.map { it.name }.sorted()
        assertEquals(listOf("AccessReader.kt", "OnboardingScreen.kt"), listenerSettings)
        // Trio, Lio, People, Srio and micro-prompts only point to Riyo access.
        listOf("TrioScreen.kt", "LioScreen.kt", "LioCards.kt", "PeopleScreen.kt", "SrioScreen.kt", "HomeScreen.kt").forEach { name ->
            val t = kotlin().first { it.name == name }.readText()
            assertFalse(name, t.contains("launchPermissionRequest") || t.contains("requestPermissions("))
        }
    }
}
