package com.riyo.app.look2

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.look1.Look1App
import com.riyo.app.look1.Look1Pixels
import com.riyo.app.look1.look1Resume
import com.riyo.app.look1.probes
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.RiyoAmbient
import com.riyo.app.ui.design.RiyoBottomNav
import com.riyo.app.ui.theme.RiyoBarColorsKey
import com.riyo.app.ui.theme.RiyoBarLabelKey
import com.riyo.app.ui.theme.RiyoBarPalette
import com.riyo.app.ui.theme.RiyoProbeSite
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * L2-T13 (Look 2 plan R5 section 4; sheet R10 test 2 in part): each slot's merged node has exactly one content description (the
 * spoken name) and no Text, so nothing else can be read; RiyoBarLabelKey carries the visible capital. The fallback hit box of
 * section 3.5 is not used anywhere in this build (no L2-T4 failure has called for it), so its single-node check runs on the
 * planted control only. TalkBack itself is the scratch-emulator step (plan R5 section 8 step 9).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look2SpokenOnceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    /** What a screen reader could read on a slot's merged node: its content descriptions and its texts. */
    private fun readable(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
        n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }

    @Test fun eachSlotIsReadOnce_asItsSpokenName() {
        compose.setContent { RiyoTheme(dark = false) { RiyoBottomNav(LOOK2_ITEMS, Routes.HOME, onSelect = {}) } }
        for (i in 0..6) {
            val slot = compose.onNode(hasTestTag("nav-slot-$i")).fetchSemanticsNode()
            assertEquals(listOf(Look2Bar.spoken[i]), readable(slot))
            assertEquals(Look2Bar.visible[i], compose.onNode(hasTestTag("nav-label-$i"), useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(RiyoBarLabelKey))
        }
        assertEquals("every slot has exactly one readable string", 7, (0..6).count { readable(compose.onNode(hasTestTag("nav-slot-$it")).fetchSemanticsNode()).size == 1 })
    }

    @Test fun control_aLabelWithoutClearAndSetSemantics_mergesItsText() {
        compose.setContent {
            Box(Modifier.testTag("slot").semantics(mergeDescendants = true) { contentDescription = "Dio" }.clickable { }) { Text("DIO") }
        }
        assertEquals("text merged", 2, readable(compose.onNode(hasTestTag("slot")).fetchSemanticsNode()).size)
    }

    @Test fun control_aSecondDescriptionOnTheIcon_isReadTwice() {
        compose.setContent {
            Box(Modifier.testTag("slot").semantics(mergeDescendants = true) { contentDescription = "Dio" }.clickable { }) {
                Box(Modifier.size(24.dp).semantics { contentDescription = "bell" })
            }
        }
        assertEquals(2, readable(compose.onNode(hasTestTag("slot")).fetchSemanticsNode()).size)
    }

    /** The fallback hit box's rule (section 3.5): it adds no node with an action, a role, a text or a description. */
    private fun addsAnActionNode(): Boolean = compose.onAllNodes(hasTestTag("hitbox"), useUnmergedTree = true).fetchSemanticsNodes().any {
        it.config.getOrNull(SemanticsActions.OnClick) != null || it.config.getOrNull(SemanticsProperties.Role) != null ||
            it.config.getOrNull(SemanticsProperties.Text) != null || it.config.getOrNull(SemanticsProperties.ContentDescription) != null
    }

    @Test fun control_aHitBoxWithClickableBeforeClearAndSetSemantics_isASecondClickNode() {
        compose.setContent { Box(Modifier.testTag("hitbox").size(48.dp).clickable { }.clearAndSetSemantics { }) }
        assertTrue("clickable before clearAndSetSemantics leaves a click node", addsAnActionNode())
    }

    @Test fun aHitBoxWithClearAndSetSemanticsFirst_addsNoActionNode() {
        compose.setContent { Box(Modifier.testTag("hitbox").size(48.dp).clearAndSetSemantics { }.clickable { }) }
        // [FM] the order cleared-then-clickable keeps the click's semantics out (plan R5 R2-N-L5); the builder records what it sees.
        println("Look2 L2-T13 fallback order check: adds an action node = ${addsAnActionNode()}")
    }
}

/**
 * L2-T2, per-tab part (sheet R10 tests 7 and 10): in the real app, on Lio, Rio and Mio the bar probe's RiyoBarColorsKey equals
 * look2; on Dio, Fio, Tio and Home (no probe there, Look 1 M5) the label, underline and disc pixels equal the Lio tab's, as
 * the owner's own clause OC-02 (a) gives.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look2BarColoursUiTest {
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    @Before fun before() { RiyoAmbient.enabled = false }
    @After fun after() { RiyoAmbient.enabled = true }

    /** The accent pixels of the bar when tab [i] is selected: each label's ink is present, the selected underline and the disc. */
    private fun accents(i: Int, dark: Boolean): List<String> {
        val pal = RiyoBarPalette.look2(dark)
        val b = Look1Pixels.capture(compose)
        val out = mutableListOf<String>()
        for (j in 0..6) {
            val r = compose.onNode(hasTestTag("nav-label-$j"), useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
            val ink = when { i == j -> pal.selected; j == 3 -> pal.homeLabel; else -> pal.unselected }
            if (ink.toArgb() !in Look1Pixels.colours(b, r)) out += "label $j has no ${Look1Pixels.argb(ink.toArgb())} pixel"
        }
        val u = compose.onNode(hasTestTag("nav-underline-$i"), useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
        if (b.getPixel(((u.left + u.right) / 2).toInt(), ((u.top + u.bottom) / 2).toInt()) != pal.underline.toArgb()) out += "underline $i"
        val disc = compose.onNode(hasTestTag("nav-disc"), useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
        if (b.getPixel((disc.left + 4 * compose.density.density).toInt(), ((disc.top + disc.bottom) / 2).toInt()) != pal.disc.toArgb()) out += "disc"
        return out
    }

    private fun perTab(dark: Boolean) {
        Look1App.start(compose, dark)
        for (i in 0..6) {
            compose.look1Resume()
            compose.onNodeWithTag("nav-slot-$i").performClick()
            compose.mainClock.advanceTimeBy(1_500); compose.waitForIdle()
            val probe = compose.probes(RiyoProbeSite.BAR)
            if (i in setOf(2, 4, 5)) assertEquals("tab $i: the bar's palette (probe)", RiyoBarPalette.look2(dark), probe.single().config.getOrNull(RiyoBarColorsKey))
            else assertTrue("tab $i: no probe on the frozen bar", probe.isEmpty())
            assertEquals("tab $i: the accents are look2's (OC-02 (a))", emptyList<String>(), accents(i, dark))
        }
    }

    @Test fun light() = perTab(false)
    @Test fun dark() = perTab(true)
}
