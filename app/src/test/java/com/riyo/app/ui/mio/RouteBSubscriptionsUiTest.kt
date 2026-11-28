package com.riyo.app.ui.mio

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.repository.MioRecurringRepository
import com.riyo.app.data.repository.RecurringWrite
import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.domain.mio.recurring.RecurringConfig
import com.riyo.app.domain.mio.recurring.RecurringRecord
import com.riyo.app.domain.mio.recurring.RecurringStrings
import com.riyo.app.domain.mio.recurring.RecurringSuggestions
import com.riyo.app.domain.mio.recurring.RecurringTestKit
import com.riyo.app.domain.mio.recurring.RecurringViews
import com.riyo.app.domain.mio.recurring.RouteBWords
import com.riyo.app.domain.mio.recurring.Suggestions
import com.riyo.app.ui.mio.recurring.SubscriptionsContent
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

/** Mio MB-2 T-02 (plan R5 section 3; spec S-02 and S-02a to S-02i): the Subscriptions section and its states. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class RouteBSubscriptionsUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val k = RecurringTestKit
    private val none = Suggestions(emptyList(), emptyList(), emptyList())
    private fun has(t: String) = MioUiTestKit.has(compose, t)
    private fun scrollTo(t: String) { compose.onNode(hasScrollAction()).performScrollToNode(hasText(t, substring = true)) }

    private fun show(records: List<RecurringRecord>, sug: Suggestions = none, recordsLoading: Boolean = false, loading: Boolean = false, fault: Boolean = false,
                     s: ShowAmounts = ShowAmounts.DEFAULT, capLine: String? = null) {
        val today = java.time.LocalDate.of(2026, 11, 1)
        compose.setContent {
            RiyoTheme(dark = false) {
                SubscriptionsContent(RecurringViews.register(records, 0, today, emptyList(), s), if (loading || fault) emptyList() else RecurringViews.suggestionRows(sug, s), s,
                    {}, {}, {}, {}, {}, {}, {}, recordsLoading = recordsLoading, suggestionsLoading = loading, suggestionsFault = fault,
                    twoPayments = if (loading || fault) emptyList() else RecurringViews.twoPaymentLines(sug, s), capLine = capLine)
            }
        }
    }

    @Test fun s02a_noEmptyTextBeforeBothReadsEnd_andNoWriteControlBeforeTheKeptPartLoads() {
        show(emptyList(), recordsLoading = true, loading = true)
        assertFalse(has(RouteBWords.t("W-45")))
        assertTrue(has(RouteBWords.t("W-64")))
        assertTrue("the heading is present from the start", has("Subscriptions you keep"))
        // Restated at equal strength for the fix-and-screens re-check's M-2 (Master's choice, CHOICE_LOG, 29 Nov; spec S-02a "not
        // offered until the kept part has loaded", drawing register(kept='loading')): Add by hand is not shown at all while the kept
        // part loads, so it cannot be pressed. Was: compose.onNode(hasText(RouteBWords.t("W-43", "add"))).assertIsNotEnabled().
        compose.onAllNodes(hasText(RouteBWords.t("W-43", "add"))).assertCountEquals(0)
        assertFalse("no notes while the kept part loads", has(RecurringStrings.UNLISTED_MERCHANT_NOTE))
    }

    @Test fun s02b_W45OnlyWhenBothReadsSucceededWithNothing_noRemoveAll_andTheNotesWordForWord() {
        show(emptyList())
        assertTrue(has(RouteBWords.t("W-45")))
        assertFalse(has(RouteBWords.t("W-35")))
        scrollTo(RecurringStrings.AUTOPAY_WORDING_NOTE)
        assertTrue(has(RecurringStrings.UNLISTED_MERCHANT_NOTE))                 // all five sentences (W-30)
        assertTrue(has(RecurringStrings.AUTOPAY_WORDING_NOTE))                    // W-82
        assertTrue(has(RecurringStrings.CANNOT_ACT)); assertTrue(has(RecurringStrings.PRIVACY_RECORDS))
    }

    @Test fun s02e_aReadFaultShowsW65_neverNoSuggestions_andNoTwoPaymentLine() {
        val sug = RecurringSuggestions.compute(k.series("Musicbox", k.d(2026, 9, 23), k.d(2026, 10, 23)), emptyList(), emptyList(), { false }, k.CFG, k.zone)
        show(listOf(k.monthly23()), sug, fault = true)
        assertTrue(has(RouteBWords.t("W-65")))
        assertFalse(has(RouteBWords.t("W-45")))
        assertFalse(has("Not enough history kept to tell."))
        assertTrue("the kept rows still show", has("Subscription 1 of 1"))
    }

    @Test fun s02c_theCapLineIsTheWritesOwnNumber_andAChangedConfigShowsTheChangedNumber() {
        val db = MioUiTestKit.memoryDb(ApplicationProvider.getApplicationContext())
        val repo = MioRecurringRepository(db, RecurringConfig.INITIAL.copy(maxRecords = 2), k.zone)
        val today = java.time.LocalDate.of(2026, 11, 1)
        runBlocking {
            repeat(2) { repo.createByHand("Shop $it", 49_900L, com.riyo.app.domain.mio.recurring.RecurringInterval.MONTHLY, true, com.riyo.app.domain.mio.recurring.AutopayStatus.UNKNOWN, today) }
            val before = MioUiTestKit.a22(db)
            val w = repo.createByHand("Third", 49_900L, com.riyo.app.domain.mio.recurring.RecurringInterval.MONTHLY, true, com.riyo.app.domain.mio.recurring.AutopayStatus.UNKNOWN, today)
            assertEquals(RecurringWrite.CapReached(2), w)
            assertEquals("nothing is written on a refusal", before, MioUiTestKit.a22(db))
        }
        db.close()
        val line = com.riyo.app.ui.mio.recurring.RecurringViewModel.outcomeOf(RecurringWrite.CapReached(2), "Third")
        assertEquals("You've reached 2 kept records. Remove one to add another.", (line as com.riyo.app.ui.mio.recurring.WriteOutcome.Refused).words)
        show(listOf(k.monthly23()), capLine = line.words)
        assertTrue(has("You've reached 2 kept records."))
        assertEquals("You've reached 50 kept records. Remove one to add another.",
            (com.riyo.app.ui.mio.recurring.RecurringViewModel.outcomeOf(RecurringWrite.CapReached(RecurringConfig.INITIAL.maxRecords), "X") as com.riyo.app.ui.mio.recurring.WriteOutcome.Refused).words)
    }

    @Test fun s02f_aTwoPaymentShopShowsW85_withNoKeep_andItsNameOnlyWhenShown() {
        val sug = RecurringSuggestions.compute(k.series("Musicbox", k.d(2026, 9, 23), k.d(2026, 10, 23)), emptyList(), emptyList(), { false }, k.CFG, k.zone)
        show(emptyList(), sug)
        assertTrue(has("Another shop 1: Not enough history kept to tell."))
        assertFalse(has("Musicbox"))
        assertFalse("no Keep for it", has(RouteBWords.t("W-41", "keep")))
    }

    @Test fun s02f_withShowAmountsOn_theTwoPaymentLineNamesTheShop() {
        val sug = RecurringSuggestions.compute(k.series("Musicbox", k.d(2026, 9, 23), k.d(2026, 10, 23)), emptyList(), emptyList(), { false }, k.CFG, k.zone)
        show(emptyList(), sug, s = ShowAmounts.DEFAULT.reveal())
        assertTrue(has("Musicbox: Not enough history kept to tell."))
    }

    private val noKey = k.monthly23("n", "Streamflix").copy(displayName = "98765@ybl")

    @Test fun s02g_aRecordWhoseNameGivesNoKeyIsListedUnderW36() {
        show(listOf(k.monthly23(), noKey))
        scrollTo(RecurringStrings.CANT_MATCH)
        assertTrue(has(RecurringStrings.CANT_MATCH))
    }

    @Test fun s02g_afterAnEditToAUsableName_itLeavesTheList() {
        show(listOf(k.monthly23(), noKey.copy(displayName = "Primeshop")))
        assertFalse(has(RecurringStrings.CANT_MATCH))
    }

    @Test fun s02i_anAtShopGivesNoSuggestionAndNoTraceOfItsName() {
        val sug = RecurringSuggestions.compute(k.series("shop@home", k.d(2026, 8, 23), k.d(2026, 9, 23), k.d(2026, 10, 23)), emptyList(), emptyList(), { false }, k.CFG, k.zone)
        show(emptyList(), sug, s = ShowAmounts.DEFAULT.reveal())
        assertFalse(has("shop@home"))
        assertFalse(has(RouteBWords.t("W-77")))
    }

    @Test fun aSuggestionIsNeverDrawnLikeAKeptRow_andRemoveAllShowsWhenARecordExists() {
        val sug = RecurringSuggestions.compute(k.series("Streamflix", k.d(2026, 8, 23), k.d(2026, 9, 23), k.d(2026, 10, 23)), emptyList(), emptyList(), { false }, k.CFG, k.zone)
        show(listOf(k.monthly23("p", "Primeshop")), sug)
        assertTrue(has(RouteBWords.t("W-77"))); assertTrue(has("Riyo saw payments to this shop about a month apart."))
        assertTrue(has("Possible subscription 1 of 1")); assertTrue(has(RecurringStrings.WHY_TITLE))
        scrollTo(RouteBWords.t("W-35"))
        assertTrue(has(RouteBWords.t("W-35")))
    }

}
