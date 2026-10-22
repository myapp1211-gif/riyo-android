package com.riyo.app.domain

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A18 (0.57.2, OWNER-0572-COVERAGE-Q1..Q9): the words that confess a gap must not come back into the app or the widget.
 * Reads every .kt file under app/src/main, drops comments, and looks only at string literals. The allow-list is explicit and
 * each entry says why. Debug-only sources (the component gallery and the dial samples, unreachable in a release build) are
 * the only files that may word a gap at all.
 */
class CoveragePresentationScanTest {
    private val root: File = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }

    /** Removed wording (spec section 6, test 1) plus the coverage sentences found by the scan of rows 1 to 31. */
    private val banned: List<Regex> = listOf(
        "couldn't see", "could not see", "can't see", "watching since", "began watching", "saw all", "no gaps", "recorded no gaps",
        "that Riyo could see", "Riyo could see", "in fog", "Fog from", "Hatched", "Hatching", "may be missing", "may be incomplete", "couldn't confirm",
        "can't confirm", "can't say how much", "can't say what", "couldn't observe", "could observe only", "Coverage incomplete", "Partly unseen",
        "A short row is not a quiet one", "Check coverage", "Review coverage", "can't fully see",
    ).map { Regex(Regex.escape(it), RegexOption.IGNORE_CASE) } + Regex("""\bfog\b""", RegexOption.IGNORE_CASE)

    /** file name -> (patterns allowed there, reason). Anything not listed here is banned everywhere in app/src/main. */
    private val allow: Map<String, Pair<Set<String>, String>> = mapOf(
        "DioFreezeGallery.kt" to (setOf("*") to "debug component gallery, reachable only from a debuggable build"),
        "DialSamples.kt" to (setOf("*") to "debug dial samples, shown only by the debug gallery"),
        "TrioAreas.kt" to (setOf("can't see") to "Q6: the Life tab 'can't see your rest / phone use yet' is a missing permission, not a gap"),
        "TrioScreen.kt" to (setOf("can't see") to "Q6: the Life tab explanation of an area Riyo has no permission for"),
        "DataInventory.kt" to (setOf("began watching") to "the Data page tells the user the stored value exists (observing_since); it is not a display sentence"),
    )

    private fun strip(src: String): String =
        src.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ").lines().joinToString("\n") { line ->
            val i = line.indexOf("//")
            // A "//" inside a string literal (a URL) is not a comment: only cut when an even number of quotes precedes it.
            if (i >= 0 && line.substring(0, i).count { it == '"' } % 2 == 0) line.substring(0, i) else line
        }

    private val literal = Regex("\"(?:[^\"\\\\\\n]|\\\\.)*\"")

    private fun violations(): List<String> {
        val out = ArrayList<String>()
        root.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { f ->
            val permitted = allow[f.name]
            strip(f.readText()).lines().forEachIndexed { n, line ->
                literal.findAll(line).forEach { m ->
                    banned.forEach { b ->
                        if (b.containsMatchIn(m.value)) {
                            val ok = permitted != null && ("*" in permitted.first || permitted.first.any { it.equals(b.pattern.replace("\\Q", "").replace("\\E", ""), true) })
                            if (!ok) out += "${f.name}:${n + 1} ${m.value.take(100)}  [${b.pattern.replace("\\Q", "").replace("\\E", "")}]"
                        }
                    }
                }
            }
        }
        return out
    }

    @Test fun noRemovedCoverageWordingIsLeftInAnyReleaseSource() {
        val v = violations()
        assertTrue("A18: these string literals confess a gap or hedge a claim:\n" + v.joinToString("\n"), v.isEmpty())
    }

    @Test fun theAllowListIsHonest_everyEntryNamesAnExistingFile_andOnlyDebugFilesAreWildcards() {
        val names = root.walkTopDown().filter { it.isFile }.map { it.name }.toSet()
        allow.forEach { (file, rule) ->
            assertTrue("$file must exist (stale allow-list entry)", file in names)
            if ("*" in rule.first) assertTrue("$file: only debug-only sources may be wildcards", file in setOf("DioFreezeGallery.kt", "DialSamples.kt"))
        }
    }

    @Test fun theApprovedBlindNowWordingIsStillThere() {
        val all = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.joinToString("\n") { it.readText() }
        listOf("Riyo needs notification access", "Turn it on to see what needs you.", "Riyo needs to reconnect", "Active Situations").forEach {
            assertTrue("'$it' must remain in the app", all.contains(it))
        }
    }

    @Test fun theDebugGalleryIsOnlyReachableFromADebuggableBuild() {
        val src = root.walkTopDown().filter { it.isFile && it.extension == "kt" && it.name != "DioFreezeGallery.kt" }
            .flatMap { f -> f.readLines().filter { it.contains("DioFreezeRoutes.GALLERY") }.map { f.name to it } }.toList()
        src.forEach { (f, line) -> assertTrue("$f opens the gallery outside a debuggable-build check: $line", line.contains("isDebuggableBuild") || line.contains("Triple(")) }
        val files = root.walkTopDown().filter { it.isFile && it.extension == "kt" && it.readText().contains("DioFreezeRoutes.GALLERY") && it.name != "DioFreezeGallery.kt" }
        files.forEach { assertTrue("${it.name} must gate the gallery by isDebuggableBuild", it.readText().contains("isDebuggableBuild")) }
    }
}
