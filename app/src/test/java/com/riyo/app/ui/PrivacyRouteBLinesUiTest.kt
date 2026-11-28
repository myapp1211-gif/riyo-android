package com.riyo.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasClickAction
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

    private fun open() {
        runBlocking { app.container.settings.setOnboardingDone(true) }
        compose.setContent {
            val controller = rememberNavController()
            val vm: SettingsViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = RiyoViewModels.Factory)
            RiyoTheme(dark = false) { PrivacyCenterScreen(Nav(controller), vm) }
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
}
