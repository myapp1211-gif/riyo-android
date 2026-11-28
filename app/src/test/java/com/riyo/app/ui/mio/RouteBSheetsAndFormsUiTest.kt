package com.riyo.app.ui.mio

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.data.repository.RecurringWrite
import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.domain.mio.recurring.AutopayEvidence
import com.riyo.app.domain.mio.recurring.AutopayNotice
import com.riyo.app.domain.mio.recurring.AutopayStatus
import com.riyo.app.domain.mio.recurring.EntrySource
import com.riyo.app.domain.mio.recurring.RecurringInterval
import com.riyo.app.domain.mio.recurring.RecurringStrings
import com.riyo.app.domain.mio.recurring.RecurringSuggestions
import com.riyo.app.domain.mio.recurring.RecurringTestKit
import com.riyo.app.domain.mio.recurring.RecurringViews
import com.riyo.app.domain.mio.recurring.RouteBWords
import com.riyo.app.evidence.Provenance
import com.riyo.app.evidence.SourceKind
import com.riyo.app.ui.mio.recurring.AutopayConsentSheetContent
import com.riyo.app.ui.mio.recurring.KeepSheetContent
import com.riyo.app.ui.mio.recurring.RecurringViewModel
import com.riyo.app.ui.mio.recurring.RemoveNowSheetContent
import com.riyo.app.ui.mio.recurring.SuggestionRead
import com.riyo.app.ui.mio.recurring.WhySheetContent
import com.riyo.app.ui.mio.recurring.WriteOutcome
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Mio MB-2 T-05 (plan R5 section 3; spec S-05 to S-14): the sheets and forms, through the real view model and database. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class RouteBSheetsAndFormsUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val k = RecurringTestKit
    private val c get() = ApplicationProvider.getApplicationContext<RiyoApplication>().container
    private fun has(t: String) = MioUiTestKit.has(compose, t)
    private fun count(t: String) = c.database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM `$t`").use { it.moveToFirst(); it.getLong(0) }
    private val today get() = LocalDate.now()

    private fun await(start: (done: (WriteOutcome) -> Unit) -> Unit): WriteOutcome {
        var out: WriteOutcome? = null
        start { out = it }
        MioUiTestKit.idleUntil { out != null }
        return out!!
    }

    /** The visit's section read, as opening a section would leave it, with one subscription and one AutoPay suggestion. */
    private fun readWithSuggestions(vm: RecurringViewModel) {
        val sug = RecurringSuggestions.compute(k.series("Streamflix", today.minusMonths(3), today.minusMonths(2), today.minusMonths(1)),
            listOf(AutopayNotice("insurer", "Insurer", today.minusDays(1))), emptyList(), { false }, k.CFG, k.zone)
        c.mioVisit.setRead(SuggestionRead.Ready(sug, emptyList(), AutopayEvidence.windowStart(today, 7), emptyMap()))
        assertEquals(1, vm.suggestionRows(c.mioVisit.read.value, emptySet(), ShowAmounts.DEFAULT).size)
    }

    @Test fun s05_theKeepSheetShowsTheRealNameAndAmount_andDoesNotChangeShowAmounts() {
        val vm = RecurringViewModel(c) { emptyList() }
        readWithSuggestions(vm)
        val (name, amount) = vm.consentText(0, autopay = false)!!
        compose.setContent { RiyoTheme(dark = false) { KeepSheetContent(name, amount, {}, {}, interval = RecurringInterval.MONTHLY) } }
        assertTrue(has("Keep Streamflix in your Subscriptions?")); assertTrue(has("₹499"))
        assertTrue(has(RecurringStrings.PRIVACY_PAYMENTS_KEPT)); assertTrue(has(RecurringStrings.LINKAGE_TOTALS_SHORT)); assertTrue(has(RecurringStrings.CANNOT_ACT))
        assertEquals(ShowAmounts.DEFAULT, c.mioVisit.show.value)
    }

    @Test fun s05_keepWritesConfirmedUserConfirmed_andTheIntervalIsConfirmedOnlyWhenChanged() {
        val vm = RecurringViewModel(c) { emptyList() }
        readWithSuggestions(vm)
        assertEquals(WriteOutcome.Done, await { vm.keep(0, RecurringInterval.MONTHLY, it) })
        val kept = runBlocking { c.mioRecurring.records() }.single()
        assertEquals(Provenance.CONFIRMED, kept.provenance); assertEquals(SourceKind.USER_CONFIRMED, kept.sourceKind)
        assertEquals("unchanged interval: still inferred", Provenance.INFERRED, kept.intervalProvenance)
        // The open section is read again after a write (here with no rows): wait for it before setting the next read.
        MioUiTestKit.idleUntil { (c.mioVisit.read.value as? SuggestionRead.Ready)?.suggestions?.subscriptions?.isEmpty() == true }
        runBlocking { c.mioRecurring.removeAll() }
        readWithSuggestions(vm)
        assertEquals(WriteOutcome.Done, await { vm.keep(0, RecurringInterval.QUARTERLY, it) })
        assertEquals(Provenance.CONFIRMED, runBlocking { c.mioRecurring.records() }.single().intervalProvenance)
    }

    @Test fun s05a_eachRefusalHasItsOwnWords_andWritesNothing() {
        assertEquals(WriteOutcome.Refused(RouteBWords.t("W-73")), RecurringViewModel.outcomeOf(RecurringWrite.Invalid("name"), "shop@home"))
        assertEquals(WriteOutcome.Refused(RouteBWords.t("W-74")), RecurringViewModel.outcomeOf(RecurringWrite.Invalid("name"), "  "))
        assertEquals(WriteOutcome.Refused(RouteBWords.t("W-75")), RecurringViewModel.outcomeOf(RecurringWrite.Invalid("name"), "9876543210"))
        assertEquals(WriteOutcome.Refused(RouteBWords.t("W-76")), RecurringViewModel.outcomeOf(RecurringWrite.Invalid("amount"), "X"))
        val vm = RecurringViewModel(c) { emptyList() }
        val before = MioUiTestKit.a22(c.database)
        assertEquals(WriteOutcome.Refused(RouteBWords.t("W-74")), await { vm.createByHand("", 49_900L, RecurringInterval.MONTHLY, true, AutopayStatus.UNKNOWN, it) })
        assertEquals(before, MioUiTestKit.a22(c.database))
    }

    @Test fun s06_theAutopayConsent_amountStartsEmpty_W76OnEmpty_andKeepWritesActiveWithTodaysDay() {
        val vm = RecurringViewModel(c) { emptyList() }
        readWithSuggestions(vm)
        val (name, amount) = vm.consentText(0, autopay = true)!!
        assertEquals("", amount)
        compose.setContent { RiyoTheme(dark = false) { AutopayConsentSheetContent(name, amount, {}, {}, {}) } }
        assertTrue(has("Keep Insurer in your AutoPay list?"))
        assertEquals(WriteOutcome.Refused(RouteBWords.t("W-76")), await { vm.keepAutopay(0, null, it) })
        assertEquals(0L, count("mio_recurring"))
        assertEquals(WriteOutcome.Done, await { vm.keepAutopay(0, 49_900L, it) })
        val r = runBlocking { c.mioRecurring.records() }.single()
        assertEquals(AutopayStatus.ACTIVE, r.autopayStatus); assertEquals(today, r.autopayConfirmedDay); assertEquals(false, r.inSubscriptions)
    }

    @Test fun s07_s08_s09_handMadeRecords_paymentsAndEdits() {
        val vm = RecurringViewModel(c) { emptyList() }
        assertEquals(WriteOutcome.Done, await { vm.createByHand("Gym Club", 49_900L, RecurringInterval.MONTHLY, true, AutopayStatus.UNKNOWN, it) })
        val made = runBlocking { c.mioRecurring.records() }.single()
        assertEquals(SourceKind.USER_CREATED, made.sourceKind); assertTrue(made.youAddedThis)
        assertEquals(WriteOutcome.Done, await { vm.addPayment(made.id, today.plusDays(3), 49_900L, it) })
        val withPay = runBlocking { c.mioRecurring.record(made.id) }!!
        assertEquals(EntrySource.HAND_ADDED, withPay.payments.single().entrySource)
        assertEquals("not after today", today, withPay.payments.single().day)
        // S-09 (OQ-8 a): a hand-made record stays USER_CREATED after an edit; a stated interval is CONFIRMED and never overwritten.
        assertEquals(WriteOutcome.Done, await { vm.edit(withPay, null, 52_000L, RecurringInterval.QUARTERLY, it) })
        val edited = runBlocking { c.mioRecurring.record(made.id) }!!
        assertEquals(SourceKind.USER_CREATED, edited.sourceKind); assertEquals(RecurringInterval.QUARTERLY, edited.interval); assertEquals(Provenance.CONFIRMED, edited.intervalProvenance)
        assertEquals(52_000L, edited.typicalAmountMinor)
    }

    @Test fun s10_removeDeletesTheRecordAndItsEntries_writesNoCode_andAFaultSaysW94() {
        val vm = RecurringViewModel(c) { emptyList() }
        await { vm.createByHand("Gym Club", 49_900L, RecurringInterval.MONTHLY, true, AutopayStatus.UNKNOWN, it) }
        val id = runBlocking { c.mioRecurring.records() }.single().id
        await { vm.addPayment(id, today, 49_900L, it) }
        c.database.openHelper.writableDatabase.execSQL("CREATE TRIGGER mb2_t05 BEFORE DELETE ON mio_recurring BEGIN SELECT RAISE(ABORT, 'injected'); END")
        val before = MioUiTestKit.a22(c.database)
        assertEquals(WriteOutcome.Failed(RouteBWords.t("W-94", "one")), await { vm.remove(id, it) })
        assertEquals("nothing removed", before, MioUiTestKit.a22(c.database))
        c.database.openHelper.writableDatabase.execSQL("DROP TRIGGER mb2_t05")
        val codes = count("mio_recurring_dismissed")
        assertEquals(WriteOutcome.Done, await { vm.remove(id, it) })
        assertEquals(0L, count("mio_recurring")); assertEquals(0L, count("mio_recurring_payments")); assertEquals("no code (OQ-4 a)", codes, count("mio_recurring_dismissed"))
    }

    @Test fun s12_removeAll_everyRecordAndEntryGo_theCodesStay_andW91IsTrue() {
        val vm = RecurringViewModel(c) { emptyList() }
        await { vm.createByHand("Gym Club", 49_900L, RecurringInterval.MONTHLY, true, AutopayStatus.UNKNOWN, it) }
        runBlocking { c.mioRecurring.dismiss("somewhere", today) }
        val codes = MioUiTestKit.a22(c.database).getValue("mio_recurring_dismissed")
        assertEquals(WriteOutcome.Done, await { vm.removeAll(it) })
        assertEquals(0L, count("mio_recurring")); assertEquals(0L, count("mio_recurring_payments"))
        assertEquals("\"Not a subscription\" answers are kept", codes, MioUiTestKit.a22(c.database).getValue("mio_recurring_dismissed"))
        // "Riyo may suggest these shops again": Remove all made no code.
        assertEquals(codes.size.toLong(), count("mio_recurring_dismissed"))
    }

    @Test fun s13_notASubscriptionWritesOneCodeRow() {
        val vm = RecurringViewModel(c) { emptyList() }
        readWithSuggestions(vm)
        val row = vm.suggestionRows(c.mioVisit.read.value, emptySet(), ShowAmounts.DEFAULT).single()
        val before = count("mio_recurring_dismissed")
        assertEquals(WriteOutcome.Done, await { vm.notThis(row, it) })
        assertEquals(before + 1, count("mio_recurring_dismissed")); assertEquals(0L, count("mio_recurring"))
        assertTrue(vm.suggestionRows(c.mioVisit.read.value, c.mioVisit.notNow.value + c.mioVisit.answered.value, ShowAmounts.DEFAULT).isEmpty())
    }

    @Test fun s11_s14_theRemoveNowSheetUsesTheHiddenName_andWhyListsExactlyTheSuggestionsDays() {
        val sug = RecurringSuggestions.compute(k.series("Streamflix", k.d(2026, 8, 23), k.d(2026, 9, 23), k.d(2026, 10, 23)), emptyList(), emptyList(), { false }, k.CFG, k.zone)
        val row = RecurringViews.suggestionRows(sug, ShowAmounts.DEFAULT).single()
        compose.setContent {
            RiyoTheme(dark = false) {
                Column {
                    RemoveNowSheetContent(RecurringStrings.removeNow(RecurringStrings.hiddenSubscription(1, 1)), {}, {})
                    WhySheetContent(row)
                }
            }
        }
        assertTrue(has("Remove Subscription 1 of 1 from your list now?")); assertTrue(!has("Streamflix"))
        assertTrue(has("Riyo saw payments to this shop on 23 Aug, 23 Sep, 23 Oct, about a month apart."))
        assertTrue(MioUiTestKit.allText(compose).none { it.any(Char::isDigit) && it.contains("₹") })
    }
}
