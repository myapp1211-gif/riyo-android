package com.riyo.app.look2

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.riyo.app.ui.Routes

/*
 * L2-T4's readings (Look 2 plan R5 section 4 and section 3.5), in one file that uses only APIs the Look 2 base (92cdfc88) has, so
 * the base recorder (Look2BaseTouchRecorder) and the test read controls, touch bounds, route patterns and tap effects with the
 * same code. Look2Touch and Look2Routes are moved here unchanged from Look2TouchAreaScanTest.kt and Look2BarRoutesTest.kt.
 */

internal object Look2Touch {
    /** The checker on one composed host: which of [tags] a tap at [points] (window px) reaches, through real hit testing. */
    fun reaches(rule: androidx.compose.ui.test.junit4.ComposeTestRule, hits: MutableList<String>, at: Offset): String? {
        hits.clear()
        rule.onRoot().performTouchInput { click(at) }
        rule.waitForIdle()
        return hits.singleOrNull()
    }

    /** w = (48 - drawn) / 2 per side (0 when drawn is 48 or more). */
    fun widening(drawnPx: Float, density: Float): Float = ((48f * density - drawnPx) / 2f).coerceAtLeast(0f)

    /** Every unmerged node with a click, toggle or select action. */
    fun controls(rule: androidx.compose.ui.test.junit4.ComposeTestRule): List<SemanticsNode> =
        rule.onAllNodes(SemanticsMatcher("control") { n ->
            n.config.getOrNull(SemanticsActions.OnClick) != null || n.config.getOrNull(SemanticsProperties.ToggleableState) != null ||
                n.config.getOrNull(SemanticsProperties.Selected) != null
        }, useUnmergedTree = true).fetchSemanticsNodes().filter { it.boundsInWindow.width > 0f && it.boundsInWindow.height > 0f }

    /** The public reading (c): assertTouchWidthIsEqualTo / assertTouchHeightIsEqualTo with max(48 dp, drawn); returns what disagrees. */
    fun touchBoundErrors(rule: androidx.compose.ui.test.junit4.ComposeTestRule, n: SemanticsNode, density: Float): List<String> {
        val i = rule.onNode(SemanticsMatcher("node ${n.id}") { it.id == n.id }, useUnmergedTree = true)
        val w = maxOf(48f, n.boundsInRoot.width / density); val h = maxOf(48f, n.boundsInRoot.height / density)
        val out = mutableListOf<String>()
        runCatching { i.assertTouchWidthIsEqualTo(w.dp) }.onFailure { out += "touch width, wants $w dp" }
        runCatching { i.assertTouchHeightIsEqualTo(h.dp) }.onFailure { out += "touch height, wants $h dp" }
        return out
    }
}

/** A sample route's pattern (the Routes constant it was built from), for the classification checks. */
internal object Look2Routes {
    private val patterns = listOf(Routes.PERSON, Routes.LIO_COLLECTION, Routes.LIO_PERIOD, Routes.RIO_CIRCLE, Routes.MIO_RECORD, Routes.MIO_ADD,
        Routes.MIO_PAYMENT, Routes.MIO_EDIT, Routes.SETTINGS_SECTION)

    private fun matches(pattern: String, route: String): Boolean {
        val re = pattern.split(Regex("""\{[^}]+\}""")).joinToString("[^/?]+") { Regex.escape(it) }
        return Regex("^$re$").matches(route)
    }

    /** The Routes pattern a concrete sample route was built from; a route with no argument is its own pattern. */
    fun patternOf(route: String): String = patterns.firstOrNull { matches(it, route) } ?: route
}

/**
 * L2-T4 (d)'s observed effect of one tap (plan R5: "an observed effect (a route change, a toggle or selected change, a sheet or
 * dialog opening)"): a probe name when a riyoPressable control fired; otherwise the controls whose toggle, selected or focused
 * state changed; otherwise the merged tree's words that appeared and went (a route change, a sheet or a dialog); otherwise none.
 */
internal object Look2Effect {
    data class Shot(val entries: Map<String, Int>, val states: Map<String, String>)

    private fun words(n: SemanticsNode): String? {
        val t = n.config.getOrNull(SemanticsProperties.Text)?.joinToString("/") { it.text }
        val d = n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("/")
        val p = n.config.getOrNull(SemanticsProperties.PaneTitle)
        return if (t == null && d == null && p == null) null else "${t.orEmpty()}|${d.orEmpty()}|${p.orEmpty()}"
    }

    /** A control's name for tables: its tag, its description and its words, with its drawn size in dp. */
    fun name(n: SemanticsNode, density: Float): String {
        val tag = n.config.getOrNull(SemanticsProperties.TestTag)
        val w = words(n) ?: n.children.firstNotNullOfOrNull { words(it) }
        val b = n.boundsInWindow
        return "${tag ?: "-"} ${w ?: "-"} ${"%.0f".format(b.width / density)}x${"%.0f".format(b.height / density)}"
    }

    fun shot(rule: androidx.compose.ui.test.junit4.ComposeTestRule): Shot {
        val nodes = rule.onAllNodes(SemanticsMatcher("any") { true }).fetchSemanticsNodes()
        val entries = nodes.mapNotNull { words(it) }.groupingBy { it }.eachCount()
        val seen = mutableMapOf<String, Int>()
        val states = nodes.mapNotNull { n ->
            val tog = n.config.getOrNull(SemanticsProperties.ToggleableState)
            val sel = n.config.getOrNull(SemanticsProperties.Selected)
            val foc = n.config.getOrNull(SemanticsProperties.Focused)
            if (tog == null && sel == null && foc == null) null else {
                val k = (n.config.getOrNull(SemanticsProperties.TestTag) ?: "") + "/" + (words(n) ?: "")
                val i = seen.merge(k, 1, Int::plus)!!
                "$k#$i" to "t=$tog s=$sel f=$foc"
            }
        }.toMap()
        return Shot(entries, states)
    }

    fun of(before: Shot, after: Shot, probes: List<String>): String {
        if (probes.isNotEmpty()) return "probe " + probes.distinct().joinToString(",")
        val changed = (before.states.keys + after.states.keys).filter { before.states[it] != after.states[it] }.sorted()
        if (changed.isNotEmpty()) return "state " + changed.joinToString(",")
        val added = after.entries.flatMap { (k, v) -> List((v - (before.entries[k] ?: 0)).coerceAtLeast(0)) { k } }.sorted()
        val gone = before.entries.flatMap { (k, v) -> List((v - (after.entries[k] ?: 0)).coerceAtLeast(0)) { k } }.sorted()
        if (added.isEmpty() && gone.isEmpty()) return "none"
        return "tree +${added.size}${added.take(3)} -${gone.size}${gone.take(3)}"
    }
}
