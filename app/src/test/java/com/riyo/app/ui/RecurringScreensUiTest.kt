package com.riyo.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.domain.mio.recurring.AnswerResult
import com.riyo.app.domain.mio.recurring.AutopayEvidence
import com.riyo.app.domain.mio.recurring.AutopayStatus
import com.riyo.app.domain.mio.recurring.CycleStatuses
import com.riyo.app.domain.mio.recurring.OwnerAnswer
import com.riyo.app.domain.mio.recurring.OwnerAnswers
import com.riyo.app.domain.mio.recurring.RecurringConfig
import com.riyo.app.domain.mio.recurring.RecurringInterval
import com.riyo.app.domain.mio.recurring.RecurringStrings
import com.riyo.app.domain.mio.recurring.RecurringSuggestions
import com.riyo.app.domain.mio.recurring.RecurringTestKit
import com.riyo.app.domain.mio.recurring.RecurringViews
import com.riyo.app.domain.mio.recurring.Suggestions
import com.riyo.app.ui.mio.recurring.AutopayContent
import com.riyo.app.ui.mio.recurring.KeepSheetContent
import com.riyo.app.ui.mio.recurring.RecurringUiStrings
import com.riyo.app.ui.mio.recurring.RemoveAllSheetContent
import com.riyo.app.ui.mio.recurring.RemoveNowSheetContent
import com.riyo.app.ui.mio.recurring.SubscriptionDetailContent
import com.riyo.app.ui.mio.recurring.SubscriptionsContent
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
import java.time.LocalDate

/**
 * A22 R1: the Register, Detail and AutoPay screens in the Riyo design system, rendered DIRECTLY (no route reaches them and the Mio tab
 * stays locked). Synthetic merchants only. Nothing is shown from message text: the state models carry none.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class RecurringScreensUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val k = RecurringTestKit
    private val cfg = RecurringConfig.INITIAL
    private val covered = CycleStatuses.ALWAYS_COVERED

    private fun allText(): List<String> = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().flatMap { root ->
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()) + (n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()) + n.children.flatMap(::walk)
        walk(root)
    }
    private fun has(text: String) = allText().any { it.contains(text) }
    private fun scrollTo(text: String) { compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().firstOrNull()?.let { compose.onNode(hasScrollAction()).performScrollToNode(hasText(text, substring = true)) } }

    private val a = k.monthly23("a", "Streamflix")
    private val b = k.monthly23("b", "Primeshop", 19_900L)
    private val unsure = (OwnerAnswers.apply(k.monthly23("u", "Musicbox"), OwnerAnswer.NOT_SURE, k.d(2026, 11, 29)) as AnswerResult.Applied).record
    private val cancelled = (OwnerAnswers.apply(k.monthly23("c", "Gym Club"), OwnerAnswer.CANCELLED, k.d(2026, 11, 29)) as AnswerResult.Applied).record
    private val today = LocalDate.of(2026, 11, 1)

    private fun register(records: List<com.riyo.app.domain.mio.recurring.RecurringRecord>, sug: Suggestions = Suggestions(emptyList(), emptyList(), emptyList()), start: ShowAmounts = ShowAmounts.DEFAULT) {
        compose.setContent {
            RiyoTheme(dark = false) {
                var show by remember { mutableStateOf(start) }
                SubscriptionsContent(
                    RecurringViews.register(records, sug.subscriptions.size, today, emptyList(), show), RecurringViews.suggestionRows(sug, show), show,
                    { show = show.toggle() }, {}, {}, {}, {}, {}, {},
                )
            }
        }
    }

    @Test fun theRegisterHidesNamesAndAmountsByDefaultAndTheSwitchRevealsAndHidesThem() {
        register(listOf(a, b))
        assertTrue(has("Subscription 1 of 2")); assertTrue(has("Subscription 2 of 2"))
        listOf("Streamflix", "Primeshop", "499", "199").forEach { assertFalse(it, has(it)) }
        assertTrue("an amount is spoken as hidden", has("Amount hidden"))
        assertTrue(has("monthly")); assertTrue("dates and words stay visible", has("Expected around 23 Nov"))
        assertTrue(has(RecurringUiStrings.SHOW)); assertTrue(has(ShowAmounts.FIRST_USE))
        compose.onNode(hasText(RecurringUiStrings.SHOW)).performClick()
        compose.waitForIdle()
        assertTrue(has("Streamflix")); assertTrue(has("₹499")); assertTrue(has(RecurringUiStrings.HIDE)); assertTrue(has(ShowAmounts.FIRST_USE_HIDING))
        compose.onNode(hasText(RecurringUiStrings.HIDE)).performClick()
        compose.waitForIdle()
        assertFalse(has("Streamflix"))
    }

    @Test fun theRegisterShowsHandMadeAndNotSureStatesAndNeverATotal() {
        val hand = a.copy(id = "h", displayName = "Gym", youAddedThis = true)
        register(listOf(hand, unsure), start = ShowAmounts.DEFAULT.reveal())
        assertTrue(has(RecurringStrings.YOU_ADDED_THIS)); assertTrue(has("Not sure"))
        assertFalse(has("per month")); assertFalse(has("Total"))
        // Restated at equal strength under the owner's standing build delegation (Master's pin P-05 of the MB-2 plan) (K-3, OQ-2 a: no count, W-39). Was: assertTrue(has(RecurringUiStrings.keptCount(2)))
        assertTrue(has("Subscriptions you keep")); assertFalse(allText().any { it.contains("you keep") && it.any(Char::isDigit) })
    }

    @Test fun theCancelledSectionIsCollapsedByDefaultAndSaysKeptUntilYouRemoveIt() {
        register(listOf(a, cancelled), start = ShowAmounts.DEFAULT.reveal())
        scrollTo(RecurringStrings.SECTION_CANCELLED)
        // Restated at equal strength under the owner's standing build delegation (Master's pin P-06 of the MB-2 plan) (no count on the header). Was: assertTrue(has("Cancelled (1)")) and a click on hasText("Cancelled (1)").
        assertTrue(has(RecurringStrings.SECTION_CANCELLED)); assertFalse(has("Cancelled (")); assertTrue(has(RecurringStrings.CANCELLED_KEPT))
        assertFalse("collapsed: the cancelled shop is not listed", has("Gym Club"))
        compose.onNode(hasText(RecurringStrings.SECTION_CANCELLED)).performClick(); compose.waitForIdle()
        scrollTo("Gym Club")
        assertTrue(has("Gym Club"))
    }

    @Test fun theRegisterShowsTheNotesTheOwnerApprovedAndTheEmptyStateWhenNothingIsKept() {
        register(emptyList())
        assertTrue(has(RecurringUiStrings.EMPTY))
        scrollTo(RecurringStrings.CANNOT_ACT)
        assertTrue(has(RecurringStrings.UNLISTED_MERCHANT_NOTE)); assertTrue(has(RecurringStrings.CANNOT_ACT)); assertTrue(has(RecurringStrings.PRIVACY_RECORDS))
        assertFalse("no remove-all control with nothing kept", has(RecurringUiStrings.REMOVE_ALL))
    }

    @Test fun possibleSubscriptionsAreSuggestionsWithTheThreeButtonsAndHiddenNames() {
        val sug = RecurringSuggestions.compute(k.series("Streamflix", k.d(2026, 8, 23), k.d(2026, 9, 23), k.d(2026, 10, 23)), emptyList(), emptyList(), { false }, cfg, k.zone)
        register(emptyList(), sug)
        // Restated at equal strength under the owner's standing build delegation (Master's pin P-07 of the MB-2 plan) (W-40, no count). Was: assertTrue(has(RecurringUiStrings.possibleSubscriptions(1)))
        assertTrue(has("Possible subscriptions")); assertFalse(has("Possible subscriptions 1"))
        assertFalse(has("Streamflix")); assertTrue(has("23 Aug, 23 Sep, 23 Oct"))
        listOf(RecurringUiStrings.KEEP_THIS, RecurringUiStrings.NOT_A_SUBSCRIPTION, RecurringUiStrings.NOT_NOW).forEach { assertTrue(it, has(it)) }
        assertFalse("not an empty state", has(RecurringUiStrings.EMPTY))
    }

    private fun detail(r: com.riyo.app.domain.mio.recurring.RecurringRecord, day: LocalDate, show: ShowAmounts = ShowAmounts.DEFAULT) {
        val d = RecurringViews.detail(r, 1, 1, day, covered, cfg, emptyList(), emptyList(), show)
        compose.setContent { RiyoTheme(dark = false) { SubscriptionDetailContent(d, show, {}, {}, {}, {}, {}, {}, {}) } }
    }

    @Test fun theDetailAsksTheOwnersQuestionOnlyWhenThePaymentHasNotAppearedAfterTheGrace() {
        detail(a, k.d(2026, 11, 29))
        // Restated at equal strength under the owner's standing build delegation (Master's pin P-08 of the MB-2 plan) (W-62 is the hidden form of W-18; the test passes explicit coverage, so this is the future open form).
        // Was: assertTrue(has("Did you cancel your Subscription 1 of 1 subscription?"))
        assertTrue(has("Did you cancel this subscription?")); assertFalse(has("Streamflix"))
        listOf("Yes, I cancelled it", "No, still subscribed", "Not sure").forEach { assertTrue(it, has(it)) }
        assertTrue(has("Subscription 1 of 1 payment hasn't appeared yet."))
    }

    @Test fun theDetailWaitsQuietlyBeforeTheGraceAndSaysItDoesNotKnowHolidays() {
        detail(a, k.d(2026, 11, 25))
        assertFalse(has("Did you cancel")); assertTrue(has("Expected around 23 Nov. Riyo waits 5 days before it asks."))
        scrollTo(RecurringStrings.noHolidayCalendar(5))
        assertTrue(has("Riyo doesn't know bank holidays, so it waits 5 days before it asks."))
    }

    @Test fun theDetailHasHistoryWithLabelsKeptBecauseAndTheKeptBackToLineWithTheYear() {
        val yearly = k.record("y", "Domain", k.d(2024, 3, 9), k.d(2025, 3, 9), k.d(2026, 3, 9), interval = RecurringInterval.ANNUAL)
        detail(yearly, k.d(2026, 6, 1))
        scrollTo(RecurringStrings.KEPT_BECAUSE)
        assertTrue(has(RecurringStrings.KEPT_BECAUSE)); assertTrue(has("Riyo keeps payments back to 9 Mar 2024"))
        // Restated at equal strength under the owner's standing build delegation (Master's pin P-09 of the MB-2 plan) (W-56 drops the count). Was: assertTrue(has("Looks yearly, worked out from 3 payments you've kept"))
        assertTrue(has("Looks yearly, from the payments you've kept")); assertFalse(has("worked out from"))
        assertFalse("hidden amounts: no digit-bearing amount", allText().any { it.contains("₹") })
        assertTrue(has(RecurringUiStrings.HISTORY)); assertTrue(has(RecurringStrings.UNLISTED_MERCHANT_NOTE))
    }

    @Test fun theAutopayScreenShowsOnlyOwnerConfirmedAutopaysUnknownIsNotListedAndRiyoCannotActIsSaid() {
        val active = AutopayEvidence.setByOwner(a, AutopayStatus.ACTIVE, k.d(2026, 10, 24))
        val st = RecurringViews.autopay(listOf(active, b), 0, today, emptyList(), ShowAmounts.DEFAULT)
        compose.setContent { RiyoTheme(dark = false) { AutopayContent(st, emptyList(), ShowAmounts.DEFAULT, {}, {}, {}, {}, {}, {}, {}) } }
        // Restated at equal strength under the owner's standing build delegation (Master's pin P-10 of the MB-2 plan) (W-39 no count; Q6-5 "AutoPay n of N"). Was: has(RecurringUiStrings.autopayCount(1)),
        // has("You have an active AutoPay for Subscription 1 of 1.") and assertFalse(has("Subscription 2")).
        assertTrue(has("AutoPays you keep")); assertTrue(has("AutoPay: Active (you confirmed 24 Oct)"))
        assertTrue(has("You have an active AutoPay for AutoPay 1 of 1."))
        assertFalse("a record with AutoPay unknown is not on the AutoPay list", has("AutoPay 2 of") || has("Subscription 2"))
        scrollTo(RecurringStrings.CANNOT_ACT)
        assertTrue(has(RecurringStrings.CANNOT_ACT))
    }

    @Test fun theSheetsNameWhatTheyDoAndTheKeepSheetShowsTheNameWithoutChangingShowAmounts() {
        var removed = 0
        compose.setContent {
            RiyoTheme(dark = false) {
                androidx.compose.foundation.layout.Column {
                    KeepSheetContent("Streamflix", "₹499", {}, {})
                    // Restated at equal strength under the owner's standing build delegation (Master's pin P-11 of the MB-2 plan) (G-10: the button is "Remove all", W-47). Was: RemoveAllSheetContent(2, { removed++ }, {})
                    RemoveAllSheetContent({ removed++ }, {})
                    RemoveNowSheetContent(RecurringStrings.removeNow("Streamflix"), {}, {})
                }
            }
        }
        assertTrue(has("Keep Streamflix in your Subscriptions?")); assertTrue(has("₹499"))
        assertTrue(has(RecurringStrings.PRIVACY_RECORDS)); assertTrue(has(RecurringStrings.LINKAGE_TOTALS_SHORT)); assertTrue(has(RecurringStrings.DELETE_HISTORY_KEEPS_RECORDS))
        // Restated at equal strength under the owner's standing build delegation (Master's pin P-11 of the MB-2 plan). Was: assertTrue(has("Remove 2 records")). REMOVE_ALL_NOTE now reads W-91 (K-4).
        assertTrue(has("Remove all subscription and AutoPay records?")); assertTrue(has("Remove all"))
        assertFalse(allText().any { it.startsWith("Remove") && it.any(Char::isDigit) }); assertTrue(has(RecurringStrings.REMOVE_ALL_NOTE))
        assertTrue(has("Remove Streamflix from your list now?")); assertTrue(has("Keep as cancelled")); assertTrue(has(RecurringStrings.PRIVACY_ONE_WAY_CODE))
        assertEquals(ShowAmounts.DEFAULT, ShowAmounts.DEFAULT.leave())
        assertEquals(0, removed)
    }

    // ------------------------------------------------------------------ not reachable, one rendering path

    private val ui: File get() = File("src/main/java/com/riyo/app/ui").absoluteFile.let { if (it.isDirectory) it else File("app/src/main/java/com/riyo/app/ui").absoluteFile }

    /**
     * Restated at equal strength under the owner's standing build delegation (Master's pin P-01 of the MB-2 plan) (plan R5 section 4; K-1, Route B opens the tab, built under the delegation; the install line names it). Was
     * noRouteReachesTheScreensAndTheMioTabStaysLocked: assertFalse(app.contains("recurring", ignoreCase = true) || ...), and no file
     * outside ui/mio/recurring named RecurringViewModel or SubscriptionsContent. Now: RiyoApp reaches the screens only through
     * mioGraph (its import line), LockedWorld.MIO is gone, and the one outside user is the factory line in ViewModels.kt.
     */
    @Test fun theMioTabReachesTheScreensOnlyThroughTheMioGraph() {
        val app = File(ui, "RiyoApp.kt").readText()
        assertTrue(app.contains("com.riyo.app.ui.mio.recurring.mioGraph"))
        assertFalse(app.contains("LockedWorld.MIO"))
        assertFalse(app.contains("SubscriptionsContent") || app.contains("RecurringViewModel"))
        assertTrue(File(ui, "screens/LockedWorldScreen.kt").readText().contains("UNDER CONSTRUCTION"))
        val users = ui.parentFile.walkTopDown().filter { it.isFile && it.extension == "kt" && !it.path.replace('\\', '/').contains("/ui/mio/recurring/") }
            .filter { f -> f.readText().let { it.contains("RecurringViewModel") || it.contains("SubscriptionsContent") } }.map { it.name }.toSet()
        assertEquals("reachable from exactly the one factory line", setOf("ViewModels.kt"), users)
    }

    @Test fun theScreensFormatNoMoneyAndPrintNoShopNameThemselves() {
        val code = File(ui, "mio/recurring").walkTopDown().filter { it.isFile && it.name == "RecurringScreens.kt" }.flatMap { f -> f.readLines().filter { !it.trimStart().startsWith("*") && !it.trimStart().startsWith("//") } }.toList()
        val bad = code.filter { it.contains("rupees(") || it.contains("String.format") || it.contains("Money.format") || it.contains(".displayName") || it.contains("merchantKey") }
        assertTrue("a screen formats money or names a shop: $bad", bad.isEmpty())
        // No hard-coded colour or spacing: tokens only.
        assertTrue(code.none { Regex("""Color\(0x|\b\d+\.dp\b""").containsMatchIn(it) })
    }

    @Test fun nameOfTheWorkspaceIsTheApprovedCapitalisedForm() {
        assertEquals("MIO Workspace", com.riyo.app.domain.mio.MioNames.WORKSPACE)
    }
}
