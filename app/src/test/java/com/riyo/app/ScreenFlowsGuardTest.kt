package com.riyo.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * T4 (STORAGE_ERROR_HANDLING_CHECK_2026-11-25 section 4.4; owner's answers S1-S6, 26 Nov 2026), a plain JVM source scan in the
 * style of ReleaseHardeningScanTest. It fails when a screen data flow under ui/ (every stateIn/shareIn, new ones included) does
 * not end in storageRead(...), when a stand-in catch comes before it, when a known one-shot screen read stops going through
 * reads.read(...), when the app shell's settings read is unguarded, and when capture, the relay or an out-of-app surface stops
 * following a read failure (S3, S6).
 */
class ScreenFlowsGuardTest {
    private val app: File = listOf(File("."), File("app")).first { File(it, "src/main/AndroidManifest.xml").exists() }.canonicalFile
    private val main = File(app, "src/main/java/com/riyo/app")
    private val ui = File(main, "ui")

    /** Flows that read no storage themselves (derived only from StateFlows or from a guarded pipeline). Pinned: a new entry needs a reason here. */
    private val derived = mapOf(
        "RiyoCentreViewModel.kt:results" to "combines the guarded state with the search text",
        "DialHomeViewModel.kt:dial" to "maps the guarded ui (dioWorldUiFlow)",
        "DioWorldViewModels.kt:held" to "receives only dioWorldUiFlow, which ends in storageRead",
    )

    /**
     * Shared pipelines that end in flowOn inside a function: storageRead sits inside, just before that flowOn, so the screens' stateIn
     * stays fused with it (a catch between flowOn and stateIn would move the sharing to the main thread). File, then the function.
     */
    private val pipelines = mapOf(
        "lifeMinutesFlow" to "Phase5ViewModels.kt", "forecastFlow" to "Phase5ViewModels.kt",
        "dioRecordWorldFlow" to "DioRecordData.kt", "dioWorldUiFlow" to "DioWorldViewModels.kt",
    )

    /** One-shot screen reads that must go through reads.read (file, then the text that starts the function or call holding the read). */
    private val oneShots = listOf("MirrorViewModel.kt" to "fun load(", "TrioViewModel.kt" to "fun refresh(", "PeopleViewModel.kt" to "salt.value =",
        "SrioViewModels.kt" to "fun baselineFor(", "ViewModels.kt" to "fun loadApps(", "ViewModels.kt" to "fun loadPriority(")

    // Removes comments but keeps string literals (the same walk as ReleaseHardeningScanTest.stripComments).
    private fun stripComments(s: String): String {
        val out = StringBuilder(); var i = 0; val n = s.length
        val q3 = "\"\"\""
        while (i < n) {
            val c = s[i]
            when {
                s.startsWith(q3, i) -> { val e = s.indexOf(q3, i + 3).let { if (it < 0) n - 3 else it }; out.append(s, i, e + 3); i = e + 3 }
                c == '"' -> { var j = i + 1; while (j < n && s[j] != '"' && s[j] != Char(10)) { if (s[j] == Char(92)) j++; j++ }; out.append(s, i, minOf(j + 1, n)); i = j + 1 }
                c == Char(39) && i + 2 < n && (s[i + 2] == Char(39) || (s[i + 1] == Char(92) && i + 3 < n)) -> { val e = s.indexOf(Char(39), i + 2); out.append(s, i, e + 1); i = e + 1 }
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
    private fun code(f: File) = stripComments(f.readText())
    private fun code(rel: String) = code(File(main, rel))

    private val declaration = Regex("""^    (?:override |private |internal |protected |public )*(?:val|fun) (?:<[^>]*> )?(?:[\w.]+(?:<[^>]*>)?\.)?(\w+)""")

    /** Each member declaration holding a stateIn( or shareIn(: (name, its text from the declaration line to the stateIn line). */
    private fun declarations(f: File): List<Pair<String, String>> {
        val lines = code(f).lines()
        return lines.indices.filter { lines[it].contains("stateIn(") || lines[it].contains("shareIn(") }.map { i ->
            var j = i
            while (j >= 0 && declaration.find(lines[j]) == null) j--
            val name = if (j >= 0) declaration.find(lines[j])!!.groupValues[1] else "?"
            name to lines.subList(maxOf(j, 0), i + 1).joinToString("\n")
        }
    }
    private val uiFiles get() = ui.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    @Test fun everyScreenFlowThatReadsStorage_endsInStorageRead() {
        val all = uiFiles.flatMap { f -> declarations(f).map { (n, t) -> "${f.name}:$n" to t } }
        assertTrue("sanity: the scan sees the screen flows (${all.size})", all.size >= 100)
        val missing = all.filter { (key, text) ->
            !text.contains(".storageRead(") && key !in derived && pipelines.keys.none { text.contains("$it(c") }
        }.map { it.first }
        assertTrue("screen flows without storageRead (add it, or a reason to [derived]):\n" + missing.joinToString("\n"), missing.isEmpty())
    }

    @Test fun noStandInCatchComesBeforeStorageRead() {
        val wrong = uiFiles.flatMap { f ->
            declarations(f).filter { (_, t) -> t.contains(".catch {") && t.contains(".storageRead(") && t.indexOf(".catch {") < t.indexOf(".storageRead(") }
                .map { "${f.name}:${it.first}" }
        }
        assertTrue("a stand-in catch before storageRead would hide the storage failure:\n" + wrong.joinToString("\n"), wrong.isEmpty())
        val explore = code("ui/dio/explore/DioExploreModel.kt")
        assertTrue("Explore's periods: never 'no gaps' on a failed read", explore.contains(""".storageRead(c, "DioExploreViewModel.periods").catch { emit(emptyList()) }"""))
    }

    @Test fun s4_theThreeFalseStandIns_becomeTheExplicitState() {
        val home = declarations(File(ui, "ViewModels.kt")).toMap()
        listOf("holdBack", "inRiyo", "suggestionCount").forEach { n ->
            val t = home.getValue(n)
            assertTrue("$n: any fault is the explicit state", t.contains(""".faultIsExplicit(c, "HomeViewModel.$n")"""))
            assertFalse("$n: no null or zero stand-in any more", t.contains(".catch {"))
        }
    }

    @Test fun theSharedPipelinesAreGuardedInside_rightBeforeTheirFlowOn() {
        pipelines.forEach { (fn, file) ->
            val f = uiFiles.single { it.name == file }
            val body = code(f).substringAfter("fun $fn(").let { b -> b.substring(0, minOf(b.length, b.indexOf("\nfun ").takeIf { it > 0 } ?: b.length, b.indexOf("\nclass ").takeIf { it > 0 } ?: b.length, b.indexOf("\nabstract class ").takeIf { it > 0 } ?: b.length)) }
            assertTrue("$fn: guarded inside, right before its flowOn", body.contains(""".storageRead(c, "$fn").flowOn("""))
        }
    }

    @Test fun stateInStaysFusedWithFlowOn_noStorageReadBetweenThem() {
        // Found by the full run (RioPeopleViewModelUiTest): flowOn(...).storageRead(...).stateIn(...) runs the sharing on Main.
        val wrong = uiFiles.flatMap { f ->
            Regex("""\.flowOn\([\w.]+\)\s*\.storageRead\(c, "[^"]*"\)\s*\.stateIn\(""").findAll(code(f)).map { "${f.name}: ${it.value}" }.toList()
        }
        assertTrue("storageRead goes before flowOn here:\n" + wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test fun theSharedWorldPipelineIsGuarded_andHeldOnlyEverGetsIt() {
        assertTrue(code("ui/dio/freeze/screens/world/DioWorldViewModels.kt").contains("""storageRead(c, "dioWorldUiFlow")"""))
        // Every use of held() (not its definition): the member it belongs to is built from dioWorldUiFlow(...).
        val held = uiFiles.flatMap { f ->
            val lines = code(f).lines()
            lines.indices.filter { lines[it].contains(".held()") && !lines[it].contains("fun ") }.map { i ->
                var j = i
                while (j >= 0 && declaration.find(lines[j]) == null) j--
                f.name to lines.subList(maxOf(j, 0), i + 1).joinToString("\n")
            }
        }
        assertTrue("sanity: the four world screens and the dial", held.size >= 4)
        held.forEach { (f, t) -> assertTrue("$f: held() is given only the guarded pipeline: $t", t.contains("dioWorldUiFlow(")) }
    }

    @Test fun oneShotScreenReads_goThroughReads() {
        oneShots.forEach { (file, start) ->
            val lines = code(File(ui, file)).lines()
            val at = lines.indexOfFirst { it.contains(start) }
            assertTrue("$file: $start is there", at >= 0)
            val body = lines.drop(at).take(4).joinToString("\n")
            assertTrue("$file: $start reads through reads.read", body.contains("reads.read("))
        }
    }

    @Test fun theAppShellGuardsItsSettingsRead_andShowsTheReadState() {
        val shell = code("MainActivity.kt")
        assertTrue(shell.contains("""settings.settings.storageRead(c, "MainActivity.theme")"""))
        assertTrue(shell.contains("container.reads.problem.collectAsState()"))
        assertTrue(shell.contains("readProblem?.let { storageReadScreen(it) }"))
    }

    @Test fun theDerivedListHasNoStaleEntries() {
        derived.keys.forEach { key ->
            val (file, name) = key.split(':')
            val f = uiFiles.firstOrNull { it.name == file }
            assertTrue("$key: file gone", f != null)
            assertTrue("$key: declaration gone", declarations(f!!).any { it.first == name })
        }
    }

    @Test fun theStorageReadPathDeletesNothing_andOpensNothingUnencrypted() {
        val text = listOf("data/local/StorageReads.kt", "ui/StorageReadFlow.kt").joinToString("\n") { code(it) }
        // Calls, not words: the log line itself says "nothing was deleted".
        listOf("delete(", "deleteDatabase", ".remove(", "discardAndStartFresh", "clearAllTables", "databaseBuilder", "inMemoryDatabaseBuilder", "eraseAll", "EraseEverything").forEach {
            assertFalse("the storage-read path must not contain $it", text.contains(it))
        }
        val screen = code("MainActivity.kt").substringAfter("internal fun storageReadScreen(").substringBefore("\n}")
        assertFalse("S5: no destructive choice on the read state", screen.contains("destructive") || screen.contains("confirm"))
    }

    @Test fun s3_captureAndTheRelay_pauseWhileStorageCantBeRead() {
        val container = code("RiyoApplication.kt")
        assertTrue(container.contains("fun storageUsable(): Boolean = storageProblem == null && reads.problem.value == null"))
        assertTrue("capture", container.contains("captureAllowed = { storageUsable() }"))
        assertTrue("the relay poster is told", container.contains("readsFailed = { reads.problem.value != null }"))
        val listener = code("service/RiyoNotificationListener.kt")
        assertTrue("the relay health gate", listener.contains("storageHealthy = container.storageUsable()"))
        assertTrue("the heartbeat's summary refresh", listener.contains("if (container.storageUsable()) runCatching { container.relay.refreshDashboard() }"))
        val poster = code("service/RelayPoster.kt")
        assertTrue("the expiry re-present", poster.contains("if (c.storageUsable()) c.relay.represent()"))
        assertTrue("the poster's own pause", poster.contains("if (readsFailed()) return") && poster.contains("if (readsFailed()) { kept(\"storage_unreadable\"); return false }"))
        assertFalse("no capture or relay gate is left on the open failure alone",
            Regex("""captureAllowed = \{ storageProblem == null \}|storageHealthy = container\.storageProblem == null|storageProblem == null\) c\.relay\.represent|storageProblem == null\) runCatching \{ container\.relay\.refreshDashboard""")
                .containsMatchIn(container + listener + poster))
    }

    @Test fun s6_theWidgetTheShadeSummaryAndTheContactsOnlyTile_followAReadFailure() {
        assertTrue("widget", code("service/Outside.kt").contains("if (c.storageProblem == null && c.reads.problem.value != null) return readFailureGlance()"))
        val shade = code("service/ShadeRefresher.kt")
        assertTrue("shade summary", shade.contains("if (c.storageProblem == null && c.reads.problem.value != null) return readFailureView(context)"))
        assertTrue("never calm", shade.contains("if (!c.storageUsable()) return false"))
        assertEquals("tile and shade mode health", 1, Regex("""storageOk = c\.storageUsable\(\)""").findAll(code("service/ContactsOnlyTileService.kt")).count())
        assertTrue(shade.contains("storageOk = c.storageUsable()"))
        // The new placements are marked PROPOSED where they are made (comments are read here, on purpose).
        listOf("service/Outside.kt", "service/ShadeRefresher.kt", "MainActivity.kt").forEach { f ->
            assertTrue("$f marks its new placement PROPOSED", File(main, f).readText().contains("PROPOSED"))
        }
    }

    @Test fun y2_theMemoLockNeverHoldsAKeystoreCall_andSettingsAreDecodedOffTheCollectorsThread() {
        val secrets = code("data/local/Secrets.kt")
        val memo = secrets.substringAfter("internal class SealedMemo").substringBefore("\n}")
        assertFalse("Y2-a: no method-wide lock around the open", Regex("""@Synchronized fun (open|openResult)\(""").containsMatchIn(memo))
        val open = memo.substringAfter("fun openResult(").substringBefore("return r")
        val outside = open.substringAfter("synchronized(this) {").substringAfter("}").substringBefore("synchronized(this)")
        assertTrue("Y2-a: the cipher is called between the two locked steps", outside.contains("SecretBox.openResult(stored)"))
        val settings = code("data/prefs/SettingsRepository.kt")
        assertTrue("Y2-b", settings.contains("}.flowOn(kotlinx.coroutines.Dispatchers.IO)"))
        assertFalse("Y2-c is not in this build", settings.contains("limitedParallelism"))
    }
}
