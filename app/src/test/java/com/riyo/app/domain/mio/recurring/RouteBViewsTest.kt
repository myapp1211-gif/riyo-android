package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.domain.mio.recurring.RecurringTestKit.CFG
import com.riyo.app.domain.mio.recurring.RecurringTestKit.d
import com.riyo.app.domain.mio.recurring.RecurringTestKit.fact
import com.riyo.app.domain.mio.recurring.RecurringTestKit.monthly23
import com.riyo.app.domain.mio.recurring.RecurringTestKit.record
import com.riyo.app.domain.mio.recurring.RecurringTestKit.series
import com.riyo.app.domain.mio.recurring.RecurringTestKit.zone
import com.riyo.app.evidence.Provenance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mio MB-2 T-19 (plan R5 section 3): the pure state models of the Route B screens. */
class RouteBViewsTest {
    private val hidden = ShowAmounts.DEFAULT
    private val shown = ShowAmounts.DEFAULT.reveal()
    private fun det(r: RecurringRecord, day: java.time.LocalDate, s: ShowAmounts = hidden, notices: List<AutopayNotice> = emptyList(), fits: List<java.time.LocalDate> = emptyList(), config: RecurringConfig = CFG) =
        RecurringViews.detail(r, 1, 1, day, null, config, notices, emptyList(), s, fitsMoreThanOneDays = fits)

    @Test fun theAutopayListHidesNamesAsAutopayNofN_andTheDetailOpenedFromItToo() {
        val a = AutopayEvidence.setByOwner(monthly23("a", "Streamflix"), AutopayStatus.ACTIVE, d(2026, 10, 24))
        val b = AutopayEvidence.setByOwner(monthly23("b", "Musicbox"), AutopayStatus.INACTIVE, d(2026, 10, 24))
        val st = RecurringViews.autopay(listOf(a, b), 0, d(2026, 11, 1), emptyList(), hidden)
        assertEquals(listOf("AutoPay 1 of 2", "AutoPay 2 of 2"), st.rows.map { it.name })
        assertTrue(st.rows.none { it.name.startsWith("Subscription") })
        assertEquals(listOf("You have an active AutoPay for AutoPay 1 of 2."), st.infoLines)
        assertEquals("AutoPay 2 of 2", RecurringViews.detail(b, 2, 2, d(2026, 11, 1), null, CFG, emptyList(), emptyList(), hidden, fromAutopay = true).name)
        assertEquals("Subscription 2 of 2", RecurringViews.detail(b, 2, 2, d(2026, 11, 1), null, CFG, emptyList(), emptyList(), hidden).name)
    }

    @Test fun theHiddenQuestionAndTheIntervalLines() {
        val q = RecurringViews.detail(monthly23(), 1, 1, d(2026, 11, 29), CycleStatuses.ALWAYS_COVERED, CFG, emptyList(), emptyList(), hidden)
        assertEquals("Did you cancel this subscription?", q.question)
        assertEquals("Did you cancel your Streamflix subscription?", RecurringViews.detail(monthly23(), 1, 1, d(2026, 11, 29), CycleStatuses.ALWAYS_COVERED, CFG, emptyList(), emptyList(), shown).question)
        assertEquals("Looks monthly, from the payments you've kept", q.intervalLine)
        val said = record("h", "Gym", d(2026, 10, 5), intervalProvenance = Provenance.CONFIRMED)
        assertEquals("You said monthly", det(said, d(2026, 10, 20)).intervalLine)
        assertFalse(q.intervalLine.contains("worked out from"))
    }

    @Test fun theAmountChangeLine_atOrBeyondTheBand_bothFigures_noCause_hiddenForm() {
        val base = record("c", "Streamflix", d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23))
        fun withLast(minor: Long) = base.copy(payments = base.payments.dropLast(1) + RecurringPayment(d(2026, 10, 23), minor))
        assertEquals("Your Streamflix payment changed from ₹499 to ₹549.", det(withLast(54_900L), d(2026, 11, 1), shown).amountChangeLine)
        assertEquals("Your Subscription 1 of 1 payment changed from •••• to ••••.", det(withLast(54_900L), d(2026, 11, 1)).amountChangeLine)
        assertEquals("exactly 5 %", "Your Streamflix payment changed from ₹499 to ₹523.95.", det(withLast(52_395L), d(2026, 11, 1), shown).amountChangeLine)
        assertNull("below the band", det(withLast(51_000L), d(2026, 11, 1), shown).amountChangeLine)
        assertNull("a test config with another band", det(withLast(54_900L), d(2026, 11, 1), shown, config = CFG.copy(amountChangeRelative = 0.2)).amountChangeLine)
        listOf("price", "increase", "because", "plan").forEach { w -> assertFalse(w, det(withLast(54_900L), d(2026, 11, 1), shown).amountChangeLine!!.lowercase().contains(w)) }
    }

    @Test fun aPaymentAfterCancelled_theOptionalW60_andACancelledRecordHasNoExpectedLineAndNoQuestion() {
        val cancelled = (OwnerAnswers.apply(monthly23(), OwnerAnswer.CANCELLED, d(2026, 11, 29)) as AnswerResult.Applied).record
        val later = RecordUpdates.attach(cancelled, fact("Streamflix", d(2026, 12, 23)), PaymentRole.CYCLE, "z", d(2026, 12, 23), CFG)
        assertEquals(RecurringLifecycle.USER_CONFIRMED_CANCELLED, later.lifecycle)
        assertEquals("A payment from Streamflix appeared on 23 Dec after you marked it cancelled.", det(later, d(2026, 12, 24), shown).afterCancelledLine)
        assertNull(det(cancelled, d(2026, 12, 24), shown).afterCancelledLine)
        val withAutopay = AutopayEvidence.setByOwner(cancelled, AutopayStatus.ACTIVE, d(2026, 11, 30))
        assertEquals("You marked this cancelled. You told Riyo its AutoPay is active.", det(withAutopay, d(2026, 12, 1)).cancelledAutopayLine)
        assertNull(det(monthly23(), d(2026, 12, 1)).cancelledAutopayLine)
        val dc = RecurringViews.detail(cancelled, 1, 1, d(2027, 3, 1), CycleStatuses.ALWAYS_COVERED, CFG, emptyList(), emptyList(), hidden)
        assertNull(dc.expectedLine); assertNull(dc.question); assertFalse(dc.canAnswer)
    }

    @Test fun fitsMoreThanOne_isDated_onEachRecordItFits_inMemoryOnly() {
        val big = monthly23("big", "Streamflix", 49_900L); val near = monthly23("near", "Streamflix", 48_900L)
        val p = fact("Streamflix", d(2026, 11, 23), 49_400L)
        val ids = PaymentToRecord.fitsMoreThanOne(p, listOf(big, near), CFG)
        assertEquals(setOf("big", "near"), ids.toSet())
        listOf(big, near).forEach { r -> assertEquals(listOf("23 Nov: This payment fits more than one of your subscriptions."), det(r, d(2026, 11, 24), fits = listOf(p.day)).fitsMoreThanOne) }
        assertTrue(det(big, d(2026, 11, 24)).fitsMoreThanOne.isEmpty())
    }

    @Test fun seenInAnAlert_onlyOnObservedEntries_andNoHistoryOnARecordWithNoPayment() {
        val r = monthly23().let { RecordUpdates.addByHand(it, d(2026, 11, 23), 49_900L, d(2026, 11, 23), CFG) }
        val h = det(r, d(2026, 11, 24)).history
        assertTrue(h.first().youAddedThis && !h.first().seenInAlert)
        assertTrue(h.drop(1).all { it.seenInAlert && !it.youAddedThis })
        val empty = monthly23().copy(payments = emptyList(), interval = RecurringInterval.MONTHLY, intervalProvenance = Provenance.CONFIRMED)
        val de = det(empty, d(2026, 11, 24))
        assertFalse(de.hasPayments); assertTrue(de.history.isEmpty()); assertNull(de.lastPaymentLine); assertNull(de.expectedLine)
    }

    @Test fun theW14FactLine_besideW22_statusUnchanged() {
        val notice = listOf(AutopayNotice("streamflix", "Streamflix", d(2026, 11, 22)))
        val d30 = det(monthly23(), d(2026, 11, 30), notices = notice)
        assertEquals(RecurringStrings.NOT_WATCHING, d30.cycleLine)
        assertEquals("An AutoPay alert was seen on 22 Nov. Riyo hasn't seen the payment itself.", d30.noticeLine)
        assertEquals(CycleStatus.NOT_WATCHED, CycleStatuses.of(monthly23(), d(2026, 11, 30), null, CFG, notice.map { it.day }))
        assertNull(det(monthly23(), d(2026, 11, 30)).noticeLine)
        assertNull("not before the grace has passed", det(monthly23(), d(2026, 11, 24), notices = notice).noticeLine)
    }

    @Test fun theCantMatchList_theTwoPaymentLines_andRemoveAllVisibility() {
        val noKey = monthly23("k", "Streamflix").copy(displayName = "98765@ybl")
        val reg = RecurringViews.register(listOf(monthly23(), noKey), 0, d(2026, 11, 1), emptyList(), hidden)
        assertEquals(listOf(false, true), reg.rows.sortedBy { it.recordId != "r1" }.map { it.cantMatch })
        val sug = RecurringSuggestions.compute(series("Musicbox", d(2026, 9, 23), d(2026, 10, 23)), emptyList(), emptyList(), { false }, CFG, zone)
        assertEquals(listOf("Another shop 1: Not enough history kept to tell."), RecurringViews.twoPaymentLines(sug, hidden))
        assertEquals(listOf("Musicbox: Not enough history kept to tell."), RecurringViews.twoPaymentLines(sug, shown))
        assertTrue(RecurringViews.register(listOf(monthly23()), 0, d(2026, 11, 1), emptyList(), hidden).removeAllVisible)
        assertFalse(RecurringViews.register(emptyList(), 0, d(2026, 11, 1), emptyList(), hidden).removeAllVisible)
        assertTrue("Remove all on the AutoPay section too, for a Subscriptions-only record", RecurringViews.autopay(listOf(monthly23()), 0, d(2026, 11, 1), emptyList(), hidden).removeAllVisible)
        assertFalse(RecurringViews.autopay(emptyList(), 0, d(2026, 11, 1), emptyList(), hidden).removeAllVisible)
    }

    @Test fun suggestionRows_hiddenAndShownForms_withTheirWhyLines() {
        val sug = RecurringSuggestions.compute(series("Streamflix", d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23)),
            listOf(AutopayNotice("insurer", "Insurer", d(2026, 11, 20))), emptyList(), { false }, CFG, zone)
        val h = RecurringViews.suggestionRows(sug, hidden).single()
        assertEquals("Riyo saw payments to this shop about a month apart. Keep it in your Subscriptions?", h.line)
        assertEquals("Possible subscription 1 of 1", h.label); assertEquals(ShowAmounts.MASK, h.amount)
        assertEquals("23 Aug, 23 Sep, 23 Oct", h.evidence)
        assertEquals("Riyo saw payments to this shop on 23 Aug, 23 Sep, 23 Oct, about a month apart.", h.why)
        assertTrue(h.whyAmounts.all { it == ShowAmounts.MASK })
        val s = RecurringViews.suggestionRows(sug, shown).single()
        assertEquals("Riyo saw payments to Streamflix about a month apart. Keep it in your Subscriptions?", s.line); assertNull(s.label)
        val ah = RecurringViews.autopaySuggestionRows(sug, hidden).single()
        assertEquals("Riyo saw an alert that mentions AutoPay for this shop on 20 Nov. Is this an active AutoPay?", ah.line)
        assertEquals("Possible AutoPay 1 of 1", ah.label)
        assertEquals("Riyo saw an alert that mentions AutoPay for this shop on 20 Nov.", ah.why)
        assertFalse((ah.line + ah.why + ah.evidence).contains("Insurer"))
    }

    /** The expected line names the status cycle while waiting and the open cycle once a cycle has passed unseen (E-6, Q-11 a). */
    @Test fun theExpectedLineFollowsTheOpenCycle_onceACyclePassedUnseen() {
        val m5 = record("m5", "Streamflix", d(2026, 8, 5), d(2026, 9, 5), d(2026, 10, 5))
        assertEquals("Expected around 5 Dec", det(m5, d(2026, 11, 21)).expectedLine)
        assertEquals(RecurringStrings.NOT_WATCHING, det(m5, d(2026, 11, 21)).cycleLine)
        val weekly = record("w", "Milkman", d(2026, 11, 3), d(2026, 11, 10), d(2026, 11, 17), interval = RecurringInterval.WEEKLY, intervalProvenance = Provenance.CONFIRMED)
        assertEquals("Expected around 24 Nov (based on what you said)", det(weekly, d(2026, 11, 28)).expectedLine)
        assertEquals("Expected around 24 Nov. Riyo waits 5 days before it asks.", det(weekly, d(2026, 11, 28)).cycleLine)
        assertEquals("Expected around 1 Dec (based on what you said)", det(weekly, d(2026, 11, 30)).expectedLine)
        // Negative control: today's code named 24 Nov on 30 Nov.
        assertEquals(d(2026, 11, 24), ExpectedPayment.nextExpected(weekly))
        assertEquals("Expected around 1 Dec (based on what you said)", RecurringViews.register(listOf(weekly), 0, d(2026, 11, 30), emptyList(), hidden).rows.single().expectedLine)
    }

    /**
     * R5-L3 for the announced form (the 129 re-check's L-2; Master's choice, CHOICE_LOG, 28 Nov): the "Announced in an alert" line
     * takes its alerts from the same moved expected day `e` (its floor is e − 7, RecurringWorkspaceState.kt:77, byte-unchanged), so
     * once a cycle's window has closed unseen, an alert from the old cycle no longer announces the new one.
     * m5 (monthly on the 5th, grace 5 days): the 5 Nov cycle's window ends 20 Nov; from 21 Nov the open cycle is 5 Dec (floor 28 Nov).
     */
    @Test fun theAnnouncedLineFollowsTheMovedExpectedDay_onceACycleWindowClosedUnseen() {
        val m5 = record("m5", "Streamflix", d(2026, 8, 5), d(2026, 9, 5), d(2026, 10, 5))
        fun reg(day: java.time.LocalDate, n: List<AutopayNotice>) = RecurringViews.register(listOf(m5), 0, day, n, hidden).rows.single().expectedLine
        val old = listOf(AutopayNotice("streamflix", "Streamflix", d(2026, 11, 1)))
        // 20 Nov: e is still 5 Nov (floor 29 Oct), so the 1 Nov alert announces it.
        assertEquals("Announced in an alert on 1 Nov", reg(d(2026, 11, 20), old))
        // 21 Nov: e has moved to 5 Dec (floor 28 Nov); the 1 Nov alert no longer counts, on the list and on the Detail.
        assertEquals("Expected around 5 Dec", reg(d(2026, 11, 21), old))
        assertEquals("Expected around 5 Dec", det(m5, d(2026, 11, 21), notices = old).expectedLine)
        // From the moved floor an alert announces the new cycle, and the older alert is not the one named.
        val withNew = old + AutopayNotice("streamflix", "Streamflix", d(2026, 11, 28))
        assertEquals("Announced in an alert on 28 Nov", reg(d(2026, 11, 30), withNew))
        assertEquals("Announced in an alert on 28 Nov", det(m5, d(2026, 11, 30), notices = withNew).expectedLine)
        // One day before the moved floor does not.
        assertEquals("Expected around 5 Dec", reg(d(2026, 11, 30), old + AutopayNotice("streamflix", "Streamflix", d(2026, 11, 27))))
        // Negative control: the status cycle on 21 Nov is still 5 Nov, and its floor (29 Oct) would have let the 1 Nov alert in.
        assertEquals(d(2026, 11, 5), ExpectedPayment.statusCycle(m5, d(2026, 11, 21), CFG))
        assertFalse(d(2026, 11, 1).isBefore(d(2026, 11, 5).minusDays(7)))
    }

    /** The fix-and-screens re-check's H-2 (V-25): the Detail carries "You added this" for a hand-made record, and only for one. */
    @Test fun h2_theDetailCarriesYouAddedThis_forAHandMadeRecordOnly() {
        assertTrue(det(record("h", "Gym", d(2026, 10, 5)).copy(youAddedThis = true), d(2026, 10, 20)).youAddedThis)
        assertFalse("negative control: a kept suggestion", det(record("k", "Gym", d(2026, 10, 5)), d(2026, 10, 20)).youAddedThis)
    }

    /** The re-check's M-5 (spec S-02c, S-04c): W-46 from the write's own rule and configured number, on both sections, only at the cap. */
    @Test fun m5_theCapLineIsInTheStateExactlyAtTheCap_withTheConfiguredNumber() {
        val two = CFG.copy(maxRecords = 2)
        val a = record("a", "Gym", d(2026, 10, 5)); val b = record("b", "Pool", d(2026, 10, 6))
        val line = "You've reached 2 kept records. Remove one to add another."
        assertEquals(line, RecurringViews.register(listOf(a, b), 0, d(2026, 11, 1), emptyList(), hidden, null, two).capLine)
        assertEquals(line, RecurringViews.autopay(listOf(a, b), 0, d(2026, 11, 1), emptyList(), hidden, null, two).capLine)
        assertEquals(null, RecurringViews.register(listOf(a), 0, d(2026, 11, 1), emptyList(), hidden, null, two).capLine)
        assertEquals("the same rule as the write", RecurringCaps.canAddRecord(1, two), RecurringViews.capLine(listOf(a), two) == null)
        assertEquals("You've reached 50 kept records. Remove one to add another.", RecurringViews.capLine(List(50) { a.copy(id = "r$it") }))
        assertEquals(null, RecurringViews.capLine(List(49) { a.copy(id = "r$it") }))
    }

    /** The re-check's M-16 (S-14): each payment's day, paired with its amount, for the Why sheet; masked amounts while hidden. */
    @Test fun m16_theWhyRowsPairEachDayWithItsAmount() {
        val sug = RecurringSuggestions.compute(series("Streamflix", d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23)), emptyList(), emptyList(), { false }, CFG, zone)
        val hiddenRow = RecurringViews.suggestionRows(sug, hidden).single()
        assertEquals(listOf("23 Aug", "23 Sep", "23 Oct"), hiddenRow.whyDays)
        assertEquals(List(3) { ShowAmounts.MASK }, hiddenRow.whyAmounts)
        assertEquals(List(3) { "₹499" }, RecurringViews.suggestionRows(sug, shown).single().whyAmounts)
    }
}
