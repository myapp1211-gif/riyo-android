package com.riyo.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Public-release hardening, wave 0 (docs/master/PUBLIC_RELEASE_HARDENING_PLAN_2026-10-22.md section 2). A plain JVM scan of
 * the source tree, so it runs in the normal unit-test gate. It fails when:
 *
 *  1. a banned symbol appears in `src/main` outside its allow-list of files (ENFORCED bans: what wave 0 already moved);
 *  2. a PENDING ban's set of files changes. Pending bans list what later waves must still remove. They are pinned to
 *     today's files, so nothing new can grow there, and when a wave removes one the test fails with "flip it": delete it
 *     from [pending] and add it to [enforced] with an empty allow-list. That is the whole job of a later wave here;
 *  3. `src/release` holds anything but the declared inert stubs, or a stub has no real counterpart in `src/tools`;
 *  4. `src/tools` is wired into anything but the debug source set, or `src/main` mentions it;
 *  5. the manifest's permissions drift from the list pinned here and in `app/build.gradle.kts`.
 */
class ReleaseHardeningScanTest {
    private val app: File = listOf(File("."), File("app")).first { File(it, "src/main/AndroidManifest.xml").exists() }.canonicalFile
    private val main = File(app, "src/main/java")
    private val tools = File(app, "src/tools/java")
    private val release = File(app, "src/release")

    private fun kotlinFiles(dir: File) = dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    // Removes comments but keeps string literals (so a ban on a string still bites) and never mistakes a string for a comment.
    // A regex strip got this wrong: the string star-slash-star in SettingsScreen.kt opened a fake block comment that hid about
    // 60 lines, including the sample-data loader (found by Phase 2C). This walks the text instead.
    private fun stripComments(s: String): String {
        val out = StringBuilder(); var i = 0; val n = s.length
        val q3 = "\"\"\""
        while (i < n) {
            val c = s[i]
            when {
                s.startsWith(q3, i) -> { val e = s.indexOf(q3, i + 3).let { if (it < 0) n - 3 else it }; out.append(s, i, e + 3); i = e + 3 }
                c == '"' -> { var j = i + 1; while (j < n && s[j] != '"' && s[j] != '\n') { if (s[j] == '\u005c') j++; j++ }; out.append(s, i, minOf(j + 1, n)); i = j + 1 }
                c == '\u0027' && i + 2 < n && (s[i + 2] == '\u0027' || (s[i + 1] == '\u005c' && i + 3 < n)) -> { val e = s.indexOf('\u0027', i + 2); out.append(s, i, e + 1); i = e + 1 }
                s.startsWith("//", i) -> { while (i < n && s[i] != '\n') i++ }
                s.startsWith("/*", i) -> {
                    var depth = 1; i += 2
                    while (i < n && depth > 0) { if (s.startsWith("/*", i)) { depth++; i += 2 } else if (s.startsWith("*/", i)) { depth--; i += 2 } else i++ }
                }
                else -> { out.append(c); i++ }
            }
        }
        return out.toString()
    }

    private fun filesMatching(regex: Regex): Set<String> =
        kotlinFiles(main).filter { regex.containsMatchIn(stripComments(it.readText())) }.map { it.name }.toSortedSet()

    private class Ban(val id: String, val regex: Regex, val allowedFiles: Set<String>, val note: String)

    // ---- 1. ENFORCED: wave 0 moved these to src/tools; release carries stubs, and only these call sites may name a stub. ----
    private val enforced = listOf(
        Ban("pilot report object (moved to src/tools)", Regex("\\bPilotReport\\b"), emptySet(), "debug-only"),
        Ban("custom crash handler (debug-only crash hook)", Regex("setDefaultUncaughtExceptionHandler"), emptySet(), "Android default crash behaviour in release"),
        Ban("device identity in a report", Regex("Build\\.MANUFACTURER|Build\\.MODEL"), emptySet(), "only the pilot report read it"),
        // Stub call sites (wave 0 keeps the ~40 PilotLog.event call sites and these few untouched; wave 2 deletes them).
        Ban("PilotUsage stub call sites", Regex("\\bPilotUsage\\b"), setOf("MainActivity.kt", "RiyoApp.kt", "RiyoApplication.kt", "EraseEverything.kt", "DataInventory.kt"), "wave 2: remove the calls"),
        Ban("PilotReporter stub call sites", Regex("\\bPilotReporter\\b"), setOf("RiyoApplication.kt", "DataInventory.kt"), "wave 2: remove with the Settings pilot section"),
        Ban("PilotCrashHook stub call site", Regex("\\bPilotCrashHook\\b"), setOf("RiyoApplication.kt", "PilotLog.kt"), "stays: one inert call"),
        Ban("Diagnostics screen stub call site (real screen is in src/tools)", Regex("\\bDiagnosticsScreen\\b"), setOf("RiyoApp.kt"), "release has an empty stub and no route"),
        // Registration (W0-4): email is gone from the profile.
        Ban("profile email", Regex("ProfileField\\.EMAIL|\\bEMAIL_MAX\\b|enter your email|Enter a real email|\\bProfileRequiredScreen\\b|ProfileGate\\.Missing", RegexOption.IGNORE_CASE), emptySet(), "D-1"),
        Ban("email property", Regex("\\w\\.email\\b"), setOf("NotificationClassifier.kt"), "a package-name string, not a profile field"),
    )

    // ---- 2. PENDING: later waves. Each is pinned to today's files; flip to [enforced] when the wave lands. ----
    private class Pending(val id: String, val regex: Regex, val knownFiles: Set<String>, val wave: String)
    private val pending = listOf(
        Pending("sample-data writers", Regex("DemoData|loadDemoData|clearDemoData|\\bloadDemo\\b"),
            setOf("CalmHomeScreen.kt", "DemoData.kt", "HomeScreen.kt", "NotificationRepository.kt", "SettingsScreen.kt", "ViewModels.kt"), "wave 2 item 2"),
        Pending("sample / prototype labels", Regex("Load samples|Dial samples|Show the signed Home"),
            setOf("CalmHomeModel.kt", "DioAppsScreens.kt", "DioLandingScreen.kt", "SettingsScreen.kt"), "wave 2 item 2"),
        Pending("PrototypeHome", Regex("PrototypeHome"), setOf("DioLandingScreen.kt", "PrototypeHome.kt", "RiyoApp.kt"), "wave 2 item 2"),
        Pending("PrototypeMarker", Regex("PrototypeMarker"),
            setOf("CalmHomeScreen.kt", "CentreHomeScreen.kt", "DialHomeScreen.kt", "DialSituationScreen.kt", "DioAppsScreens.kt", "DioAreaScreen.kt", "DioAreasListScreen.kt",
                "DioAwayScreen.kt", "DioFreezeCards.kt", "DioFreezeGallery.kt", "DioFreezeSurfaces.kt", "DioRecordParts.kt", "DioSurfaces.kt", "DioThreadsScreen.kt",
                "DioWorldHomeScreen.kt", "SituationDetailScreen.kt"), "wave 2 item 2"),
        Pending("test-only branch in production (Build.FINGERPRINT / robolectric)", Regex("Build\\.FINGERPRINT|\"robolectric\""), setOf("PrototypeHome.kt"), "wave 2 item 2"),
        Pending("pilot id / pilot name settings and Settings UI", Regex("pilotId|pilotName|ePilotName|setPilotName|pilotPreview|sharePilot|pilot_id|pilot_name"),
            setOf("DataInventory.kt", "SettingsRepository.kt", "SettingsScreen.kt", "ViewModels.kt"), "wave 2 item 3 remainder"),
        Pending("coarse location", Regex("ACCESS_COARSE_LOCATION|LocationManager|getLastKnownLocation"), setOf("Access.kt", "LifeSensors.kt"), "wave 2 item 4"),
        Pending("step counter / activity recognition", Regex("ACTIVITY_RECOGNITION|TYPE_STEP_COUNTER"), setOf("Access.kt", "LifeSensors.kt"), "wave 2 item 5"),
        Pending("Health Connect", Regex("androidx\\.health|HealthConnect|HealthPermission"), setOf("AccessReader.kt", "HealthData.kt", "RiyoAccess.kt"), "wave 2 item 5"),
    )

    @Test fun enforcedBans_holdInSrcMain() {
        val failures = enforced.mapNotNull { b ->
            val hit = filesMatching(b.regex) - b.allowedFiles
            if (hit.isEmpty()) null else "${b.id}: ${hit.joinToString()} (${b.note})"
        }
        assertTrue("banned symbols in src/main:\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun pendingBans_arePinnedToTodaysFiles_soNothingGrows_andALaterWaveMustFlipThem() {
        val problems = pending.mapNotNull { p ->
            val now = filesMatching(p.regex)
            when {
                now.isEmpty() -> "${p.id}: gone from src/main. Flip it: delete it from [pending] and add it to [enforced] with an empty allow-list (${p.wave})."
                now == p.knownFiles -> null
                (now - p.knownFiles).isNotEmpty() -> "${p.id}: it grew into ${now - p.knownFiles}. Not allowed (${p.wave})."
                else -> "${p.id}: it left ${p.knownFiles - now}. Update knownFiles to $now, or flip it when it is empty (${p.wave})."
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun releaseSourceSet_holdsOnlyTheDeclaredInertStubs_eachWithARealCounterpartInTools() {
        val declared = setOf(
            "java/com/riyo/app/service/PilotUsage.kt", "java/com/riyo/app/service/PilotCrashHook.kt",
            "java/com/riyo/app/data/repository/PilotReporter.kt", "java/com/riyo/app/ui/screens/DiagnosticsScreen.kt", "res/xml/pilot_paths.xml",
        )
        val actual = release.walkTopDown().filter { it.isFile }.map { it.relativeTo(release).invariantSeparatorsPath }.toSortedSet()
        assertEquals("src/release may hold only the declared stubs", declared.toSortedSet(), actual)
        actual.filter { it.endsWith(".kt") }.forEach { rel ->
            assertTrue("stub $rel has no real class in src/tools", File(app, "src/tools/$rel").exists())
            val body = stripComments(File(release, rel).readText())
            // A stub does nothing: it may not write, share, read identifiers or start anything.
            listOf("writeText", "appendText", "createNewFile", "mkdirs", "FileOutputStream", "FileProvider", "startActivity", "Intent(",
                "Build.", "getPackageInfo", "Thread", "SharedPreferences", "DataStore", "Log.").forEach {
                assertFalse("stub $rel contains '$it'", body.contains(it))
            }
        }
        val paths = File(release, "res/xml/pilot_paths.xml").readText()
        assertFalse("the release file provider shares no pilot report folder", paths.contains("\"pilot\""))
        assertTrue(paths.contains("cards/"))
    }

    @Test fun developerTools_areWiredToDebugOnly_andNoMainCodeNamesTheDirectory() {
        val gradle = File(app, "build.gradle.kts").readText()
        val lines = gradle.lines().filter { it.contains("src/tools") && !it.trim().startsWith("//") }
        // The wiring line, plus the guard's own check that looks for the directory name in the variant's source dirs.
        val wiring = lines.filter { it.contains("srcDir") }
        assertEquals("src/tools must be wired exactly once: $lines", 1, wiring.size)
        assertTrue(wiring.single(), wiring.single().contains("getByName(\"debug\")") && wiring.single().contains("java.srcDir(\"src/tools/java\")"))
        assertFalse("main code must not know the tools directory", kotlinFiles(main).any { stripComments(it.readText()).contains("src/tools") })
        // Every real tool class lives only in tools: no class of the same file name exists in main.
        val mainNames = kotlinFiles(main).map { it.name }.toSet()
        kotlinFiles(tools).forEach { assertFalse("${it.name} exists in both main and tools", it.name in mainNames) }
        // The release build keeps the build guards of build.gradle.kts.
        // The guard must hang off every artifact task, including the AAB (bundle) that Play receives and package (the APK).
        val guardWirings = gradle.lines().filter { it.contains("tasks.matching") && it.contains("package\$cap") }
        assertEquals("the three guards (no INTERNET, no network libraries, hardening) are each wired to every artifact task", 3, guardWirings.size)
        guardWirings.forEach { l -> listOf("assemble\$cap", "package\$cap", "bundle\$cap").forEach { assertTrue("guard not wired to $it: $l", l.contains(it)) } }
        assertTrue(gradle.contains("dependsOn(hardening)"))
        listOf("verifyReleaseHardening", "verifyNoInternet", "verifyNoNetworkLibraries", "isDebuggable").forEach { assertTrue(it, gradle.contains(it)) }
    }

    @Test fun developerSurfaces_areGatedOnTheDebuggableFlag_atEveryProductionEntryPoint() {
        fun code(name: String) = stripComments(kotlinFiles(main).single { it.name == name }.readText())
        val app = code("RiyoApp.kt")
        assertTrue("the Diagnostics route must be registered only for a debuggable build", app.contains("if (developerSurfaces) composable(Routes.DIAGNOSTICS)"))
        assertTrue(app.contains("val developerSurfaces = com.riyo.app.ui.dio.freeze.isDebuggableBuild("))
        val settings = code("SettingsScreen.kt")
        val gate = settings.indexOf("if (isDebuggable) {")
        assertTrue(gate > 0)
        listOf("\"Try it out\"", "\"Load samples\"", "\"Pilot report\"", "\"Share report\"").forEach {
            assertTrue("$it must come after the isDebuggable gate", settings.indexOf(it) > gate)
        }
        assertTrue("the Diagnostics row is gated", settings.contains("if (isDebuggable) com.riyo.app.ui.design.RiyoSettingsRow(com.riyo.app.ui.design.RiyoGlyphs.Diagnostics"))
        listOf("CalmHomeScreen.kt", "HomeScreen.kt").forEach { f ->
            val t = code(f)
            assertTrue("$f: the sample-data action must be offered only when debuggable", t.contains("Try sample data\".takeIf") && t.contains("isDebuggableBuild("))
        }
    }

    /** Wave 0 pins today's set. Planned removals (plan section 9) are listed in [v1Target]; later waves move permissions across. */
    private val currentPermissions = setOf(
        "android.permission.PACKAGE_USAGE_STATS", "android.permission.READ_CONTACTS", "android.permission.READ_CALENDAR",
        "android.permission.POST_NOTIFICATIONS", "android.permission.ACTIVITY_RECOGNITION", "android.permission.ACCESS_COARSE_LOCATION",
        "android.permission.health.READ_SLEEP", "android.permission.health.READ_STEPS", "android.permission.health.READ_EXERCISE",
        // Core Amendment D (app lock), owner's build line of 25 Nov 2026.
        "android.permission.USE_BIOMETRIC",
        // Contract v2.3 #53 (voice Moments, owner-approved 5 Dec 2026): asked only when you first record.
        "android.permission.RECORD_AUDIO",
    )
    // TODO(wave 2): ACTIVITY_RECOGNITION, ACCESS_COARSE_LOCATION, health.READ_SLEEP / READ_STEPS / READ_EXERCISE leave; then currentPermissions == v1Target.
    private val v1Target = setOf(
        "android.permission.PACKAGE_USAGE_STATS", "android.permission.READ_CONTACTS", "android.permission.READ_CALENDAR", "android.permission.POST_NOTIFICATIONS",
        "android.permission.USE_BIOMETRIC",
        // Contract v2.3 #53 (voice Moments, owner-approved 5 Dec 2026): asked only when you first record.
        "android.permission.RECORD_AUDIO",
    )

    @Test fun manifestPermissions_areExactlyTheCurrentSet_noNewOne_andNoInternet() {
        val xml = File(app, "src/main/AndroidManifest.xml").readText().replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
        val declared = Regex("<uses-permission[^>]*?android:name\\s*=\\s*\"([^\"]+)\"").findAll(xml).map { it.groupValues[1] }.toSet()
        assertEquals("a permission was added or removed: update the allow-list here and in app/build.gradle.kts together", currentPermissions, declared)
        assertTrue(v1Target.all { it in declared })
        assertFalse(declared.any { it.endsWith(".INTERNET") })
        // The Gradle guard's list names the same permissions (plus the one a library adds).
        val gradle = File(app, "build.gradle.kts").readText()
        val listed = Regex("val releasePermissionAllowList = listOf\\((.*?)\\n\\)", RegexOption.DOT_MATCHES_ALL).find(gradle)!!.groupValues[1]
        val gradleSet = Regex("\"([^\"]+)\"").findAll(listed).map { it.groupValues[1] }.toSet().filterNot { it.endsWith("DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION") }.toSet()
        assertEquals("build.gradle.kts allow-list differs from this test", currentPermissions, gradleSet)
        assertFalse("the app must not be marked debuggable in the manifest", xml.contains("android:debuggable"))
    }
}
