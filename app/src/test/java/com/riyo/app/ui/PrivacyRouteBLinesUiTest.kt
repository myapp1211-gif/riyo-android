package com.riyo.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.mio.recurring.RecurringStrings
import com.riyo.app.domain.mio.recurring.RouteBWords
import com.riyo.app.ui.mio.MioUiTestKit
import com.riyo.app.ui.screens.PrivacyCenterScreen
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Mio MB-2 T-17 (plan R5 section 3; spec S-15 and S-16): the Privacy page's Route B lines and the one-step Delete history dialog. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class PrivacyRouteBLinesUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private fun has(t: String) = MioUiTestKit.has(compose, t)
    private lateinit var vm: SettingsViewModel

    private fun open() {
        runBlocking { app.container.settings.setOnboardingDone(true) }
        compose.setContent {
            val controller = rememberNavController()
            val v: SettingsViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = RiyoViewModels.Factory)
            vm = v
            RiyoTheme(dark = false) { PrivacyCenterScreen(Nav(controller), v) }
        }
        compose.waitUntil(30_000) { compose.onAllNodes(hasText("Privacy Center")).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun scrollTo(t: String) = compose.onNode(hasScrollAction()).performScrollToNode(hasText(t, substring = true))

    @Test fun s16_theLinesWordForWord_andW86IsAbsent() {
        open()
        listOf(RecurringStrings.PRIVACY_RECORDS, RecurringStrings.PRIVACY_PAYMENTS_KEPT, RecurringStrings.PRIVACY_ONE_WAY_CODE, RecurringStrings.PRIVACY_ONE_WAY_GUESS,
            RecurringStrings.PRIVACY_CANCELLED_KEPT).forEach { scrollTo(it); assertTrue(it, has(it)) }
        assertFalse("W-86 is not built", has("are the only place where Riyo keeps a single payment's amount"))
    }

    @Test fun s15_theDialogSaysW92WithNoDigitThenW33_andSuccessCloses() {
        open()
        scrollTo("Delete all notification history")
        compose.onNode(hasText("Delete all notification history")).performClick(); compose.waitForIdle()
        assertTrue(has("Delete all history?"))
        assertTrue(has(RouteBWords.t("W-92"))); assertTrue(has(RecurringStrings.DELETE_HISTORY_KEEPS_RECORDS))
        assertTrue("no count in the dialog", MioUiTestKit.allText(compose).filter { it.contains("stored notifications are permanently deleted") }.none { s -> s.any(Char::isDigit) })
        assertFalse("no result claim before the commit", has(RouteBWords.t("W-80")))
        compose.onNode(hasText("Delete") and hasClickAction()).performClick()
        compose.waitUntil(20_000) { !has("Delete all history?") }
    }

    @Test fun s15_aFailureSaysW80_withCancelOnly_andNothingIsDeleted() {
        runBlocking { app.container.repository.loadDemoData() }
        val sql = app.container.database.openHelper.writableDatabase
        val before = sql.query("SELECT COUNT(*) FROM notifications").use { it.moveToFirst(); it.getLong(0) }
        assertTrue("sanity: there is history to delete", before > 0)
        sql.execSQL("CREATE TRIGGER mb2_t17 BEFORE DELETE ON notifications BEGIN SELECT RAISE(ABORT, 'injected'); END")
        open()
        scrollTo("Delete all notification history")
        compose.onNode(hasText("Delete all notification history")).performClick(); compose.waitForIdle()
        compose.onNode(hasText("Delete") and hasClickAction()).performClick()
        compose.waitUntil(20_000) { has(RouteBWords.t("W-80")) }
        assertTrue(has("Cancel")); assertFalse("Cancel only", compose.onAllNodes(hasText("Delete") and hasClickAction()).fetchSemanticsNodes().isNotEmpty())
        assertTrue(before == sql.query("SELECT COUNT(*) FROM notifications").use { it.moveToFirst(); it.getLong(0) })
    }

    /**
     * The 129 re-check's M-1 (Master's choice, CHOICE_LOG, 28 Nov): the deleting state is as drawing R3 S-15 records V-20, a
     * progress bar with both buttons dimmed and no words; "Deleting" (SL-14) is only the bar's spoken label (drawings ACCESSIBILITY
     * A-14). The state is set on the view model here so it can be looked at; the one transaction itself is DeleteHistoryOneStepTest's.
     */
    @Test fun s15_theDeletingState_isAProgressBar_bothButtonsDimmed_noVisibleWords_spokenAsDeleting() {
        open()
        scrollTo("Delete all notification history")
        compose.onNode(hasText("Delete all notification history")).performClick(); compose.waitForIdle()
        val bar = hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)
        fun bars() = compose.onAllNodes(bar, useUnmergedTree = true).fetchSemanticsNodes()
        fun buttons(t: String) = compose.onAllNodes(hasText(t) and hasClickAction()).fetchSemanticsNodes()
        fun visible(t: String) = compose.onAllNodes(hasText(t, substring = true), useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals("the spoken label's words", "Deleting", RouteBWords.t("SL-14"))
        // Negative control, before the state: no bar, both buttons enabled, no "Deleting" anywhere (shown or spoken).
        assertTrue(bars().isEmpty())
        listOf("Delete", "Cancel").forEach { b -> assertEquals(b, 1, buttons(b).size); assertFalse("$b enabled", buttons(b).single().config.contains(SemanticsProperties.Disabled)) }
        assertFalse(has("Deleting"))

        compose.runOnIdle { vm.deleteHistory.value = SettingsViewModel.DeleteHistoryState.DELETING }
        compose.waitForIdle()
        // A progress bar is shown, and its spoken label is "Deleting", announced politely.
        assertEquals(1, bars().size)
        val node = bars().single()
        assertEquals(listOf("Deleting"), node.config.getOrNull(SemanticsProperties.ContentDescription))
        assertEquals(LiveRegionMode.Polite, node.config.getOrNull(SemanticsProperties.LiveRegion))
        // Both buttons are dimmed (disabled).
        listOf("Delete", "Cancel").forEach { b -> assertEquals(b, 1, buttons(b).size); assertTrue("$b disabled", buttons(b).single().config.contains(SemanticsProperties.Disabled)) }
        // No visible words: no text node says "Deleting".
        assertTrue("no visible Deleting", visible("Deleting").isEmpty())
        // The drawing keeps W-92 and W-33 above the bar, and no result is claimed before the commit.
        assertTrue(has(RouteBWords.t("W-92"))); assertTrue(has(RecurringStrings.DELETE_HISTORY_KEEPS_RECORDS)); assertFalse(has(RouteBWords.t("W-80")))

        // Negative control, after: back to idle, the bar goes and both buttons are enabled again.
        compose.runOnIdle { vm.deleteHistory.value = SettingsViewModel.DeleteHistoryState.IDLE }
        compose.waitForIdle()
        assertTrue(bars().isEmpty())
        listOf("Delete", "Cancel").forEach { b -> assertFalse("$b enabled again", buttons(b).single().config.contains(SemanticsProperties.Disabled)) }
    }
}
