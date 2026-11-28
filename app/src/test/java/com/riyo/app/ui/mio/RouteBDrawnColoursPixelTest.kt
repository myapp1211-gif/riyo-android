package com.riyo.app.ui.mio

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.domain.mio.recurring.RecurringInterval
import com.riyo.app.domain.mio.recurring.RecurringStrings
import com.riyo.app.domain.mio.recurring.RecurringTestKit
import com.riyo.app.domain.mio.recurring.RecurringViews
import com.riyo.app.domain.mio.recurring.RouteBWords
import com.riyo.app.ui.design.RiyoAmbient
import com.riyo.app.ui.mio.recurring.KeepSheetContent
import com.riyo.app.ui.mio.recurring.RemoveAllSheetContent
import com.riyo.app.ui.mio.recurring.SubscriptionDetailContent
import com.riyo.app.ui.screens.DeleteHistoryConfirm
import com.riyo.app.ui.theme.LightRiyoColors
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
import java.io.File

/**
 * The colours the fix-and-screens re-check (sha256 4b016a1e...) found wrong or unpinned, read from the drawn pixels (Robolectric's
 * native graphics; the window is drawn into a bitmap, as Look1PixelSupport does): C-1 (Delete history's "Delete" dims while
 * deleting, drawing R3 S-15 records V-20 "buttons dimmed"), M-8 (the Detail's Remove is in the error colour, A-6), and M-17 ("Keep
 * this" is the drawn filled button; Remove all is a danger action that dims with the others while it is busy). Each has its
 * negative control: the same composable in the other state, or a neighbouring button.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h2400dp-xxhdpi")
class RouteBDrawnColoursPixelTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val k = RecurringTestKit
    private val error = LightRiyoColors.error.toArgb()
    private val primary = LightRiyoColors.primary.toArgb()

    @Before fun still() { RiyoAmbient.enabled = false }
    @After fun restore() { RiyoAmbient.enabled = true }

    private fun capture(): Bitmap {
        compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle()
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        return bmp
    }

    private fun near(a: Int, b: Int, tol: Int = 36) = intArrayOf(16, 8, 0).all { s -> kotlin.math.abs(((a shr s) and 255) - ((b shr s) and 255)) <= tol }

    /** How many pixels inside [r] are close to [colour]. */
    private fun count(b: Bitmap, r: Rect, colour: Int): Int {
        var n = 0
        for (y in r.top.toInt().coerceAtLeast(0) until r.bottom.toInt().coerceAtMost(b.height))
            for (x in r.left.toInt().coerceAtLeast(0) until r.right.toInt().coerceAtMost(b.width)) if (near(b.getPixel(x, y), colour)) n++
        return n
    }

    private fun bounds(t: String, within: String? = null): Rect {
        val m = if (within == null) hasText(t) else hasText(t) and hasAnyAncestor(hasTestTag(within))
        return compose.onNode(m, useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
    }

    @Test fun c1_deleteHistorysDelete_isInTheErrorColourWhenItCanBePressed_andDimmedWhileDeleting() {
        compose.setContent {
            RiyoTheme(dark = false) {
                Column {
                    Box(Modifier.testTag("on")) { DeleteHistoryConfirm(enabled = true) {} }
                    Box(Modifier.testTag("off")) { DeleteHistoryConfirm(enabled = false) {} }
                }
            }
        }
        val b = capture()
        val on = count(b, bounds("Delete", "on"), error)
        val off = count(b, bounds("Delete", "off"), error)
        println("C-1 Delete: error-coloured pixels enabled $on, disabled $off")
        assertTrue("enabled: the label is in the error colour (negative control)", on > 20)
        assertEquals("disabled: no pixel of the label is full-strength error colour (V-20, dimmed)", 0, off)
        // The dialog uses it, with Delete disabled while deleting, and no colour set on the Text itself.
        val src = File(listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }, "com/riyo/app/ui/screens/PrivacyCenterScreen.kt").readText()
        val dialog = src.substringAfter("if (confirm == \"history\") {").substringBefore("confirm?.takeIf")
        assertTrue(dialog.contains("DeleteHistoryConfirm(enabled = !deleting)"))
        assertFalse(dialog.contains("Text(\"Delete\", color"))
    }

    @Test fun m8_theDetailsRemoveIsInTheErrorColour_andEditIsNot() {
        val d = RecurringViews.detail(k.monthly23(), 1, 1, k.d(2026, 11, 30), null, k.CFG, emptyList(), emptyList(), ShowAmounts.DEFAULT)
        compose.setContent { RiyoTheme(dark = false) { SubscriptionDetailContent(d, ShowAmounts.DEFAULT, {}, {}, {}, {}, {}, {}, {}) } }
        val b = capture()
        val remove = count(b, bounds(RecurringStrings.REMOVE, "detail-actions"), error)
        val edit = count(b, bounds(RouteBWords.t("W-44"), "detail-actions"), error)
        println("M-8 Remove: error-coloured pixels $remove; Edit $edit")
        assertTrue("Remove is in the error colour (A-6)", remove > 20)
        assertEquals("negative control: Edit is not", 0, edit)
    }

    @Test fun m17_keepThisIsTheFilledButton_andNotNowIsNot() {
        compose.setContent { RiyoTheme(dark = false) { KeepSheetContent("Streamflix", "₹499", {}, {}, interval = RecurringInterval.MONTHLY) } }
        val b = capture()
        fun fill(t: String): Int {
            val r = compose.onNode(hasText(t) and hasClickAction()).fetchSemanticsNode().boundsInWindow
            return b.getPixel((r.left + with(compose.density) { 10f * density }).toInt(), ((r.top + r.bottom) / 2).toInt())
        }
        assertTrue("Keep this is filled with the primary colour (V-35)", near(fill(RouteBWords.t("W-41", "keep")), primary))
        assertFalse("negative control: Not now is not filled", near(fill(RouteBWords.t("W-41", "later")), primary))
    }

    @Test fun m17_removeAllIsADangerAction_inTheErrorColour_whichDimsWhileBusy() {
        compose.setContent {
            RiyoTheme(dark = false) {
                Column {
                    Box(Modifier.testTag("idle")) { RemoveAllSheetContent({}, {}) }
                    Box(Modifier.testTag("busy")) { RemoveAllSheetContent({}, {}, busy = true) }
                }
            }
        }
        val b = capture()
        val idle = count(b, bounds(RouteBWords.t("W-47", "remove"), "idle"), error)
        val busy = count(b, bounds(RouteBWords.t("W-47", "remove"), "busy"), error)
        val cancel = count(b, bounds(RouteBWords.t("W-47", "cancel"), "idle"), error)
        println("M-17 Remove all: error-coloured pixels idle $idle, busy $busy; Cancel $cancel")
        assertTrue(idle > 20); assertEquals("dims while busy", 0, busy); assertEquals("Cancel is not a danger action", 0, cancel)
    }
}
