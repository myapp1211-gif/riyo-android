package com.riyo.app.look2

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riyo.app.look1.Look1Pixels
import com.riyo.app.ui.Routes
import com.riyo.app.ui.design.RiyoAmbient
import com.riyo.app.ui.design.RiyoBottomNav
import com.riyo.app.ui.design.RiyoLucide
import com.riyo.app.ui.design.RiyoNavItem
import com.riyo.app.ui.theme.RiyoBarLabelKey
import com.riyo.app.ui.theme.RiyoBarPalette
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The seven Look 2 items, as ui/RiyoApp.kt's topLevel (private there); Look2BarRoutesTest's source check pins the copy. */
internal val LOOK2_ITEMS = listOf(
    RiyoNavItem(Routes.SPIO, "DIO", RiyoLucide.BellRing, spoken = "Dio"), RiyoNavItem(Routes.SRIO, "FIO", RiyoLucide.Focus, spoken = "Fio"),
    RiyoNavItem(Routes.LIO, "LIO", RiyoLucide.Sun, spoken = "Lio"), RiyoNavItem(Routes.HOME, "Home", RiyoLucide.House, spoken = "Home"),
    RiyoNavItem(Routes.MIO, "MIO", RiyoLucide.Wallet, spoken = "Mio"), RiyoNavItem(Routes.RIO, "RIO", RiyoLucide.Users, spoken = "Rio"),
    RiyoNavItem(Routes.TRIO, "TIO", RiyoLucide.Network, spoken = "Tio"))

/**
 * L2-T1 (Look 2 plan R5 section 4; sheet R10 test 2): the bar's sizes, labels, height rule, large text, semantics, underline,
 * pressed states and no ripple, with planted wrong bars as negative controls. The bar is composed in a host that offers it
 * 600 dp of height with loose constraints, as a Scaffold bottomBar does (R2-N-M1).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look2BarTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @Before fun before() { RiyoAmbient.enabled = false }
    @After fun after() { RiyoAmbient.enabled = true }

    private val d get() = compose.density.density

    /** A loose 600 dp host with the bar at its foot, at [fontScale]. */
    private fun host(fontScale: Float = 1f, selected: String = Routes.LIO, bar: @Composable () -> Unit = {
        RiyoBottomNav(LOOK2_ITEMS, selected, onSelect = {})
    }) {
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                RiyoTheme(dark = false) {
                    Box(Modifier.fillMaxWidth().height(600.dp).background(Color.White).testTag("host"), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.wrapContentHeight(unbounded = false)) { bar() }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    /** The size checks, as one checker the controls also run; returns what is wrong. */
    private fun sizeErrors(): List<String> {
        val out = mutableListOf<String>()
        fun near(what: String, got: Float, wantDp: Float) { if (kotlin.math.abs(got - wantDp * d) > 1f) out += "$what ${got / d} dp, wants $wantDp" }
        val row = bounds("nav-row")
        near("row height", row.height, 70f)
        for (i in 0..6) {
            near("slot $i height (the whole slot is the target)", bounds("nav-slot-$i").height, row.height / d)
            val icon = bounds("nav-icon-$i"); near("icon $i width", icon.width, 24f); near("icon $i height", icon.height, 24f)
            if (i == 3) { val disc = bounds("nav-disc"); near("disc width", disc.width, 40f); near("disc height", disc.height, 40f) }
            else { val pill = bounds("nav-pill-$i"); near("pill $i width", pill.width, 48f); near("pill $i height", pill.height, 34f) }
            val label = bounds("nav-label-$i"); near("label $i height (the 15 sp line)", label.height, 15f)
            val u = bounds("nav-underline-$i"); near("underline $i width", u.width, 18f); near("underline $i height", u.height, 2f)
            near("underline $i is 3 dp below the label", u.top - label.bottom, 3f)
        }
        val underlined = (0..6).count { i ->
            val b = Look1Pixels.capture(compose); val u = bounds("nav-underline-$i")
            b.getPixel(((u.left + u.right) / 2).toInt(), ((u.top + u.bottom) / 2).toInt()) == RiyoBarPalette.look2(false).underline.toArgb()
        }
        if (underlined != 1) out += "$underlined underlines are coloured, wants 1"
        return out
    }

    @Test fun sizes_atFontScale1_inALoose600dpHost() {
        host()
        assertEquals(emptyList<String>(), sizeErrors())
        assertTrue("the row is well under the host", bounds("nav-row").height < 600 * d - 100)
    }

    @Test fun labels_areTheCapitals_ofTheMeasuredWidth_andTheirTextIsCleared() {
        host()
        for (i in 0..6) {
            val n = compose.onNode(hasTestTag("nav-label-$i"), useUnmergedTree = true).fetchSemanticsNode()
            assertEquals(Look2Bar.visible[i], n.config.getOrNull(RiyoBarLabelKey))
            assertEquals("the label's text is cleared from semantics", null, n.config.getOrNull(SemanticsProperties.Text))
            val bold = i == 2 // LIO selected
            assertEquals("label $i width", Look2Text.labelWidthPx(Look2Bar.visible[i], bold, d).toFloat(), n.boundsInRoot.width, 1f)
        }
    }

    /** Large text (Master's Q-N3 (a)): the row is 6 + 40 + 2 + the label's line + 3 + 2 dp (at least 70), every label inside it. */
    private fun largeTextErrors(scale: Float): List<String> {
        val out = mutableListOf<String>()
        val row = bounds("nav-row")
        // The label's line is 15 sp at [scale], converted as Compose converts it (Android's non-linear font scaling above 1.03).
        val line = with(Density(d, scale)) { 15.sp.toDp().value }
        val want = (6 + 40 + 2 + line + 3 + 2).coerceAtLeast(70f) * d
        if (kotlin.math.abs(row.height - want) > 1.5f) out += "row ${row.height / d} dp at $scale, wants ${want / d}"
        for (i in 0..6) { val l = bounds("nav-label-$i"); if (l.top < row.top - 1 || l.bottom > row.bottom + 1) out += "label $i clipped at $scale" }
        if (row.height >= 600 * d - 100) out += "the row fills the host"
        return out
    }

    // One composition per test (a second setContent throws), so each font scale is its own test.
    @Test fun largeText_1_3_growsOnlyAsTheLabelNeeds() { host(1.3f); assertEquals(emptyList<String>(), largeTextErrors(1.3f)) }
    @Test fun largeText_2_0_growsOnlyAsTheLabelNeeds() { host(2.0f); assertEquals(emptyList<String>(), largeTextErrors(2.0f)) }

    @Test fun semantics_oneTabNodePerSlot_spokenOnce_oneSelected() {
        host()
        var selected = 0
        for (i in 0..6) {
            val n = compose.onNode(hasTestTag("nav-slot-$i")).fetchSemanticsNode()
            assertEquals(androidx.compose.ui.semantics.Role.Tab, n.config.getOrNull(SemanticsProperties.Role))
            assertEquals(listOf(Look2Bar.spoken[i]), n.config.getOrNull(SemanticsProperties.ContentDescription))
            assertEquals("no visible label text merges into the slot", null, n.config.getOrNull(SemanticsProperties.Text))
            if (n.config.getOrNull(SemanticsProperties.Selected) == true) selected++
        }
        assertEquals(1, selected)
        compose.onNodeWithTag("nav-slot-2").assertIsSelected()
    }

    @Test fun pressed_pillAndDisc_andNoRipple() {
        host()
        val pal = RiyoBarPalette.look2(false)
        val pill = bounds("nav-pill-1")
        compose.onNodeWithTag("nav-slot-1").performTouchInput { down(center) }
        compose.waitForIdle()
        var b = Look1Pixels.capture(compose)
        assertEquals("pressed pill fill", pal.pressedPill.toArgb(), b.getPixel((pill.left + 3 * d).toInt(), ((pill.top + pill.bottom) / 2).toInt()))
        // No ripple: outside the pill, inside the slot, the ground is untouched.
        val slot = bounds("nav-slot-1")
        // The host's bar sits on RiyoTheme's (frozen, TODAY) page colour.
        assertEquals("no ripple outside the pill", com.riyo.app.ui.theme.LightRiyoColors.background.toArgb(), b.getPixel(((slot.left + slot.right) / 2).toInt(), (slot.bottom - 2 * d).toInt()))
        compose.onNodeWithTag("nav-slot-1").performTouchInput { up() }
        val disc = bounds("nav-disc")
        compose.onNodeWithTag("nav-slot-3").performTouchInput { down(center) }
        compose.waitForIdle()
        b = Look1Pixels.capture(compose)
        assertEquals("pressed disc", pal.pressedDisc.toArgb(), b.getPixel((disc.left + 4 * d).toInt(), ((disc.top + disc.bottom) / 2).toInt()))
        compose.onNodeWithTag("nav-slot-3").performTouchInput { up() }
    }

    // ------------------------------------------------------------------ negative controls: planted wrong bars

    /** A planted bar with the same tags and the given faults. */
    @Composable
    private fun Planted(icon: Float = 24f, label: Float = 12f, disc: Float = 40f, underlines: Int = 1, fixed70: Boolean = false, noIntrinsic: Boolean = false, tagOnText: Boolean = false) {
        Row(Modifier.fillMaxWidth().testTag("nav-row").then(when {
            fixed70 -> Modifier.height(70.dp)
            noIntrinsic -> Modifier.heightIn(min = 70.dp)
            else -> Modifier.heightIn(min = 70.dp).height(androidx.compose.foundation.layout.IntrinsicSize.Min)
        })) {
            for (i in 0..6) Column(Modifier.weight(1f).fillMaxHeight().testTag("nav-slot-$i"), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.androidxPadTop(6).height(40.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (i == 3) Box(Modifier.testTag("nav-disc").size(disc.dp)) { Box(Modifier.testTag("nav-icon-$i").size(icon.dp)) }
                    else Box(Modifier.testTag("nav-pill-$i").size(48.dp, 34.dp)) { Box(Modifier.testTag("nav-icon-$i").size(icon.dp)) }
                }
                Spacer(Modifier.height(2.dp))
                // The planted label is built as the real one (a box of its line, the text centred in it) at [label] sp on a 1.25
                // line, so only its size differs.
                val line = with(androidx.compose.ui.platform.LocalDensity.current) { (label * 1.25f).sp.toDp() }
                // [tagOnText]: the tag sits on the text, whose semantics are NOT cleared (control_aLabelWhoseTextIsNotCleared).
                Box(Modifier.height(line).then(if (tagOnText) Modifier else Modifier.testTag("nav-label-$i")), contentAlignment = Alignment.Center) {
                    Text("X", style = com.riyo.app.ui.theme.RiyoType.navLabel.copy(fontSize = label.sp, lineHeight = (label * 1.25f).sp), maxLines = 1,
                        modifier = Modifier.wrapContentHeight(unbounded = true).then(if (tagOnText) Modifier.testTag("nav-label-$i") else Modifier))
                }
                Box(Modifier.androidxPadTop(3).size(18.dp, 2.dp).testTag("nav-underline-$i")
                    .background(if (i < underlines) RiyoBarPalette.look2(false).underline else Color.Transparent))
            }
        }
    }

    @Test fun control_20dpIcons_fail() { host { Planted(icon = 20f) }; assertTrue(sizeErrors().any { it.startsWith("icon") }) }
    @Test fun control_10_5spLabels_fail() { host { Planted(label = 10.5f) }; assertTrue(sizeErrors().any { it.startsWith("label") }) }
    @Test fun control_a36dpDisc_fails() { host { Planted(disc = 36f) }; assertTrue(sizeErrors().any { it.startsWith("disc") }) }
    @Test fun control_twoUnderlines_fail() { host { Planted(underlines = 2) }; assertTrue(sizeErrors().any { it.contains("underlines are coloured") }) }

    @Test fun control_aFixed70dpBar_failsLargeTextAt1_3() {
        host(1.3f) { Planted(fixed70 = true) }
        assertTrue(largeTextErrors(1.3f).isNotEmpty())
    }

    @Test fun control_heightInWithoutIntrinsicMin_fillsTheHost() {
        host { Planted(noIntrinsic = true) }
        assertTrue("heightIn(min = 70.dp) alone takes the loose host's height", bounds("nav-row").height > 100 * d)
    }

    @Test fun control_aLabelWhoseTextIsNotCleared_isReadTwice() {
        host { Planted(tagOnText = true) }
        val n = compose.onNode(hasTestTag("nav-label-0"), useUnmergedTree = true).fetchSemanticsNode()
        assertTrue("an uncleared label carries its text", n.config.getOrNull(SemanticsProperties.Text) != null)
    }
}

private fun Modifier.androidxPadTop(dp: Int): Modifier = this.then(Modifier.padding(top = dp.dp))
