package com.riyo.app.ui.mio

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.data.repository.RecurringWrite
import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.domain.mio.recurring.AnswerResult
import com.riyo.app.domain.mio.recurring.AutopayEvidence
import com.riyo.app.domain.mio.recurring.AutopayStatus
import com.riyo.app.domain.mio.recurring.OwnerAnswer
import com.riyo.app.domain.mio.recurring.OwnerAnswers
import com.riyo.app.domain.mio.recurring.RecurringConfig
import com.riyo.app.domain.mio.recurring.RecurringInterval
import com.riyo.app.domain.mio.recurring.RecurringStrings
import com.riyo.app.domain.mio.recurring.RecurringSuggestions
import com.riyo.app.domain.mio.recurring.RecurringTestKit
import com.riyo.app.domain.mio.recurring.RecurringViews
import com.riyo.app.domain.mio.recurring.RouteBWords
import com.riyo.app.domain.mio.recurring.Suggestions
import com.riyo.app.ui.mio.recurring.AddByHandForm
import com.riyo.app.ui.mio.recurring.AddPaymentForm
import com.riyo.app.ui.mio.recurring.AddPaymentRoute
import com.riyo.app.ui.mio.recurring.AddRoute
import com.riyo.app.ui.mio.recurring.AutopayConsentSheetContent
import com.riyo.app.ui.mio.recurring.AutopayContent
import com.riyo.app.ui.mio.recurring.AutopayStatusSheetContent
import com.riyo.app.ui.mio.recurring.EditForm
import com.riyo.app.ui.mio.recurring.FormRefusals
import com.riyo.app.ui.mio.recurring.KeepSheetContent
import com.riyo.app.ui.mio.recurring.MioHomeContent
import com.riyo.app.ui.mio.recurring.RecordGoneContent
import com.riyo.app.ui.mio.recurring.RecurringViewModel
import com.riyo.app.ui.mio.recurring.RemoveAllSheetContent
import com.riyo.app.ui.mio.recurring.SubscriptionDetailContent
import com.riyo.app.ui.mio.recurring.SubscriptionsContent
import com.riyo.app.ui.mio.recurring.WhySheetContent
import com.riyo.app.ui.theme.RiyoSpacing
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
import java.io.File
import java.time.LocalDate

/**
 * The fix-and-screens re-check (RECHECK_MB2_129_FIX_AND_SCREENS_2026-11-28.md, sha256 4b016a1e...): each Route B screen as drawings R3
 * draw it, where the approved specification R3 does not say otherwise (Master's choices, CHOICE_LOG, 29 Nov). One test per finding:
 * H-1 (content), H-2, H-3, M-1 to M-8 and M-10 to M-17; the colours (C-1, M-8's Remove, M-17's filled and danger buttons) are in
 * RouteBDrawnColoursPixelTest and the glyph's route to the Centre in MioTabOpensMioHomeTest. M-9, L-6 and L-8 go to the owner and are
 * not changed. A tall window keeps every lazy item composed, so order and grouping can be read from the bounds.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h2400dp-xxhdpi")
class RouteBDrawnScreensUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val k = RecurringTestKit
    private val none = Suggestions(emptyList(), emptyList(), emptyList())
    private val today = LocalDate.of(2026, 11, 1)
    private val stage = androidx.compose.runtime.mutableStateOf<(@androidx.compose.runtime.Composable () -> Unit)?>(null)
    private val generation = androidx.compose.runtime.mutableIntStateOf(0)
    private var started = false
    /** One setContent per test (Compose's rule allows only one); each [show] swaps in a fresh composition of [body]. */
    private fun show(body: @androidx.compose.runtime.Composable () -> Unit) {
        if (!started) {
            started = true
            compose.setContent { RiyoTheme(dark = false) { androidx.compose.runtime.key(generation.intValue) { stage.value?.invoke() } } }
        }
        compose.runOnIdle { stage.value = body; generation.intValue++ }
        compose.waitForIdle()
    }

    private fun has(t: String) = MioUiTestKit.has(compose, t)
    private fun nodes(t: String, substring: Boolean = false): List<SemanticsNode> = compose.onAllNodes(hasText(t, substring = substring), useUnmergedTree = true).fetchSemanticsNodes()
    private fun node(t: String, substring: Boolean = false): SemanticsNode = nodes(t, substring).also { assertTrue("'$t' is shown", it.isNotEmpty()) }.first()
    private fun top(t: String, substring: Boolean = false) = node(t, substring).boundsInRoot.top
    private fun sug(merchant: String = "Streamflix") =
        RecurringSuggestions.compute(k.series(merchant, k.d(2026, 8, 23), k.d(2026, 9, 23), k.d(2026, 10, 23)), emptyList(), emptyList(), { false }, k.CFG, k.zone)

    private fun subscriptions(records: List<com.riyo.app.domain.mio.recurring.RecurringRecord>, s: Suggestions = none, recordsLoading: Boolean = false,
                              loading: Boolean = false, fault: Boolean = false, answeredNote: Boolean = false, config: RecurringConfig = k.CFG,
                              failure: Pair<Int, String>? = null) {
        val amounts = ShowAmounts.DEFAULT
        show {
                SubscriptionsContent(RecurringViews.register(records, 0, today, emptyList(), amounts, null, config), if (loading || fault) emptyList() else RecurringViews.suggestionRows(s, amounts), amounts,
                    {}, {}, {}, {}, {}, {}, {}, recordsLoading = recordsLoading, suggestionsLoading = loading, suggestionsFault = fault, answeredNote = answeredNote,
                    suggestionFailure = failure)
        }
    }

    // ------------------------------------------------------------------ MIO Home (S-01): H-1 and M-1

    @Test fun h1_mioHomeHasTheRiyoGlyphButton_whichOpensTheCentre_andNoMioIconInAHeader() {
        var opened = 0
        show { MioHomeContent(ShowAmounts.DEFAULT, {}, slotLoading = false, {}, {}, onCentre = { opened++ }) }
        val glyph = compose.onAllNodes(hasContentDescription("Riyo Centre") and hasClickAction()).fetchSemanticsNodes()
        assertEquals("one Riyo glyph button (V-04)", 1, glyph.size)
        compose.onNode(hasContentDescription("Riyo Centre") and hasClickAction()).performClick()
        assertEquals(1, opened)
        // It sits on the title's row, to its right (drawing mio_home(): the h1 with riyo_glyph() at its right).
        val title = node("MIO Home").boundsInRoot
        val button = glyph.single().boundsInRoot
        assertTrue("on the title's row", button.top < title.bottom && button.bottom > title.top)
        assertTrue("right of the title", button.left > title.left)
        // The undrawn, non-clickable Mio wallet icon in a sticky header is gone (re-check H-1).
        val src = File(listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }, "com/riyo/app/ui/mio/recurring/MioHomeScreen.kt").readText()
        val home = src.substringAfter("fun MioHomeContent(").substringBefore("\n}")
        assertFalse("no header", home.contains("header ="))
        assertFalse("no Mio icon", home.contains("RiyoGlyphs.Mio"))
        assertTrue(home.contains("RiyoGlyphButton(false, onCentre)"))
    }

    @Test fun m1_theTwoTilesSitSideBySide_eachWithItsIconAboveItsWord_andNoCount() {
        show { MioHomeContent(ShowAmounts.DEFAULT, {}, slotLoading = false, {}, {}) }
        val tiles = compose.onAllNodes(hasClickAction() and (hasText(RecurringStrings.SECTION_SUBSCRIPTIONS) or hasText(RecurringStrings.SECTION_AUTOPAY))).fetchSemanticsNodes()
        assertEquals(2, tiles.size)
        val (subs, ap) = tiles.sortedBy { it.boundsInRoot.left }
        assertEquals("one row: the same top", subs.boundsInRoot.top, ap.boundsInRoot.top, 1f)
        assertTrue("two columns", ap.boundsInRoot.left >= subs.boundsInRoot.right)
        assertEquals("equal widths", subs.boundsInRoot.width, ap.boundsInRoot.width, 2f)
        val min = with(compose.density) { (RiyoSpacing.huge + RiyoSpacing.xxxl).toPx() }
        tiles.forEach { assertTrue("a drawn tile is tall (at least ${min}px)", it.boundsInRoot.height >= min) }
        assertTrue("no count", MioUiTestKit.allText(compose).none { s -> s.any(Char::isDigit) })
        // Each tile draws its icon above its word (drawing tiles(): icon('cal'), icon('rotate')).
        val src = File(listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }, "com/riyo/app/ui/mio/recurring/MioHomeScreen.kt").readText()
        val tile = src.substringAfter("private fun Tile(").substringBefore("\n}")
        assertTrue(tile.indexOf("RiyoIcon(glyph") in 0 until tile.indexOf("Text(label"))
        assertTrue(src.contains("Tile(RecurringStrings.SECTION_SUBSCRIPTIONS, RiyoGlyphs.Calendar") && src.contains("Tile(RecurringStrings.SECTION_AUTOPAY, RiyoGlyphs.Undo"))
    }

    // ------------------------------------------------------------------ the sections (S-02, S-04): M-2 to M-6, M-15

    @Test fun m2_whileTheKeptPartLoads_noAddByHandAndNoNotes_onBothSections_andAfterItLoadsBoth() {
        subscriptions(emptyList(), recordsLoading = true, loading = true)
        assertFalse(has(RecurringStrings.UNLISTED_MERCHANT_NOTE)); assertTrue(nodes(RouteBWords.t("W-43", "add")).isEmpty())
        assertTrue(has(RouteBWords.t("W-64")))
        show {
                AutopayContent(RecurringViews.autopay(emptyList(), 0, today, emptyList(), ShowAmounts.DEFAULT), emptyList(), ShowAmounts.DEFAULT, {}, {}, {}, {}, {}, {}, {},
                    recordsLoading = true, suggestionsLoading = true)
        }
        assertFalse(has(RecurringStrings.CANNOT_ACT)); assertTrue(nodes(RouteBWords.t("W-43", "add")).isEmpty())
        // Negative control: loaded, both are there.
        subscriptions(emptyList())
        assertTrue(nodes(RouteBWords.t("W-43", "add")).isNotEmpty()); assertTrue(has(RecurringStrings.UNLISTED_MERCHANT_NOTE))
    }

    @Test fun m3_noEmptyPossibleHeading_whenTheReadFoundNothing_butItShowsWithALoadAFaultASuggestionOrTheNote() {
        val heading = RouteBWords.t("W-40", "subscriptions")
        subscriptions(listOf(k.monthly23()))
        assertTrue("no bare heading (G-9)", nodes(heading).isEmpty())
        subscriptions(emptyList())
        assertTrue(nodes(heading).isEmpty()); assertTrue(has(RouteBWords.t("W-45")))
        subscriptions(listOf(k.monthly23()), loading = true); assertTrue(nodes(heading).isNotEmpty())
        subscriptions(listOf(k.monthly23()), fault = true); assertTrue(nodes(heading).isNotEmpty()); assertTrue(has(RouteBWords.t("W-65")))
        subscriptions(listOf(k.monthly23()), sug("Musicbox")); assertTrue(nodes(heading).isNotEmpty())
        subscriptions(listOf(k.monthly23()), answeredNote = true); assertTrue(nodes(heading).isNotEmpty())
        show { AutopayContent(RecurringViews.autopay(listOf(k.monthly23()), 0, today, emptyList(), ShowAmounts.DEFAULT), emptyList(), ShowAmounts.DEFAULT, {}, {}, {}, {}, {}, {}, {}) }
        assertTrue(nodes(RouteBWords.t("W-40", "autopay")).isEmpty())
    }

    @Test fun m4_aCantMatchRecordIsAmongTheKeptRows_andAlsoUnderW36() {
        val noKey = k.monthly23("n", "Streamflix").copy(displayName = "98765@ybl")
        subscriptions(listOf(k.monthly23("a", "Primeshop"), noKey))
        val name = RecurringViews.register(listOf(k.monthly23("a", "Primeshop"), noKey), 0, today, emptyList(), ShowAmounts.DEFAULT).rows.single { it.cantMatch }.name
        val shown = nodes(name)
        assertEquals("listed twice (V-10)", 2, shown.size)
        val w36 = top(RecurringStrings.CANT_MATCH)
        assertTrue("once among the kept rows, above W-36", shown.any { it.boundsInRoot.top < w36 })
        assertTrue("once under W-36", shown.any { it.boundsInRoot.top > w36 })
    }

    @Test fun m5_atTheCap_theSectionSaysW46AsItOpens_withTheConfiguredNumber_andNotBelowIt() {
        val two = k.CFG.copy(maxRecords = 2)
        subscriptions(listOf(k.monthly23("a", "Primeshop"), k.monthly23("b", "Musicbox")), config = two)
        assertTrue(has("You've reached 2 kept records. Remove one to add another."))
        assertTrue("near the top: under Add by hand", top("You've reached 2 kept records", substring = true) > top(RouteBWords.t("W-43", "add")))
        subscriptions(listOf(k.monthly23("a", "Primeshop")), config = two)
        assertFalse("below the cap: no cap line", has("You've reached"))
        val ap = RecurringViews.autopay(listOf(k.monthly23("a", "Primeshop"), k.monthly23("b", "Musicbox")), 0, today, emptyList(), ShowAmounts.DEFAULT, null, two)
        show { AutopayContent(ap, emptyList(), ShowAmounts.DEFAULT, {}, {}, {}, {}, {}, {}, {}) }
        assertTrue(has("You've reached 2 kept records. Remove one to add another."))
    }

    @Test fun m6_theSuggestionCardIsDrawn_labelThenMarkerThenSentence_daysAndAmountOnOneLine_buttonsThenTheLink() {
        subscriptions(emptyList(), sug())
        val label = top("Possible subscription 1 of 1"); val marker = top(RouteBWords.t("W-77"))
        val line = top("Riyo saw payments to this shop about a month apart.", substring = true)
        val days = node("23 Aug, 23 Sep, 23 Oct").boundsInRoot
        val amount = compose.onAllNodes(hasContentDescription(RouteBWords.t("W-38")), useUnmergedTree = true).fetchSemanticsNodes()
            .single { it.boundsInRoot.top > line }.boundsInRoot
        assertTrue("W-58 first (V-23)", label < marker); assertTrue("the marker before the sentence", marker < line)
        assertTrue("the days after the sentence", line < days.top)
        assertEquals("the days and the amount on one line", days.top, amount.top, 2f); assertTrue(amount.left > days.right)
        val keep = top(RecurringUiStringsRef.KEEP); val why = node(RecurringStrings.WHY_TITLE).boundsInRoot
        assertTrue("the buttons after the evidence", keep > days.top)
        assertTrue("Why on its own line under the buttons", why.top >= node(RecurringUiStringsRef.KEEP).boundsInRoot.bottom)
        assertTrue("Why is a link of its own", compose.onAllNodes(hasText(RecurringStrings.WHY_TITLE) and hasClickAction()).fetchSemanticsNodes().size == 1)
    }

    @Test fun m15_aFailedNotASubscriptionSaysW84OnThatSuggestion_notAtTheTopOfTheSection() {
        val w84 = RouteBWords.t("W-84")
        subscriptions(listOf(k.monthly23("a", "Primeshop")), sug(), failure = 0 to w84)
        assertEquals("said once", 1, nodes(w84).size)
        val at = top(w84)
        assertTrue("inside the card: after its sentence", at > top("Riyo saw payments to this shop about a month apart.", substring = true))
        assertTrue("before its buttons", at < top(RecurringUiStringsRef.KEEP))
        assertTrue("not near Add by hand", at > top(RouteBWords.t("W-40", "subscriptions")))
        // Negative control: no failure, no W-84; and the route no longer puts the failure in the cap line.
        subscriptions(listOf(k.monthly23("a", "Primeshop")), sug())
        assertTrue(nodes(w84).isEmpty())
        val src = File(listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }, "com/riyo/app/ui/mio/recurring/MioHomeScreen.kt").readText()
        listOf("onNotSubscription = ", "onNotAnAutopay = ").forEach { k -> assertFalse(k, src.substringAfter(k).substringBefore("\n").contains("capLine")) }
    }

    // ------------------------------------------------------------------ the Detail (S-03): H-2, M-7, M-8, M-10, M-17

    private fun detail(r: com.riyo.app.domain.mio.recurring.RecurringRecord, day: LocalDate = k.d(2026, 11, 30), fits: List<LocalDate> = emptyList()) {
        val d = RecurringViews.detail(r, 1, 1, day, null, k.CFG, emptyList(), emptyList(), ShowAmounts.DEFAULT, fitsMoreThanOneDays = fits)
        show { SubscriptionDetailContent(d, ShowAmounts.DEFAULT, {}, {}, {}, {}, {}, {}, {}) }
    }

    @Test fun h2_aHandMadeRecordsDetailSaysYouAddedThisAfterTheStatusWord_andAKeptOneDoesNot() {
        detail(k.monthly23().copy(youAddedThis = true))
        assertTrue(nodes("Active · You added this").isNotEmpty())
        assertTrue("in the facts card", compose.onAllNodes(hasText("Active · You added this") and hasAnyAncestor(hasTestTag("detail-facts")), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        // The drawn "Daily Yoga" case: no payment kept, and the Detail still says the owner made it.
        detail(k.monthly23().copy(youAddedThis = true, payments = emptyList()))
        assertTrue(nodes("Active · You added this").isNotEmpty())
        // Negative control.
        detail(k.monthly23())
        assertTrue(nodes("Active · You added this").isEmpty()); assertTrue(nodes("Active").isNotEmpty())
    }

    @Test fun m7_theLinesW60AndW88AreInTheirOwnCard_notInTheFactsCard() {
        val d0 = k.d(2026, 11, 29)
        val cancelledWithAutopay = (OwnerAnswers.apply(AutopayEvidence.setByOwner(k.monthly23(), AutopayStatus.ACTIVE, k.d(2026, 10, 24)), OwnerAnswer.CANCELLED, d0) as AnswerResult.Applied).record
        detail(cancelledWithAutopay, fits = listOf(k.d(2026, 10, 23)))
        listOf(RecurringStrings.CANCELLED_BUT_AUTOPAY_ACTIVE, RecurringStrings.fitsMoreThanOneOn(k.d(2026, 10, 23))).forEach { line ->
            assertTrue("$line in the lines card", compose.onAllNodes(hasText(line) and hasAnyAncestor(hasTestTag("detail-lines")), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
            assertTrue("$line not in the facts card", compose.onAllNodes(hasText(line) and hasAnyAncestor(hasTestTag("detail-facts")), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        }
        // Negative control: with no such line, there is no lines card.
        detail(k.monthly23())
        assertTrue(compose.onAllNodes(hasTestTag("detail-lines"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }

    @Test fun m8_theActionsAreAColumn_addEditChangeThenRemoveLast() {
        detail(k.monthly23())
        val order = listOf(RouteBWords.t("W-43", "payment"), RouteBWords.t("W-44"), RouteBWords.t("W-90"), RecurringStrings.REMOVE)
        val b = order.map { t -> compose.onNode(hasText(t) and hasAnyAncestor(hasTestTag("detail-actions")), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot }
        assertEquals("top to bottom: Add a payment, Edit, Change AutoPay status, Remove (V-34)", b.sortedBy { it.top }, b)
        assertTrue("one column", b.zipWithNext().all { (x, y) -> y.top >= x.bottom - 1f })
        // Remove's colour is pinned by RouteBDrawnColoursPixelTest.
    }

    @Test fun m17_theHistoryIsInACard() {
        detail(k.monthly23())
        assertTrue(compose.onAllNodes(hasText("23 Oct") and hasAnyAncestor(hasTestTag("detail-history")), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun m10_notFoundHasNoTitle_onlyBackAndW67() {
        show { RecordGoneContent {} }
        assertTrue(has(RouteBWords.t("W-67")))
        assertTrue("no heading (V-11)", compose.onAllNodes(isHeading(), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertFalse("no Subscriptions title", has(RecurringStrings.SECTION_SUBSCRIPTIONS))
        assertTrue("Back", compose.onAllNodes(hasContentDescription("Back")).fetchSemanticsNodes().isNotEmpty())
    }

    // ------------------------------------------------------------------ sheets: M-11, M-12, M-13, M-16, M-17

    @Test fun m11_theStatusSheetTicksTheCurrentStatus_asARadioList_andW84ComesAfterTheList() {
        show { AutopayStatusSheetContent(inSubscriptions = true, onPick = {}, failure = RouteBWords.t("W-84"), current = AutopayStatus.ACTIVE) }
        val opts = compose.onAllNodes(isSelectable()).fetchSemanticsNodes()
        assertEquals("three choices", 3, opts.size)
        val selected = opts.filter { it.config.getOrNull(SemanticsProperties.Selected) == true }
        assertEquals("only the current one is selected (A-17)", 1, selected.size)
        assertTrue(selected.single().config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == RouteBWords.t("W-71", "active") })
        assertTrue("announced as radio choices", opts.all { it.config.getOrNull(SemanticsProperties.Role) == androidx.compose.ui.semantics.Role.RadioButton })
        assertTrue("W-84 after the list", top(RouteBWords.t("W-84")) > opts.maxOf { it.boundsInRoot.top })
        // Negative control: another current status moves the tick.
        show { AutopayStatusSheetContent(inSubscriptions = true, onPick = {}, current = AutopayStatus.INACTIVE) }
        val sel2 = compose.onAllNodes(isSelectable()).fetchSemanticsNodes().single { it.config.getOrNull(SemanticsProperties.Selected) == true }
        assertTrue(sel2.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == RouteBWords.t("W-71", "off") })
    }

    @Test fun m12_m13_theKeepSheetSaysUsualAmountBesideTheAmount_andARefusalComesRightAfterHowOften_beforeTheNotes() {
        val w46 = RouteBWords.fill("W-46", "n" to "50")
        show { KeepSheetContent("Streamflix", "₹499", {}, {}, interval = RecurringInterval.MONTHLY, refusal = w46) }
        val usual = node(RouteBWords.t("W-49", "usual")).boundsInRoot; val amount = node("₹499").boundsInRoot
        assertEquals("one row (M-12)", usual.top, amount.top, 2f); assertTrue(amount.left > usual.right)
        val refusal = top(w46)
        assertTrue("after the How often choices", refusal > top("monthly"))
        assertTrue("before the notes", refusal < top(RecurringStrings.PRIVACY_RECORDS))
        assertTrue("an alert, with its icon line (V-36)", liveRegion(w46) == LiveRegionMode.Assertive)
    }

    @Test fun m13_onTheFormsEachRefusalIsAtItsField_andM14_aBlankNameAndAMissingAmountShowBoth() {
        val w74 = RouteBWords.t("W-74"); val w76 = RouteBWords.t("W-76")
        show { AddByHandForm(false, { _, _, _, _ -> }, {}, refusal = FormRefusals(name = w74, amount = w76)) }
        val name = top(RouteBWords.t("W-71", "name")); val amount = top(RouteBWords.t("W-71", "amount")); val often = top(RouteBWords.t("W-71", "often"))
        assertTrue("W-74 at the Name field", top(w74) in name..amount)
        assertTrue("W-76 at the Amount field", top(w76) in amount..often)
        assertTrue(liveRegion(w74) == LiveRegionMode.Assertive && liveRegion(w76) == LiveRegionMode.Assertive)
        // The consent sheet: W-76 at its Amount field, before the notes; another refusal under the field.
        show { AutopayConsentSheetContent("Insurer", "", {}, {}, {}, refusal = w76) }
        assertTrue(top(w76) > top(RouteBWords.t("W-71", "amount")) && top(w76) < top(RecurringStrings.PRIVACY_RECORDS))
        // M-14 through the route and the real view model: Save on an empty form says both, at once, and writes nothing.
        val c = ApplicationProvider.getApplicationContext<RiyoApplication>().container
        val before = MioUiTestKit.a22(c.database)
        show { AddRoute(autopay = false, onDone = {}, vm = RecurringViewModel(c) { emptyList() }) }
        compose.onNode(hasText(RouteBWords.t("W-72", "save")) and hasClickAction()).performClick(); compose.waitForIdle()
        assertTrue(has(w74)); assertTrue(has(w76))
        assertEquals("nothing written", before, MioUiTestKit.a22(c.database))
    }

    @Test fun m16_whyListsEachPaymentsDayWithItsAmount_maskedWhileHidden() {
        val row = RecurringViews.suggestionRows(sug(), ShowAmounts.DEFAULT).single()
        assertEquals(listOf("23 Aug", "23 Sep", "23 Oct"), row.whyDays)
        show { WhySheetContent(row) }
        listOf("23 Aug", "23 Sep", "23 Oct").forEach { day ->
            val d = node(day).boundsInRoot
            val masks = compose.onAllNodes(hasContentDescription(RouteBWords.t("W-38")), useUnmergedTree = true).fetchSemanticsNodes()
            assertTrue("$day has its amount on its row", masks.any { kotlin.math.abs(it.boundsInRoot.top - d.top) < 2f && it.boundsInRoot.left > d.right })
        }
        // Shown: the amounts.
        show { WhySheetContent(RecurringViews.suggestionRows(sug(), ShowAmounts.DEFAULT.reveal()).single()) }
        assertEquals(3, nodes("₹499").size)
    }

    @Test fun m17_dangerFirstInAColumn_onRemoveAll_andTheSheetsSitOnTheSheetNotInACard() {
        show { RemoveAllSheetContent({}, {}) }
        val remove = node(RouteBWords.t("W-47", "remove")).boundsInRoot; val cancel = node(RouteBWords.t("W-47", "cancel")).boundsInRoot
        assertTrue("Remove all first, Cancel under it", cancel.top >= remove.bottom - 1f)
        val src = File(listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }, "com/riyo/app/ui/mio/recurring")
        val bodies = listOf("RecurringScreens.kt" to listOf("fun KeepSheetContent(", "fun RemoveAllSheetContent(", "fun RemoveNowSheetContent("),
            "RecurringSheets.kt" to listOf("fun AutopayConsentSheetContent(", "fun RemoveRecordSheetContent(", "fun AutopayStatusSheetContent("))
        bodies.forEach { (f, fns) -> val t = File(src, f).readText(); fns.forEach { fn -> assertFalse("$fn has no card", t.substringAfter(fn).substringBefore("\n}").contains("RiyoCard")) } }
        // The drawn loading dots on every W-64 (no plain W-64 line is left), and the Cancelled header's chevron.
        val screens = File(src, "RecurringScreens.kt").readText()
        assertTrue(screens.substringAfter("fun LoadingLine(").substringBefore("\n}").contains("listOf(RiyoOpacity.subtle, RiyoOpacity.disabled, RiyoOpacity.tint)"))
        src.listFiles()!!.filter { it.extension == "kt" }.forEach { f -> assertFalse(f.name, f.readText().contains("StatusLine(RecurringUiStrings.LOADING)")) }
        val header = screens.substringAfter("private fun CancelledHeader(").substringBefore("\n}")
        assertTrue(header.contains("RiyoGlyphs.ChevronUp else RiyoGlyphs.ChevronDown"))
    }

    @Test fun m17_theAddByHandFormSaysItsSection_andTheHiddenEditFormShowsReadOnlyMaskedFields() {
        show { AddByHandForm(false, { _, _, _, _ -> }, {}) }
        assertTrue(nodes(RecurringStrings.SECTION_SUBSCRIPTIONS).isNotEmpty())
        show { AddByHandForm(true, { _, _, _, _ -> }, {}) }
        assertTrue(nodes(RecurringStrings.SECTION_AUTOPAY).isNotEmpty())
        show { EditForm(null, hiddenName = "Subscription 1 of 1", interval = RecurringInterval.MONTHLY, allowUnknown = false, onSave = { _, _, _ -> }, onCancel = {}) }
        val masked = compose.onAllNodes(hasText(ShowAmounts.MASK), useUnmergedTree = true).fetchSemanticsNodes().filter { it.config.contains(SemanticsProperties.EditableText) }
        assertEquals("two field boxes holding the mask", 2, masked.size)
        assertTrue("read-only", compose.onAllNodes(hasText(ShowAmounts.MASK) and hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }

    // ------------------------------------------------------------------ Add a payment (S-08): H-3

    @Test fun h3_theDayIsATextField_startingWithToday_withNoPlatformPickerAndNoPlatformWords() {
        val day = LocalDate.of(2026, 11, 29)
        show { AddPaymentForm(day, { _, _ -> }, {}) }
        val field = compose.onAllNodes(hasText("29 Nov") and hasSetTextAction()).fetchSemanticsNodes()
        assertEquals("the Day is a text field holding today's day (V-13)", 1, field.size)
        listOf("OK", "Select date", "Selected date", "Switch to", "Year").forEach { w -> assertFalse(w, MioUiTestKit.allText(compose).any { it == w || it.startsWith(w) }) }
        val forms = File(listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }, "com/riyo/app/ui/mio/recurring/RecurringForms.kt").readText()
        listOf("DatePicker", "android.R.string", "stringResource").forEach { assertFalse(it, forms.contains(it)) }
    }

    @Test fun h3_anUnreadableDayOrOneAfterToday_isRefusedAtTheDayWithBD01_andNothingIsWritten() {
        val c = ApplicationProvider.getApplicationContext<RiyoApplication>().container
        val made = runBlocking { c.mioRecurring.createByHand("Gym Club", 49_900L, RecurringInterval.MONTHLY, true, AutopayStatus.UNKNOWN, LocalDate.now()) } as RecurringWrite.Ok
        val vm = RecurringViewModel(c) { emptyList() }
        var done = 0
        show { AddPaymentRoute(made.value.id, onDone = { done++ }, vm = vm) }
        compose.waitUntil(20_000) { compose.onAllNodes(hasText(RouteBWords.t("W-71", "day"))).fetchSemanticsNodes().isNotEmpty() }
        val dayField = hasText(RecurringStrings.day(LocalDate.now())) and hasSetTextAction()
        val amountField = hasText(RouteBWords.t("W-71", "amount")) and hasSetTextAction()
        compose.onNode(amountField).performTextReplacement("499")
        compose.onNode(dayField).performTextReplacement("31 Nov")
        compose.onNode(hasText(RouteBWords.t("W-72", "save")) and hasClickAction()).performClick(); compose.waitForIdle()
        assertTrue(has(RouteBWords.t("BD-01")))
        assertTrue("at the Day: above the Amount", top(RouteBWords.t("BD-01")) < top(RouteBWords.t("W-71", "amount")))
        assertTrue("nothing written", runBlocking { c.mioRecurring.record(made.value.id) }!!.payments.isEmpty())
        assertEquals(0, done)
        // Negative control: a readable day not after today (today itself) is saved, as typed.
        val ok = LocalDate.now()
        compose.onNode(hasText("31 Nov") and hasSetTextAction()).performTextReplacement(RecurringStrings.day(ok))
        compose.onNode(hasText(RouteBWords.t("W-72", "save")) and hasClickAction()).performClick()
        MioUiTestKit.idleUntil { done == 1 }
        assertEquals(ok, runBlocking { c.mioRecurring.record(made.value.id) }!!.payments.single().day)
    }

    // ------------------------------------------------------------------ the 09d1018b re-check: N-1 and N-2

    /**
     * N-1 (Master's choice: key the failure by the row's merchantKey and clear it when that row leaves): "Not a subscription" fails
     * on the second of three suggestions, then the owner puts that suggestion aside with Not now. The card that moves into its
     * place says no W-84. Negative control: the old position-keyed failure (ref 1) would have landed on that other shop's card.
     */
    @Test fun n1_aFailedNotASubscriptionStaysWithItsShop_andNeverMovesToTheCardThatTakesItsPlace() {
        val w84 = RouteBWords.t("W-84")
        val three = RecurringSuggestions.compute(
            k.series("Streamflix", k.d(2026, 8, 23), k.d(2026, 9, 23), k.d(2026, 10, 23)) + k.series("Musicbox", k.d(2026, 8, 24), k.d(2026, 9, 24), k.d(2026, 10, 24)) +
                k.series("Primeshop", k.d(2026, 8, 25), k.d(2026, 9, 25), k.d(2026, 10, 25)),
            emptyList(), emptyList(), { false }, k.CFG, k.zone)
        val rows = RecurringViews.suggestionRows(three, ShowAmounts.DEFAULT)
        assertEquals("three suggestions", 3, rows.size)
        val failed = rows[1] to w84
        assertEquals("said on the card that failed", 1 to w84, com.riyo.app.ui.mio.recurring.failureOn(rows, failed))
        subscriptions(emptyList(), three, failure = com.riyo.app.ui.mio.recurring.failureOn(rows, failed))
        assertEquals(1, nodes(w84).size)
        // Not now on that suggestion: it leaves the list for the visit and the third moves into its place (ref 1).
        val after = Suggestions(three.subscriptions.filter { it.merchantKey != failed.first.merchantKey }, three.insufficient, three.autopay)
        val rows2 = RecurringViews.suggestionRows(after, ShowAmounts.DEFAULT)
        assertTrue("another shop is now at ref 1", rows2[1].merchantKey != failed.first.merchantKey)
        assertEquals("no failure on any card once that suggestion has left", null, com.riyo.app.ui.mio.recurring.failureOn(rows2, failed))
        subscriptions(emptyList(), after, failure = com.riyo.app.ui.mio.recurring.failureOn(rows2, failed))
        assertTrue("the card that moved into its place says no W-84", nodes(w84).isEmpty())
        // Negative control: the 09d1018b keying by position would have said W-84 on that other card.
        subscriptions(emptyList(), after, failure = 1 to w84)
        assertEquals(1, nodes(w84).size)
        // The routes remember the failed row, map it through failureOn (by its shop key, in RecurringViewModel.kt, never a screen
        // file), and clear it when the row leaves.
        val src = File(listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }, "com/riyo/app/ui/mio/recurring/MioHomeScreen.kt").readText()
        assertEquals(2, Regex("""notThisFailed = \(o as\? WriteOutcome\.Failed\)\?\.let \{ row to it\.words \}""").findAll(src).count())
        assertEquals(2, Regex("""suggestionFailure = failureOn\(rows, notThisFailed\)""").findAll(src).count())
        assertEquals(2, Regex("""LaunchedEffect\(rows\) \{ if \(notThisFailed != null && failureOn\(rows, notThisFailed\) == null\) notThisFailed = null \}""").findAll(src).count())
        assertFalse(src.contains("?.let { ref to it.words }"))
    }

    /** Every node's spoken error (SemanticsProperties.Error), across the whole tree. */
    private fun errors(): List<String> = compose.onAllNodes(androidx.compose.ui.test.isRoot(), useUnmergedTree = true).fetchSemanticsNodes().flatMap { root ->
        fun walk(n: SemanticsNode): List<String> = listOfNotNull(n.config.getOrNull(SemanticsProperties.Error)) + n.children.flatMap(::walk)
        walk(root)
    }
    private fun fieldError(label: String): String? =
        compose.onNode(hasText(label) and hasSetTextAction()).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Error)

    /**
     * N-2 (Master's choice: each refused field's spoken error is the refusal's own listed words): on every refused field, the
     * Error semantics is the refusal (W-74, W-76, BD-01), and no node anywhere says the library's "Invalid input". Negative
     * control: a field with no refusal has no spoken error.
     */
    @Test fun n2_eachRefusedFieldSpeaksItsOwnRefusal_neverInvalidInput() {
        val w74 = RouteBWords.t("W-74"); val w76 = RouteBWords.t("W-76"); val bd01 = RouteBWords.t("BD-01")
        val name = RouteBWords.t("W-71", "name"); val amount = RouteBWords.t("W-71", "amount"); val day = RouteBWords.t("W-71", "day")
        show { AddByHandForm(false, { _, _, _, _ -> }, {}, refusal = FormRefusals(name = w74, amount = w76)) }
        assertEquals(w74, fieldError(name)); assertEquals(w76, fieldError(amount))
        assertFalse("no Invalid input", errors().any { it.contains("Invalid input") })
        show { AddPaymentForm(LocalDate.of(2026, 11, 29), { _, _ -> }, {}, refusal = FormRefusals(day = bd01)) }
        assertEquals(bd01, fieldError(day))
        assertEquals("negative control: the Amount was not refused", null, fieldError(amount))
        assertFalse(errors().any { it.contains("Invalid input") })
        show { AutopayConsentSheetContent("Insurer", "", {}, {}, {}, refusal = w76) }
        assertEquals(w76, fieldError(amount))
        assertFalse(errors().any { it.contains("Invalid input") })
        // A refusal that is not about the field leaves the field with no spoken error.
        show { AutopayConsentSheetContent("Insurer", "", {}, {}, {}, refusal = RouteBWords.t("W-84")) }
        assertEquals(null, fieldError(amount))
        show { EditForm(Pair("Gym", "499"), hiddenName = "Subscription 1 of 1", interval = RecurringInterval.MONTHLY, allowUnknown = false,
            onSave = { _, _, _ -> }, onCancel = {}, refusal = FormRefusals(name = RouteBWords.t("W-75"))) }
        assertEquals(RouteBWords.t("W-75"), fieldError(name))
        assertFalse(errors().any { it.contains("Invalid input") })
        // No form or sheet sets Material's isError, which is what brings "Invalid input".
        val dir = File(listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }, "com/riyo/app/ui/mio/recurring")
        dir.listFiles()!!.filter { it.extension == "kt" }.forEach { f ->
            assertFalse(f.name, f.readLines().filterNot { it.trimStart().startsWith("*") || it.trimStart().startsWith("//") }.any { it.contains("isError") })
        }
    }

    private fun liveRegion(t: String): LiveRegionMode? {
        // The text's own node or the merged line it sits in.
        val n = node(t)
        var p: SemanticsNode? = n
        while (p != null) { p.config.getOrNull(SemanticsProperties.LiveRegion)?.let { return it }; p = p.parent }
        return null
    }

    /** The section button words, from the one table. */
    private object RecurringUiStringsRef { val KEEP get() = RouteBWords.t("W-41", "keep") }
}
