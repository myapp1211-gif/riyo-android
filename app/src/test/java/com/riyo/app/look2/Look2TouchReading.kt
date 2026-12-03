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
import androidx.compose.ui.test.performSemanticsAction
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

    /** True when the window shows less of [n] than its own drawn size (a scroll or window edge cuts it); 131 build. */
    fun clipped(n: SemanticsNode): Boolean =
        n.boundsInWindow.width < n.size.width - 0.5f || n.boundsInWindow.height < n.size.height - 0.5f

    /**
     * MP-L2-4 (Master's named pin, 3 Dec 2026; a measurement-method restatement, not a weakening): a control is small when its
     * FULL drawn size (SemanticsNode.size) is under 48 dp in either direction. Old reading (L2-T4 as built, runs 17 to 26): the
     * window's view of it (boundsInWindow), which counts a 48 dp row cut to 1 dp by a list or window edge as small.
     */
    fun small(n: SemanticsNode, density: Float): Boolean =
        n.size.width < 48f * density - 0.5f || n.size.height < 48f * density - 0.5f

    /** MP-L2-4: a settled page, two unchanged readings in a row (at most 12 steps of 300 ms on the test clock). */
    fun settle(rule: androidx.compose.ui.test.junit4.ComposeTestRule) {
        var last = Look2Effect.shot(rule); var same = 0
        repeat(12) {
            rule.mainClock.advanceTimeBy(300); rule.waitForIdle(); Thread.sleep(150); rule.waitForIdle()
            val now = Look2Effect.shot(rule)
            if (now == last) { if (++same >= 2) return } else { same = 0; last = now }
        }
    }

    private fun byId(rule: androidx.compose.ui.test.junit4.ComposeTestRule, id: Int): SemanticsNode? =
        rule.onAllNodes(SemanticsMatcher("node $id") { it.id == id }, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()

    /**
     * MP-L2-4: the control [id], brought into view before it is read when a list or window edge cuts it. Each scrollable ancestor,
     * nearest first, gets ONE ScrollBy of the distance that puts the control's full drawn box inside that ancestor's visible box
     * (no search loop: performScrollTo ran out of heap in run 26); then the page is settled and the control read again. A control
     * with no scrollable ancestor stays as it is (a cut that cannot be scrolled away stays in the reading). Null when it is gone.
     */
    fun intoView(rule: androidx.compose.ui.test.junit4.ComposeTestRule, id: Int): SemanticsNode? {
        var n = byId(rule, id) ?: return null
        if (!clipped(n)) return n
        val ancestors = generateSequence(n.parent) { it.parent }.filter { it.config.getOrNull(SemanticsActions.ScrollBy) != null }.map { it.id }.toList()
        for (a in ancestors) {
            val view = byId(rule, a)?.boundsInWindow ?: continue
            val left = n.positionInWindow.x; val top = n.positionInWindow.y
            val right = left + n.size.width; val bottom = top + n.size.height
            val dx = when { right > view.right + 0.5f -> right - view.right; left < view.left - 0.5f -> left - view.left; else -> 0f }
            val dy = when { bottom > view.bottom + 0.5f -> bottom - view.bottom; top < view.top - 0.5f -> top - view.top; else -> 0f }
            if (dx == 0f && dy == 0f) continue
            runCatching {
                rule.onNode(SemanticsMatcher("scrollable $a") { it.id == a }, useUnmergedTree = true)
                    .performSemanticsAction(SemanticsActions.ScrollBy) { it(dx, dy) }
            }
            settle(rule)
            n = byId(rule, id) ?: return null
            if (!clipped(n)) return n
        }
        return n
    }

    /**
     * The public reading (c): assertTouchWidthIsEqualTo / assertTouchHeightIsEqualTo with max(48 dp, drawn); returns what disagrees.
     * MP-L2-4: "drawn" is the full drawn size (SemanticsNode.size), as the touch bounds themselves are (unclipped); old reading:
     * boundsInRoot, the part left after a clip, which made a cut 65 dp row "want 48 dp". The 48 dp threshold is unchanged.
     */
    fun touchBoundErrors(rule: androidx.compose.ui.test.junit4.ComposeTestRule, n: SemanticsNode, density: Float): List<String> {
        val i = rule.onNode(SemanticsMatcher("node ${n.id}") { it.id == n.id }, useUnmergedTree = true)
        val w = maxOf(48f, n.size.width / density); val h = maxOf(48f, n.size.height / density)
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

    /** A control's name for tables: its tag, its description and its words, with its drawn size in dp (MP-L2-4: the full drawn size; old: the window's view of it). */
    fun name(n: SemanticsNode, density: Float): String {
        val tag = n.config.getOrNull(SemanticsProperties.TestTag)
        val w = words(n) ?: n.children.firstNotNullOfOrNull { words(it) }
        val b = n.size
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

/**
 * MP-L2-4 (Master's named pin, 3 Dec 2026; a measurement-method restatement, not a weakening): L2-T4's coverage (a), touch
 * reading (c) and frozen shortfalls, read the same way by the test and by the base recorder (Look2BaseTouchRecorder, run on the
 * base 92cdfc88). Only the reading method changed: a settled page; the full drawn size; a control cut by an edge brought into view
 * before it is read. The 48 dp threshold and every limit are as before. Old method (runs 17 to 26): each Look 1 page read in
 * sequence straight after it opened, unsettled, by the window's view of each control.
 */
internal object Look2Coverage {
    /** One page's reading: its small controls (names with full drawn size), the (c) disagreements, and the controls an edge had cut. */
    data class Page(val small: List<String>, val errors: List<String>, val broughtIntoView: List<String>)

    /** A fresh, settled page: a frozen page first, so the Look 1 page is composed anew (nav.external is singleTop). */
    fun fresh(rule: com.riyo.app.look1.Look1Rule, r: String) {
        com.riyo.app.look1.Look1App.open(rule, Routes.HISTORY) { com.riyo.app.look1.Look1App.frozenShown(rule) }
        com.riyo.app.look1.Look1App.open(rule, r) { com.riyo.app.look1.Look1App.look1Shown(rule) }
        Look2Touch.settle(rule)
    }

    /** (a) and (c) on the page now shown: small by full drawn size; each one brought into view, then the touch-bounds reading. */
    fun read(rule: com.riyo.app.look1.Look1Rule, d: Float): Page {
        val small = Look2Touch.controls(rule).filter { Look2Touch.small(it, d) }
        val names = small.map { Look2Effect.name(it, d) }
        val errors = mutableListOf<String>(); val moved = mutableListOf<String>()
        small.forEach { s ->
            val wasCut = Look2Touch.clipped(s)
            val n = Look2Touch.intoView(rule, s.id) ?: run { errors += "${Look2Effect.name(s, d)}: gone before it was read"; return@forEach }
            if (wasCut) moved += "${Look2Effect.name(n, d)} (window ${"%.0f".format(s.boundsInWindow.width / d)}x${"%.0f".format(s.boundsInWindow.height / d)}" +
                " -> ${"%.0f".format(n.boundsInWindow.width / d)}x${"%.0f".format(n.boundsInWindow.height / d)})"
            Look2Touch.touchBoundErrors(rule, n, d).forEach { errors += "${n.config.getOrNull(SemanticsProperties.ContentDescription)}: $it" }
        }
        return Page(names, errors, moved)
    }

    /** The frozen routes' shortfalls: each page opened and settled; every control brought into view, then read. */
    fun frozen(rule: com.riyo.app.look1.Look1Rule, d: Float): List<String> = com.riyo.app.look1.Look1App.frozenSample().flatMap { r ->
        com.riyo.app.look1.Look1App.open(rule, r) { com.riyo.app.look1.Look1App.frozenShown(rule) }
        frozenPage(rule, r, d)
    }.sorted()

    /** One frozen page, just opened: settled, then each control brought into view and read. */
    fun frozenPage(rule: com.riyo.app.look1.Look1Rule, r: String, d: Float): List<String> {
        Look2Touch.settle(rule)
        return Look2Touch.controls(rule).map { it.id }.flatMap { id ->
            val n = Look2Touch.intoView(rule, id) ?: return@flatMap emptyList()
            Look2Touch.touchBoundErrors(rule, n, d).map { "$r: $it" }
        }
    }
}

/**
 * MP-L2-6 (2) (Master's named pin, 3 Dec 2026): Compose's own hit test at a window point, read through its internal API by
 * reflection (LayoutNode.hitTest on the root, Compose 1.7.5 as pinned by the BOM): the pointer-input nodes the tap reaches,
 * outermost first, each as "ClassName@semanticsId" of its layout node. The last one is where the tap lands. Test only.
 */
internal object Look2HitPath {
    fun of(rule: androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>, p: Offset): List<String> {
        fun find(v: android.view.View): android.view.View? {
            if (v.javaClass.simpleName == "AndroidComposeView") return v
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
            return null
        }
        val view = find(rule.activity.window.decorView) ?: error("no AndroidComposeView")
        val loc = IntArray(2); view.getLocationInWindow(loc)
        val root = view.javaClass.getMethod("getRoot").invoke(view)!!
        val result = Class.forName("androidx.compose.ui.node.HitTestResult").getConstructor().newInstance()
        val x = p.x - loc[0]; val y = p.y - loc[1]
        val packed = (x.toRawBits().toLong() shl 32) or (y.toRawBits().toLong() and 0xFFFFFFFFL)
        root.javaClass.methods.first { it.name.startsWith("hitTest-") && !it.name.contains("default") }.invoke(root, packed, result, true, true)
        @Suppress("UNCHECKED_CAST") val list = result as List<Any>
        return list.map { node ->
            val coord = node.javaClass.getMethod("getCoordinator\$ui_release").invoke(node)
            val ln = coord?.javaClass?.getMethod("getLayoutNode")?.invoke(coord)
            "${node.javaClass.simpleName}@${ln?.javaClass?.getMethod("getSemanticsId")?.invoke(ln)}"
        }
    }
}
