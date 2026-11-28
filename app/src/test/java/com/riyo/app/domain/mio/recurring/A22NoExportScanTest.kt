package com.riyo.app.domain.mio.recurring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * Mio MB-1, N-6 (signed M3 DM-11; SH-6 (4), (16); M2 EX-1) and guard G-9 (no trial references): no A22 class, table or string
 * reaches Diagnostics, the pilot report, the usage or crash tools, the logs, the setup backup or any export, across src/main,
 * src/tools and src/release; and no Mio MB-1 file names the Mio trial's package, build or branch. A22BoundaryScanTest (with its
 * K-012 guard) stays byte-unchanged.
 */
class A22NoExportScanTest {
    private val app: File = listOf(File("src"), File("app/src")).first { File(it, "main/java").isDirectory }.absoluteFile.parentFile
    private val src = File(app, "src")
    private val main = File(src, "main/java/com/riyo/app")
    private fun kt(dir: File) = dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    private fun rel(f: File) = f.relativeTo(app).path.replace('\\', '/')

    private val a22Tokens = listOf("mioRecurring", "MioRecurring", "RecurringRecord", "RecurringStrings", "mio_recurring", "domain.mio.recurring")
    private fun a22Hits(name: String, lines: List<String>) = lines.filter { l -> a22Tokens.any { l.contains(it) } }.map { "$name: ${it.trim()}" }

    @Test fun noA22NameReachesTheToolsTheReleaseStubsTheLogsOrTheSetupBackup() {
        val toolFiles = kt(File(src, "tools/java")) + kt(File(src, "release/java"))
        assertTrue("sanity: the tools and release stubs were found", toolFiles.any { it.name == "DiagnosticsScreen.kt" } && toolFiles.any { it.name == "PilotReporter.kt" })
        val named = listOf("service/PilotLog.kt", "service/LivenessLog.kt", "service/PilotCrashHook.kt", "service/PilotUsage.kt", "data/repository/RulesBackup.kt")
            .map { File(main, it) }.filter { it.exists() }
        assertTrue("sanity: the main logs and the backup were found", named.size >= 3)
        val hits = (toolFiles + named).flatMap { a22Hits(rel(it), it.readLines()) }
        assertTrue("A22 reaches a tool, log or backup: $hits", hits.isEmpty())
        // The setup export (Settings: back up your setup) holds rules, spaces and mode settings only.
        val repo = File(main, "data/repository/NotificationRepository.kt").readLines().filter { it.contains("fun exportSetup") }
        val vm = File(main, "ui/ViewModels.kt").readLines().filter { it.contains("fun exportSetup") }
        assertEquals(1, repo.size); assertEquals(1, vm.size)
        assertTrue(a22Hits("export", repo + vm).isEmpty())
        // Negative control: the scan sees an A22 name when one is there.
        assertEquals(1, a22Hits("x", listOf("val r = container.mioRecurring.records()")).size)
    }

    @Test fun noDiagnosticsOrExportFileInMainNamesA22() {
        val exportish = kt(main).filter { f -> val n = f.name; n.contains("Diagnos") || n.contains("Export") || n.contains("Pilot") || n.contains("Backup") || n.contains("Liveness") }
        val hits = exportish.flatMap { a22Hits(rel(it), it.readLines()) }
        assertTrue("A22 in a diagnostics or export file: $hits", hits.isEmpty())
    }

    // ---------------------------------------------------------------- G-9: no trial references

    private val trialTokens = listOf("miotest", "MioTrial", "mio_trial", "mio-trial", "applicationIdSuffix", "53526ae2", "riyo-mio-build-1108", "mio-build-1108")
    /** Whole tokens only, any case: "MioTestKit" (the test fixtures) is not the trial package "miotest". */
    private fun trialHits(name: String, text: String) = trialTokens.filter { t ->
        Regex("(?i)(?<![A-Za-z0-9])" + Regex.escape(t) + "(?![A-Za-z0-9])").containsMatchIn(text)
    }.map { "$name: $it" }

    /** The files Mio MB-1 adds or changes (this file excepted, since it names the tokens). */
    private val mb1Files = listOf(
        "build.gradle.kts",
        "src/main/java/com/riyo/app/RiyoApplication.kt",
        "src/main/java/com/riyo/app/data/local/MioRecurringEntities.kt",
        "src/main/java/com/riyo/app/data/repository/MioRecurringRepository.kt",
        "src/main/java/com/riyo/app/data/repository/Retention.kt",
        "src/main/java/com/riyo/app/domain/mio/MioEvidenceGate.kt",
        "src/main/java/com/riyo/app/domain/mio/MoneySource.kt",
        "src/main/java/com/riyo/app/domain/mio/recurring/PaymentToRecord.kt",
        "src/main/java/com/riyo/app/domain/mio/recurring/RecurringCaps.kt",
        "src/main/java/com/riyo/app/domain/mio/recurring/RecurringStrings.kt",
        "src/test/java/com/riyo/app/domain/mio/recurring/QiKeyTest.kt",
        "src/test/java/com/riyo/app/data/MioQiRekeyStoreTest.kt",
        "src/test/java/com/riyo/app/domain/mio/recurring/D8NoteTest.kt",
        "src/test/java/com/riyo/app/domain/mio/MioChatSetAsideTest.kt",
        "src/test/java/com/riyo/app/data/RetentionMarkerTransactionTest.kt",
        "src/test/java/com/riyo/app/data/MioExcludedAppTest.kt",
        "src/test/java/com/riyo/app/data/A22SmallFixesTest.kt",
        "src/test/java/com/riyo/app/domain/mio/recurring/A22R2AddendumTest.kt",
        "src/test/java/com/riyo/app/domain/mio/PersonChatMoneyTest.kt",
    )

    @Test fun noMb1FileAndNoMainSourceNamesTheTrial() {
        val files = mb1Files.map { File(app, it) }
        assertEquals("every MB-1 file exists", emptyList<String>(), files.filter { !it.exists() }.map { rel(it) })
        val hits = files.flatMap { trialHits(rel(it), it.readText()) } +
            File(src, "main").walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }.flatMap { trialHits(rel(it), it.readText()) }
        assertTrue("trial references: $hits", hits.isEmpty())
        // Negative control.
        assertEquals(1, trialHits("x", "applicationId = \"com.riyo.app.miotest\"").size)
    }

    @Test fun a22BoundaryScanTestIsByteUnchanged() {
        val f = File(src, "test/java/com/riyo/app/domain/mio/recurring/A22BoundaryScanTest.kt")
        fun sha(t: String) = MessageDigest.getInstance("SHA-256").digest(t.toByteArray()).joinToString("") { "%02x".format(it) }
        val text = f.readText().replace("\r\n", "\n")
        // Restated at equal strength under the owner's standing build delegation (Master's pin P-25 of the MB-2 plan): the only edit
        // to A22BoundaryScanTest is P-04's allow-list entry for the Privacy page and its two comment lines; without those three lines
        // the file is byte-for-byte as at fd21ad1b, and the file as the MB-2 build leaves it is pinned too, so no other edit can slip in.
        val p04 = Regex("""\n            // Restated at equal strength under the owner's standing build delegation \(Master's pin P-04 of the MB-2 plan\)[^\n]*\n            // \(RecurringStrings\)[^\n]*\n            "ui/screens/PrivacyCenterScreen.kt",""")
        assertEquals("exactly P-04's three lines were added", 1, p04.findAll(text).count())
        assertEquals("A22BoundaryScanTest as at fd21ad1b (K-012 kept), P-04 aside", "e2687fb2a0fb88e580be17dbcd0b26b5ee34fa8c8d9c0909772aa2ad9a91a53d", sha(p04.replace(text, "")))
        assertEquals("A22BoundaryScanTest as the MB-2 build leaves it", "12db3d9a2a3ed13ca7eb238773483d98e8d9f2c7627d3ff06d677f6df570f383", sha(text))
    }
}
