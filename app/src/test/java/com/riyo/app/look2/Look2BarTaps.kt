package com.riyo.app.look2

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasText
import com.riyo.app.ui.theme.RiyoBarLabelKey
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performClick

/**
 * Look 2 plan R5 section 5, "one shared change": every bar tap goes by the slot's test tag and its spoken name, never by text.
 * The visible labels are capitals now (OC-09 (a)), so hasText("Lio") no longer finds the bar, and on Home it could find a Home
 * glimpse labelled "Lio" (HomeGlimpsesTest.kt:38) and pass for the wrong reason.
 */
internal object Look2Bar {
    /** The spoken names, slot by slot (OC-10 (a)). */
    val spoken = listOf("Dio", "Fio", "Lio", "Home", "Mio", "Rio", "Tio")
    /** The visible labels, slot by slot (OC-09 (a)). */
    val visible = listOf("DIO", "FIO", "LIO", "Home", "MIO", "RIO", "TIO")

    fun index(label: String): Int = spoken.indexOf(label).also { require(it >= 0) { "not a bar tab: $label" } }

    private fun matcher(label: String) = hasTestTag("nav-slot-${index(label)}") and hasContentDescription(label)

    /** The slot whose spoken name is [label]. */
    fun slot(rule: ComposeTestRule, label: String): SemanticsNodeInteraction = rule.onNode(matcher(label))

    fun shown(rule: ComposeTestRule, label: String): Boolean = rule.onAllNodes(matcher(label)).fetchSemanticsNodes().isNotEmpty()

    /** Waits (bounded) until the slot is composed. */
    fun waitFor(rule: ComposeTestRule, label: String, timeoutMs: Long = 30_000) = rule.waitUntil(timeoutMs) { shown(rule, label) }

    /** Taps the slot after checking its spoken name is [label]. */
    fun tap(rule: ComposeTestRule, label: String) {
        waitFor(rule, label)
        slot(rule, label).assertContentDescriptionEquals(label).performClick()
    }

    /** The seven slots' spoken names, in order (each slot's merged content description). */
    fun spokenNames(rule: ComposeTestRule): List<String> = (0..6).map { i ->
        rule.onNode(hasTestTag("nav-slot-$i")).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString("|")
    }

    /** The seven visible labels, in order, read from the test-only key the label's cleared semantics carry. */
    fun visibleLabels(rule: ComposeTestRule): List<String?> = (0..6).map { i ->
        rule.onNode(hasTestTag("nav-label-$i"), useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(RiyoBarLabelKey)
    }

    /** Which slot is selected (null when none or more than one is). */
    fun selected(rule: ComposeTestRule): Int? = (0..6).filter { i ->
        rule.onNode(hasTestTag("nav-slot-$i")).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == true
    }.singleOrNull()

    /** The bar is composed: all seven slots are present. */
    fun allSlots(rule: ComposeTestRule): Boolean = (0..6).all { i -> rule.onAllNodes(hasTestTag("nav-slot-$i")).fetchSemanticsNodes().isNotEmpty() }

    /** No bar slot is composed. */
    fun noSlots(rule: ComposeTestRule): Boolean = (0..6).all { i -> rule.onAllNodes(hasTestTag("nav-slot-$i")).fetchSemanticsNodes().isEmpty() }

    /** The page sits above the bar: every node with text outside the bar ends at or above the bar row's top (within 1 px). */
    fun pageEndsAboveBar(rule: ComposeTestRule): List<String> {
        val row = rule.onNode(hasTestTag("nav-row"), useUnmergedTree = true).fetchSemanticsNode()
        val top = row.boundsInRoot.top
        val barIds = mutableSetOf<Int>()
        fun mark(n: SemanticsNode) { barIds += n.id; n.children.forEach(::mark) }
        mark(row)
        return rule.onAllNodes(hasText("", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
            .filter { it.id !in barIds && it.boundsInRoot.height > 0f && it.boundsInRoot.bottom > top + 1f }
            .map { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString { it.text } }
    }
}
