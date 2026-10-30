package com.riyo.app.ui

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp

/** Riyo's glyph (top right of every world) → the notification Centre, presented as the Dio Centre (EN-07). */
fun ComposeTestRule.openCentre() {
    onAllNodes(hasContentDescription("Riyo Centre", substring = true)).onFirst().performClick()
    mainClock.advanceTimeBy(1_500)
    runCatching { waitUntil(10_000) { onAllNodes(hasText("Dio Centre")).fetchSemanticsNodes().isNotEmpty() && onAllNodes(hasText("More")).fetchSemanticsNodes().isNotEmpty() } }   // the Centre has loaded
}

/** A row in the Centre (History, What Riyo learned, Rules, Modes, Settings…). */
fun ComposeTestRule.centreRow(label: String) {
    // History, What Riyo learned, Rules, Modes and Settings live one level down, under More (the Centre itself is about notifications).
    if (onAllNodes(hasText(label)).fetchSemanticsNodes().isEmpty() && onAllNodes(hasText("More")).fetchSemanticsNodes().isNotEmpty()) {
        onAllNodes(hasText("More")).onFirst().performClick()
        mainClock.advanceTimeBy(1_500)
    }
    // Scroll the Centre's list until the row is composed (a lazy list only builds what is near the screen).
    repeat(12) {
        if (onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty()) return@repeat
        runCatching { onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).onFirst().performTouchInput { swipeUp() } }
        mainClock.advanceTimeBy(600)
    }
    runCatching { onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).onFirst().performScrollToNode(hasText(label)) }
    onAllNodes(hasText(label)).onFirst().performClick()
    mainClock.advanceTimeBy(1_500)
}

/** Settings, the way a person reaches it now: the glyph, then Settings in the Centre. */
fun ComposeTestRule.openSettings() { openCentre(); centreRow("Settings") }
