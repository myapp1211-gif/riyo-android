package com.riyo.app.ui.mio

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.domain.mio.recurring.AutopayEvidence
import com.riyo.app.domain.mio.recurring.AutopayNotice
import com.riyo.app.domain.mio.recurring.AutopayStatus
import com.riyo.app.domain.mio.recurring.RecurringInterval
import com.riyo.app.domain.mio.recurring.RecurringLifecycle
import com.riyo.app.domain.mio.recurring.RecurringRecord
import com.riyo.app.domain.mio.recurring.RecurringStrings
import com.riyo.app.domain.mio.recurring.RecurringTestKit
import com.riyo.app.domain.mio.recurring.RecurringViews
import com.riyo.app.domain.mio.recurring.RouteBWords
import com.riyo.app.domain.mio.recurring.SuggestionRow
import com.riyo.app.evidence.Provenance
import com.riyo.app.evidence.SourceKind
import com.riyo.app.ui.mio.recurring.AutopayContent
import com.riyo.app.ui.mio.recurring.RecurringViewModel
import com.riyo.app.ui.mio.recurring.SuggestionRead
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Mio MB-2 T-04 (plan R5 section 3; spec S-04, S-04a to S-04e; E-15 (4)). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class RouteBAutopayUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val k = RecurringTestKit
    private fun has(t: String) = MioUiTestKit.has(compose, t)
    private val today = LocalDate.of(2026, 11, 25)

    /** S-06: AutoPay-only, UNKNOWN interval, kept from an alert of 9 Nov. */
    private val s06 = RecurringRecord("s06", "Insurer", "insurer", false, AutopayStatus.ACTIVE, k.d(2026, 11, 10), k.d(2026, 11, 9), 49_900L,
        RecurringInterval.UNKNOWN, null, RecurringLifecycle.ACTIVE, k.d(2026, 11, 10), null, Provenance.CONFIRMED, SourceKind.USER_CONFIRMED,
        k.d(2026, 11, 10), k.d(2026, 11, 10), emptyList())
    private val alert = listOf(AutopayNotice("insurer", "Insurer", k.d(2026, 11, 24), k.d(2026, 11, 27)))

    private fun render(records: List<RecurringRecord>, read: SuggestionRead, suggestions: List<SuggestionRow> = emptyList()) {
        val ready = read as? SuggestionRead.Ready
        val st = RecurringViews.autopay(records, 0, today, ready?.notices.orEmpty(), ShowAmounts.DEFAULT, ready?.windowStart)
        compose.setContent {
            RiyoTheme(dark = false) {
                AutopayContent(st, suggestions, ShowAmounts.DEFAULT, {}, {}, {}, {}, {}, {}, {},
                    suggestionsLoading = read is SuggestionRead.Loading, suggestionsFault = read is SuggestionRead.Fault)
            }
        }
    }
    private fun ready() = SuggestionRead.Ready(com.riyo.app.domain.mio.recurring.Suggestions(emptyList(), emptyList(), emptyList()), alert, AutopayEvidence.windowStart(today, 30), emptyMap())

    @Test fun s04e_theA22_21LineShowsOnceTheNoticesAreRead() {
        render(listOf(s06), ready())
        assertTrue(has("Announced in an alert on 27 Nov"))
        assertTrue(has("AutoPay 1 of 1")); assertFalse(has("Subscription 1 of 1"))
        assertTrue(has("Last AutoPay alert seen 24 Nov"))
    }

    @Test fun s04a_whileLoading_noW08_noW21_noW57_andW64() {
        render(listOf(s06), SuggestionRead.Loading)
        assertFalse(has("Announced in an alert")); assertFalse(has(RecurringStrings.NOT_ENOUGH_HISTORY)); assertFalse(has("Last AutoPay alert seen"))
        assertTrue(has(RouteBWords.t("W-64")))
        assertTrue("the row's other facts stay", has("AutoPay: Active (you confirmed 10 Nov)"))
    }

    @Test fun s04e_afterAFault_noW08_noW21_noW57_andW65() {
        render(listOf(s06), SuggestionRead.Fault)
        assertFalse(has("Announced in an alert")); assertFalse(has(RecurringStrings.NOT_ENOUGH_HISTORY)); assertFalse(has("Last AutoPay alert seen"))
        assertTrue(has(RouteBWords.t("W-65")))
        assertFalse(has(RouteBWords.t("W-79")))
        // Negative control: a view that fell back to lastAutopayNoticeDay would say "Announced in an alert on 9 Nov".
        assertEquals("Announced in an alert on 9 Nov", RecurringStrings.announced(s06.lastAutopayNoticeDay!!))
    }

    /** The view model's own read: an injected row-read fault is Fault (W-65), never a stand-in, and the A22 tables are unchanged. */
    @Test fun anInjectedReadFaultIsFault_andShowingTheSectionWritesNothing() {
        val c = ApplicationProvider.getApplicationContext<RiyoApplication>().container
        val before = MioUiTestKit.a22(c.database)
        val vm = RecurringViewModel(c) { throw IllegalStateException("injected") }
        vm.refresh()
        MioUiTestKit.idleUntil { vm.suggestions.value is SuggestionRead.Fault }
        assertNull("no notice line after a fault", vm.autopay(listOf(s06), vm.suggestions.value, ShowAmounts.DEFAULT).rows.single().expectedLine)
        assertEquals(before, MioUiTestKit.a22(c.database))
    }

    @Test fun itsTurnedOff_writesNothing_andTheSuggestionLeavesForThisVisitOnly() {
        val c = ApplicationProvider.getApplicationContext<RiyoApplication>().container
        val row = SuggestionRow(0, "x", "x", merchantKey = "insurer")
        val before = MioUiTestKit.a22(c.database)
        val vm = RecurringViewModel(c) { emptyList() }
        vm.putAside(row)
        assertTrue("insurer" in c.mioVisit.notNow.value)
        assertEquals("all three tables byte-unchanged", before, MioUiTestKit.a22(c.database))
        c.mioVisit.leave()
        assertTrue("a new visit offers it again", c.mioVisit.notNow.value.isEmpty())
    }

    @Test fun bannedWordsAreAbsent() {
        render(listOf(s06), ready())
        listOf("you forgot", "still paying", "wasting", "cancel now").forEach { w -> assertTrue(MioUiTestKit.allText(compose).none { it.lowercase().contains(w) }) }
    }
}
