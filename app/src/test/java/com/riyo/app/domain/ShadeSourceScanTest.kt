package com.riyo.app.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 0.57.2 shade, matrix 34 and 36 as source rules: a raw held count can never become the headline, and the shade has no
 * classifier, counter or ordering of its own (it reads the one needs-you set, ShadeRefresher -> Awareness).
 */
class ShadeSourceScanTest {
    private val root: File = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
    private fun src(rel: String) = File(root, "com/riyo/app/$rel").readText()
    private fun code(rel: String) = src(rel).replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ").lines().joinToString("\n") { it.substringBefore("//") }

    @Test fun noHeldCountTemplateAnywhereInTheShadePath() {
        listOf("service/RelayPoster.kt", "domain/engine/ShadeSummary.kt", "domain/engine/Awareness.kt", "domain/engine/PullDashboard.kt", "service/ShadeRefresher.kt").forEach { f ->
            val c = code(f)
            assertFalse("$f words a held count", Regex("""\$\{?\w*(waiting|held)\w*\}?\s+(waiting|held)""", RegexOption.IGNORE_CASE).containsMatchIn(c))
            assertFalse("$f has an 'N waiting' literal", Regex("""\"[^\"]*\$[^\"]*waiting[^\"]*\"""").containsMatchIn(c))
        }
    }

    @Test fun theDashboardViewHasNoTextOfItsOwn_andThePosterUsesTheShadeView() {
        assertFalse(code("domain/engine/PullDashboard.kt").contains("val text"))
        val poster = code("service/RelayPoster.kt")
        assertTrue(poster.contains("v.headline") && poster.contains("v.publicText"))
        assertFalse("no All seen (Q9)", poster.contains("All seen"))
        assertFalse("no icon row (Q9)", poster.contains("notification_dashboard") || poster.contains("DecoratedCustomViewStyle"))
    }

    @Test fun theShadeReadsTheOneSetAndDoesNotClassify() {
        val shade = code("domain/engine/ShadeSummary.kt") + code("domain/engine/Awareness.kt")
        listOf("AttentionPlanner", "AttentionValue", "NeedsYou.count", "PriorityLevel", "dio.").forEach { assertFalse("shade must not use $it", shade.contains(it)) }
        val refresher = code("service/ShadeRefresher.kt")
        assertTrue(refresher.contains("DioWorldModel.homeBands") && refresher.contains("Awareness.of"))
    }

    @Test fun relayExpiryAndReceiversDoNoShadeWork() {
        // The compute is only reachable through the coalescer, never inline in a receiver or per notification.
        val poster = code("service/RelayPoster.kt")
        assertTrue(poster.contains("ShadeCoalescer"))
        assertFalse(poster.contains("shadeProvider?.invoke()") && !poster.contains("coalescer"))
    }
}
