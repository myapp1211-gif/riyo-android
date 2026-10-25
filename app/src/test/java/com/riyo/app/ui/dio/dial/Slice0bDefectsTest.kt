package com.riyo.app.ui.dio.dial

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.riyo.app.domain.engine.dio.world.DioChange
import com.riyo.app.domain.engine.dio.world.DioChangeType
import com.riyo.app.ui.dio.dial.home.LookChanges
import com.riyo.app.ui.dio.dial.home.LookHeader
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.ZoneId

/**
 * UX Slice 0b (commercial review B3, B9c, B10): plain defect fixes that need no new wording. Layout facts are checked on
 * the rendered Dio home parts; the debug-only link is checked on the source, as the other developer-surface scans are.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Slice0bDefectsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val NOW = 1_760_000_000_000L
    private val hour = 3_600_000L

    @Test fun b10_dioTopBarControlsAreAtLeast48dpInBothDirections() {
        compose.setContent {
            RiyoTheme(dark = false) { Column { LookHeader(onCentre = {}, onSearch = {}, onArchive = {}, onInfo = {}, menu = listOf("A" to {})) } }
        }
        listOf("Riyo Centre", "Search your digital world", "Archive", "More Dio options").forEach { d ->
            val b = compose.onNode(hasContentDescription(d)).getUnclippedBoundsInRoot()
            assertTrue("$d is ${b.right - b.left} wide", (b.right - b.left) >= 48.dp)
            assertTrue("$d is ${b.bottom - b.top} high", (b.bottom - b.top) >= 48.dp)
        }
    }

    @Test fun b9c_whatsChangingCardsShowTwoLinesAtNormalFontInsteadOfCuttingAfterOne() {
        val long = DioChange("a", DioChangeType.NEEDS_YOU, "Money debit alert", "Now in Needs me, two more waiting", NOW - hour, "MONEY")
        compose.setContent {
            RiyoTheme(dark = false) { Column { LookChanges(listOf(long), NOW, ZoneId.of("UTC"), {}, {}) } }
        }
        listOf("Money debit alert", "Now in Needs me, two more waiting").forEach { t ->
            val results = ArrayList<TextLayoutResult>()
            val node = compose.onNode(hasText(t)).fetchSemanticsNode()
            node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
            val r = results.first()
            assertTrue("$t uses at most two lines (${r.lineCount})", r.lineCount <= 2)
            assertFalse("$t is not cut off", r.hasVisualOverflow)
        }
    }

    @Test fun b3_theSignedHomeLinkIsOfferedOnlyInDebuggableBuilds() {
        val src = listOf("src/main/java", "app/src/main/java").map { File(it) }.first { it.exists() }
        val calm = File(src, "com/riyo/app/ui/dio/home/CalmHomeScreen.kt").readText()
        assertTrue("the link item is gated by the debuggable flag", calm.contains("if (signedHomeLinkAllowed) item(key = \"show-signed\")"))
        assertTrue(calm.contains("val signedHomeLinkAllowed = com.riyo.app.ui.dio.freeze.isDebuggableBuild("))
        // The link text itself is not reachable from any ungated place in Calm Home.
        assertEquals("only one place draws the link", 1, calm.split("CalmHome.SHOW_SIGNED").size - 1)
    }
}
