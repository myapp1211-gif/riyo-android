package com.riyo.app.ui.mio

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.data.repository.RecurringWrite
import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.domain.mio.recurring.AutopayNotice
import com.riyo.app.domain.mio.recurring.AutopayStatus
import com.riyo.app.domain.mio.recurring.DetailState
import com.riyo.app.domain.mio.recurring.RecurringInterval
import com.riyo.app.domain.mio.recurring.RecurringRecord
import com.riyo.app.domain.mio.recurring.RecurringStrings
import com.riyo.app.domain.mio.recurring.RecurringTestKit
import com.riyo.app.domain.mio.recurring.RecurringViews
import com.riyo.app.domain.mio.recurring.RouteBWords
import com.riyo.app.evidence.Provenance
import com.riyo.app.evidence.SourceKind
import com.riyo.app.ui.mio.recurring.RecordGoneContent
import com.riyo.app.ui.mio.recurring.RecurringViewModel
import com.riyo.app.ui.mio.recurring.SubscriptionDetailContent
import com.riyo.app.ui.mio.recurring.WriteOutcome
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
import java.time.LocalDate

/** Mio MB-2 T-03 (plan R5 section 3; spec S-03, S-03a, S-03b, S-03c; E-15 (3) and (8)). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class RouteBDetailUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val k = RecurringTestKit
    private fun has(t: String) = MioUiTestKit.has(compose, t)
    private fun render(d: DetailState) = compose.setContent { RiyoTheme(dark = false) { SubscriptionDetailContent(d, ShowAmounts.DEFAULT, {}, {}, {}, {}, {}, {}, {}) } }
    private fun detail(r: RecurringRecord, day: LocalDate, notices: List<AutopayNotice> = emptyList(), windowStart: LocalDate? = null, fromAutopay: Boolean = false) =
        RecurringViews.detail(r, 1, 1, day, null, k.CFG, notices, emptyList(), ShowAmounts.DEFAULT, windowStart, fromAutopay)

    @Test fun s03a_aGoneRecordSaysW67_neverABlankPage() {
        compose.setContent { RiyoTheme(dark = false) { RecordGoneContent {} } }
        assertTrue(has(RouteBWords.t("W-67")))
    }

    @Test fun s03b_aPastGraceCycleShowsW22_noQuestionCard_andNeverNoticeSeenWithoutCoverage() {
        val notice = listOf(AutopayNotice("streamflix", "Streamflix", k.d(2026, 11, 22)))
        render(detail(k.monthly23(), k.d(2026, 11, 30), notice))
        assertFalse(has(RecurringStrings.ANSWER_CANCELLED)); assertFalse(has("Did you cancel"))
        // OQ-7 b: the W-14 fact line beside W-22 when an AutoPay alert is in the window (and not without one: RouteBViewsTest).
        assertTrue(has(RecurringStrings.NOT_WATCHING)); assertTrue(has("An AutoPay alert was seen on 22 Nov. Riyo hasn't seen the payment itself."))
        assertEquals(com.riyo.app.domain.mio.recurring.CycleStatus.NOT_WATCHED,
            com.riyo.app.domain.mio.recurring.CycleStatuses.of(k.monthly23(), k.d(2026, 11, 30), null, k.CFG, notice.map { it.day }))
    }

    @Test fun historyIsHiddenOnARecordWithNoPayment() {
        render(detail(k.monthly23().copy(payments = emptyList(), intervalProvenance = Provenance.CONFIRMED), k.d(2026, 11, 30)))
        assertFalse(has(RouteBWords.t("W-49", "history"))); assertFalse(has(RecurringStrings.KEPT_BECAUSE))
    }

    /** R5 (R4-M1): an S-06 record's Detail shows W-21 and no expected line, while its AutoPay row shows W-08 (spec l.483). */
    @Test fun anS06RecordsDetail_showsW21AndNoW08_whileItsRowShowsW08() {
        val s06 = RecurringRecord("s06", "Insurer", "insurer", false, AutopayStatus.ACTIVE, k.d(2026, 11, 10), k.d(2026, 11, 9), 49_900L,
            RecurringInterval.UNKNOWN, null, com.riyo.app.domain.mio.recurring.RecurringLifecycle.ACTIVE, k.d(2026, 11, 10), null, Provenance.CONFIRMED,
            SourceKind.USER_CONFIRMED, k.d(2026, 11, 10), k.d(2026, 11, 10), emptyList())
        val notices = listOf(AutopayNotice("insurer", "Insurer", k.d(2026, 11, 24), k.d(2026, 11, 27)))
        val ws = com.riyo.app.domain.mio.recurring.AutopayEvidence.windowStart(k.d(2026, 11, 25), 30)
        assertEquals("Announced in an alert on 27 Nov", RecurringViews.autopay(listOf(s06), 0, k.d(2026, 11, 25), notices, ShowAmounts.DEFAULT, ws).rows.single().expectedLine)
        render(detail(s06, k.d(2026, 11, 25), notices, ws, fromAutopay = true))
        assertTrue(has(RecurringStrings.NOT_ENOUGH_HISTORY))
        assertFalse("no W-08 and no expected line anywhere on the Detail", has("Announced in an alert"))
        assertTrue(has("AutoPay 1 of 1"))
    }

    /** R5 (R4-L6): no W-09 beside the announced line; with no alert, W-09 as today (unchanged control). */
    @Test fun noW09BesideW08_andW09AsTodayWithoutAnAlert() {
        render(detail(k.monthly23(), k.d(2026, 11, 24), listOf(AutopayNotice("streamflix", "Streamflix", k.d(2026, 11, 22)))))
        assertTrue(has("Announced in an alert on 22 Nov")); assertFalse(has("Riyo waits 5 days before it asks."))
    }

    @Test fun w09AsToday_withoutAnAlert_unchangedControl() {
        render(detail(k.monthly23(), k.d(2026, 11, 24)))
        assertTrue(has("Expected around 23 Nov. Riyo waits 5 days before it asks."))
    }

    /** S-03c: an injected write fault leaves the database byte-unchanged and says W-84. */
    @Test fun s03c_aWriteFaultChangesNothingAndSaysW84() {
        val c = ApplicationProvider.getApplicationContext<RiyoApplication>().container
        val made = runBlocking { c.mioRecurring.createByHand("Gym Club", 49_900L, RecurringInterval.MONTHLY, true, AutopayStatus.UNKNOWN, LocalDate.now()) } as RecurringWrite.Ok
        val before = MioUiTestKit.a22(c.database)
        c.database.openHelper.writableDatabase.execSQL("CREATE TRIGGER mb2_t03 BEFORE UPDATE ON mio_recurring BEGIN SELECT RAISE(ABORT, 'injected'); END")
        val vm = RecurringViewModel(c) { emptyList() }
        var out: WriteOutcome? = null
        vm.edit(made.value, null, 50_000L, null) { out = it }
        MioUiTestKit.idleUntil { out != null }
        assertEquals(WriteOutcome.Failed(RouteBWords.t("W-84")), out)
        assertEquals(before, MioUiTestKit.a22(c.database))
        compose.setContent { RiyoTheme(dark = false) { SubscriptionDetailContent(detail(made.value, LocalDate.now()), ShowAmounts.DEFAULT, {}, {}, {}, {}, {}, {}, {}, failure = (out as WriteOutcome.Failed).words) } }
        assertTrue(has(RouteBWords.t("W-84")))
    }
}
