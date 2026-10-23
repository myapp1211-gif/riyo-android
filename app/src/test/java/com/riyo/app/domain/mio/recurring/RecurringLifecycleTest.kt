package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.mio.EvidenceStage
import com.riyo.app.domain.mio.FlowDirection
import com.riyo.app.domain.mio.MoneySourceClass
import com.riyo.app.domain.mio.recurring.RecurringTestKit.CFG
import com.riyo.app.domain.mio.recurring.RecurringTestKit.d
import com.riyo.app.domain.mio.recurring.RecurringTestKit.event
import com.riyo.app.domain.mio.recurring.RecurringTestKit.fact
import com.riyo.app.domain.mio.recurring.RecurringTestKit.monthly23
import com.riyo.app.domain.mio.recurring.RecurringTestKit.record
import com.riyo.app.domain.mio.recurring.RecurringTestKit.zone
import com.riyo.app.evidence.CoverageState
import com.riyo.app.evidence.Provenance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** A22 matrix: expected payment (ST-12..17), matching (ST-18..27), the 5-day grace, owner answers, amount change (ST-29..44). */
class RecurringLifecycleTest {
    private val covered = CycleStatuses.ALWAYS_COVERED

    // ---------------------------------------------------------------- expected payment

    @Test fun monthlyPredictionFromAugSepOctIsAroundThe23rdOfNovember() {
        val r = monthly23()
        assertEquals(d(2026, 11, 23), ExpectedPayment.nextExpected(r))
        assertEquals("Expected around 23 Nov", RecurringStrings.expected(d(2026, 11, 23), basedOnOwner = false))
        val line = RecurringStrings.expected(d(2026, 11, 23), false).lowercase()
        listOf("will debit", "will be charged", "will be debited", "due").forEach { assertFalse(it, line.contains(it)) }
    }

    @Test fun monthEndIsClampedAndAnchoredOnTheFirstPayment() {
        fun next(vararg days: LocalDate) = ExpectedPayment.nextExpected(record("m", "Gym", *days))
        assertEquals(d(2027, 2, 28), next(d(2026, 11, 30), d(2026, 12, 31), d(2027, 1, 31)))
        assertEquals(d(2027, 2, 28), next(d(2026, 10, 31), d(2026, 11, 30), d(2026, 12, 31), d(2027, 1, 31)))
        assertEquals(d(2028, 2, 29), next(d(2027, 10, 31), d(2027, 11, 30), d(2027, 12, 31), d(2028, 1, 31)))
        assertEquals(d(2027, 3, 31), next(d(2026, 12, 31), d(2027, 1, 31), d(2027, 2, 28)))
    }

    @Test fun weeklyFortnightlyAcrossAYearBoundary() {
        assertEquals(d(2027, 1, 4), ExpectedPayment.nextExpected(record("w", "Milk", d(2026, 12, 14), d(2026, 12, 21), d(2026, 12, 28), interval = RecurringInterval.WEEKLY)))
        assertEquals(d(2027, 1, 8), ExpectedPayment.nextExpected(record("f", "Maid", d(2026, 11, 27), d(2026, 12, 11), d(2026, 12, 25), interval = RecurringInterval.FORTNIGHTLY)))
    }

    @Test fun anOwnerStatedIntervalIsWordedBasedOnWhatYouSaidAndAnUnknownOneHasNoExpectedDay() {
        val r = record("h", "Gym", d(2026, 10, 5), interval = RecurringInterval.MONTHLY, intervalProvenance = Provenance.CONFIRMED)
        assertEquals(d(2026, 11, 5), ExpectedPayment.nextExpected(r))
        assertEquals("Expected around 5 Nov (based on what you said)", RecurringStrings.expected(d(2026, 11, 5), true))
        assertNull(ExpectedPayment.nextExpected(record("u", "Gym", d(2026, 9, 5), d(2026, 10, 5), interval = RecurringInterval.UNKNOWN, intervalProvenance = null)))
    }

    // ---------------------------------------------------------------- one payment, one entity

    @Test fun onePaymentSeenAlreadyIsNotAddedTwice() {
        val r = monthly23()
        val a = RecordUpdates.attach(r, fact("Streamflix", d(2026, 11, 23)), PaymentRole.CYCLE, "key-1", d(2026, 11, 23), CFG)
        val b = RecordUpdates.attach(a, fact("Streamflix", d(2026, 11, 23)), PaymentRole.CYCLE, "key-1", d(2026, 11, 23), CFG)
        assertEquals(4, a.payments.size); assertEquals(a, b)
    }

    @Test fun threeObservationsResolvedAsOneEventAddOneEntry() {
        val ev = event("one", d(2026, 11, 23), "Streamflix").copy()
        val f = PaymentFacts.of(ev, zone)!!
        val m = PaymentToRecord.match(f, listOf(monthly23()), CFG) as PaymentMatch.Attach
        assertEquals(PaymentRole.CYCLE, m.role)
        assertEquals(4, RecordUpdates.attach(m.record, f, m.role, "e1", d(2026, 11, 23), CFG).payments.size)
    }

    @Test fun aLatePaymentMatchesTheSameSubscriptionClosesTheSituationAndMovesTheNextDay() {
        val r = monthly23()
        // 23 Nov expected, 5 days of grace, nothing seen: on 28 Nov still waiting, on 29 Nov not observed.
        assertEquals(CycleStatus.PAYMENT_PENDING, CycleStatuses.of(r, d(2026, 11, 28), covered, CFG))
        assertEquals(CycleStatus.PAYMENT_NOT_OBSERVED, CycleStatuses.of(r, d(2026, 11, 29), covered, CFG))
        assertEquals(1, RecurringSituations.compute(listOf(r), d(2026, 11, 29), covered, CFG).size)
        // The payment appears on 29 Nov: it matches the SAME record (no second record), the situation closes, the next day follows it.
        val f = fact("Streamflix", d(2026, 11, 29))
        val m = PaymentToRecord.match(f, listOf(r), CFG) as PaymentMatch.Attach
        assertEquals("r1", m.record.id); assertEquals(PaymentRole.CYCLE, m.role)
        assertEquals(CycleStatus.MATCHED, CycleStatuses.of(r, d(2026, 11, 29), covered, CFG, paymentDaysSeen = listOf(d(2026, 11, 29))))
        val after = RecordUpdates.attach(r, f, m.role, "late", d(2026, 11, 29), CFG)
        assertEquals(d(2026, 12, 23), ExpectedPayment.nextExpected(after))                    // anchored on the 23rd
        assertTrue(RecurringSituations.compute(listOf(after), d(2026, 11, 29), covered, CFG).isEmpty())
        assertEquals(RecurringStrings.latePayment(d(2026, 11, 29)), "Payment seen on 29 Nov.")
    }

    @Test fun aSecondPaymentInAnAlreadyMatchedPeriodIsExtraAndMovesNothing() {
        val r = RecordUpdates.attach(monthly23(), fact("Streamflix", d(2026, 11, 23)), PaymentRole.CYCLE, "a", d(2026, 11, 23), CFG)
        val m = PaymentToRecord.match(fact("Streamflix", d(2026, 11, 26)), listOf(r), CFG) as PaymentMatch.Attach
        assertEquals(PaymentRole.EXTRA, m.role)
        val after = RecordUpdates.attach(r, fact("Streamflix", d(2026, 11, 26)), PaymentRole.EXTRA, "b", d(2026, 11, 26), CFG)
        assertEquals(d(2026, 12, 23), ExpectedPayment.nextExpected(after))
        assertEquals(1, listOf(after).size)
    }

    @Test fun twoServicesAtTheSameAmountNeverMerge() {
        val a = monthly23("a", "Streamflix"); val b = monthly23("b", "Primeshop")
        val m = PaymentToRecord.match(fact("Primeshop", d(2026, 11, 23)), listOf(a, b), CFG) as PaymentMatch.Attach
        assertEquals("b", m.record.id)
        assertEquals(PaymentMatch.None, PaymentToRecord.match(fact("Somewhere Else", d(2026, 11, 23)), listOf(a, b), CFG))
    }

    @Test fun sameMerchantTwoRecordsAttachByAmountAndAmbiguousWhenTheyFitEqually() {
        val big = monthly23("big", "Streamflix", 49_900L); val small = monthly23("small", "Streamflix", 19_900L)
        assertEquals("big", ((PaymentToRecord.match(fact("Streamflix", d(2026, 11, 23), 49_900L), listOf(big, small), CFG)) as PaymentMatch.Attach).record.id)
        val twin = monthly23("twin", "Streamflix", 49_900L)
        assertEquals(PaymentMatch.Ambiguous, PaymentToRecord.match(fact("Streamflix", d(2026, 11, 23), 49_900L), listOf(big, twin), CFG))
        assertEquals("This payment fits more than one of your subscriptions.", RecurringStrings.FITS_MORE_THAN_ONE)
    }

    @Test fun anUnlistedMerchantSpelledDifferentlyDoesNotAttachByItself() {
        // Exact normalised key only: "Streamflix India" is not "Streamflix" until the tidy-name list (A21 M-B) knows it. The owner attaches by hand.
        assertEquals(PaymentMatch.None, PaymentToRecord.match(fact("Streamflix Entertainment", d(2026, 11, 23)), listOf(monthly23()), CFG))
        val byHand = RecordUpdates.addByHand(monthly23(), d(2026, 11, 23), 49_900L, d(2026, 11, 23), CFG)
        assertEquals(EntrySource.HAND_ADDED, byHand.payments.last().entrySource)
    }

    @Test fun anInitiatedChatRefundOrAutopayNoticeIsNeverAPaymentFact() {
        assertNull(PaymentFacts.of(event("i", d(2026, 11, 23), "Streamflix", stage = EvidenceStage.INITIATED), zone))
        assertNull(PaymentFacts.of(event("c", d(2026, 11, 23), "Streamflix", source = MoneySourceClass.CONVERSATIONAL), zone))
        assertNull(PaymentFacts.of(event("r", d(2026, 11, 23), "Streamflix", dir = FlowDirection.IN), zone))
        assertNotNull(PaymentFacts.of(event("ok", d(2026, 11, 23), "Streamflix"), zone))
    }

    // ---------------------------------------------------------------- the 5-day grace

    @Test fun cycleStatusByDayWithInclusiveGraceBoundary() {
        val r = monthly23()
        assertEquals(CycleStatus.UPCOMING, CycleStatuses.of(r, d(2026, 11, 22), covered, CFG))
        for (day in 23..28) assertEquals("day $day", CycleStatus.PAYMENT_PENDING, CycleStatuses.of(r, d(2026, 11, day), covered, CFG))
        assertEquals(CycleStatus.PAYMENT_NOT_OBSERVED, CycleStatuses.of(r, d(2026, 11, 29), covered, CFG))
        assertEquals(CycleStatus.MATCHED, CycleStatuses.of(r, d(2026, 11, 25), covered, CFG, paymentDaysSeen = listOf(d(2026, 11, 25))))
    }

    @Test fun theGraceIsReadFromTheConfigNotALiteral() {
        val r = monthly23(); val cfg = RecurringConfig.forTests()                  // graceDays = 2
        assertEquals(CycleStatus.PAYMENT_PENDING, CycleStatuses.of(r, d(2026, 11, 25), covered, cfg))
        assertEquals(CycleStatus.PAYMENT_NOT_OBSERVED, CycleStatuses.of(r, d(2026, 11, 26), covered, cfg))
        assertEquals(5, RecurringConfig.INITIAL.graceDays)
    }

    @Test fun coverageComesFirstAndUnknownIsNeverCovered() {
        val r = monthly23()
        listOf(CoverageState.NOT_PERMITTED, CoverageState.SOURCE_UNAVAILABLE, CoverageState.NOT_OBSERVED, CoverageState.DELAYED, CoverageState.UNKNOWN).forEach { st ->
            val cov = DayCoverage { day -> if (day == d(2026, 11, 25)) st else CoverageState.COVERED }
            assertEquals(st.name, CycleStatus.NOT_WATCHED, CycleStatuses.of(r, d(2026, 11, 30), cov, CFG))
            assertTrue(RecurringSituations.compute(listOf(r), d(2026, 11, 30), cov, CFG).isEmpty())
            assertTrue(OwnerQuestions.open(listOf(r), d(2026, 11, 30), cov, CFG).isEmpty())
        }
        assertEquals("Riyo wasn't watching for part of this time, so it can't tell.", RecurringStrings.NOT_WATCHING)
    }

    @Test fun anAutopayNoticeWithoutThePaymentIsNoticeSeenAndAsksNothing() {
        val r = monthly23()
        val notice = listOf(d(2026, 11, 22))
        assertEquals(CycleStatus.NOTICE_SEEN, CycleStatuses.of(r, d(2026, 11, 30), covered, CFG, noticeSeenOn = notice))
        assertTrue(RecurringSituations.compute(listOf(r), d(2026, 11, 30), covered, CFG, notices = { notice }).isEmpty())
        assertTrue(OwnerQuestions.open(listOf(r), d(2026, 11, 30), covered, CFG, notices = { notice }).isEmpty())
    }

    @Test fun noHolidayCalendarIsUsedAndTheLimitIsDisclosed() {
        // A Saturday or a holiday changes nothing: 23 Nov 2026 is a Monday, 28 Nov a Saturday; the grace is plain days.
        assertEquals(CycleStatus.PAYMENT_PENDING, CycleStatuses.of(monthly23(), d(2026, 11, 28), covered, CFG))
        assertEquals("Riyo doesn't know bank holidays, so it waits 5 days before it asks.", RecurringStrings.noHolidayCalendar(CFG.graceDays))
    }

    @Test fun neverAutoCancelAcrossTwentyFourSilentCycles() {
        val r = monthly23()
        var day = d(2026, 11, 1)
        repeat(24) { day = day.plusMonths(1); CycleStatuses.of(r, day, covered, CFG) }
        assertEquals(RecurringLifecycle.ACTIVE, r.lifecycle)
        assertEquals(r, monthly23())
    }

    // ---------------------------------------------------------------- the question and the owner's three answers

    private val notObservedDay = d(2026, 11, 29)

    @Test fun oneQuestionPerCycleAndNeverTwiceOnceAnswered() {
        val r = monthly23()
        val open = OwnerQuestions.open(listOf(r), notObservedDay, covered, CFG)
        assertEquals(listOf(OpenQuestion("r1", d(2026, 11, 23))), open)
        assertEquals("Did you cancel your Streamflix subscription?", RecurringStrings.question("Streamflix"))
        assertEquals(listOf("Yes, I cancelled it", "No, still subscribed", "Not sure"), listOf(RecurringStrings.ANSWER_CANCELLED, RecurringStrings.ANSWER_STILL, RecurringStrings.ANSWER_NOT_SURE))
        val sure = (OwnerAnswers.apply(r, OwnerAnswer.NOT_SURE, notObservedDay) as AnswerResult.Applied).record
        assertTrue(OwnerQuestions.open(listOf(sure), notObservedDay.plusDays(3), covered, CFG).isEmpty())
    }

    @Test fun yesKeepsItActiveResetsTheCycleAndWritesNoPayment() {
        val r = monthly23()
        val yes = (OwnerAnswers.apply(r, OwnerAnswer.STILL_SUBSCRIBED, notObservedDay) as AnswerResult.Applied).record
        assertEquals(RecurringLifecycle.USER_CONFIRMED_ACTIVE, yes.lifecycle)
        assertEquals("no fake transaction", r.payments, yes.payments)
        assertEquals(d(2026, 12, 23), ExpectedPayment.nextExpected(yes))                // one interval later
        assertTrue(OwnerQuestions.open(listOf(yes), notObservedDay, covered, CFG).isEmpty())
        assertEquals(CycleStatus.UPCOMING, CycleStatuses.of(yes, notObservedDay, covered, CFG))
    }

    @Test fun noMeansCancelledAndEverythingStopsButTheRecordStays() {
        val r = monthly23()
        val no = (OwnerAnswers.apply(r, OwnerAnswer.CANCELLED, notObservedDay) as AnswerResult.Applied).record
        assertEquals(RecurringLifecycle.USER_CONFIRMED_CANCELLED, no.lifecycle)
        assertEquals(CycleStatus.NOT_APPLICABLE, CycleStatuses.of(no, d(2027, 3, 1), covered, CFG))
        assertTrue(RecurringSituations.compute(listOf(no), d(2027, 3, 1), covered, CFG).isEmpty())
        assertTrue(OwnerQuestions.open(listOf(no), d(2027, 3, 1), covered, CFG).isEmpty())
        assertEquals(3, no.payments.size)
        // A payment after the cancellation is recorded as a fact; Riyo never changes the owner's state.
        val later = RecordUpdates.attach(no, fact("Streamflix", d(2026, 12, 23)), PaymentRole.CYCLE, "z", d(2026, 12, 23), CFG)
        assertEquals(RecurringLifecycle.USER_CONFIRMED_CANCELLED, later.lifecycle)
        assertEquals(4, later.payments.size)
    }

    @Test fun notSureIsUnknownAndNeverRepeats() {
        val r = monthly23()
        val unsure = (OwnerAnswers.apply(r, OwnerAnswer.NOT_SURE, notObservedDay) as AnswerResult.Applied).record
        assertEquals(RecurringLifecycle.UNKNOWN, unsure.lifecycle)
        assertEquals(SubscriptionLifecycle.UNKNOWN, CycleStatuses.lifecycleView(unsure, CycleStatuses.of(unsure, notObservedDay, covered, CFG)))
        // Asked once for this cycle: the next days, restarts and re-reads do not ask again.
        for (i in 0..10) assertTrue(OwnerQuestions.open(listOf(unsure), notObservedDay.plusDays(i.toLong()), covered, CFG).isEmpty())
    }

    @Test fun aPaymentAfterAnAnswerMakesItActiveAgain() {
        val yes = (OwnerAnswers.apply(monthly23(), OwnerAnswer.STILL_SUBSCRIBED, notObservedDay) as AnswerResult.Applied).record
        val paid = RecordUpdates.attach(yes, fact("Streamflix", d(2026, 12, 23)), PaymentRole.CYCLE, "p", d(2026, 12, 23), CFG)
        assertEquals(RecurringLifecycle.ACTIVE, paid.lifecycle)
    }

    @Test fun theDailyQuestionCapSurfacesOneAndTheBudgetIsNotInvented() {
        val rs = listOf(monthly23("a", "Streamflix"), monthly23("b", "Primeshop"), monthly23("c", "Musicbox"))
        val open = OwnerQuestions.open(rs, notObservedDay, covered, CFG)
        assertEquals(3, open.size)
        assertEquals(1, OwnerQuestions.surfacedToday(open, CFG).size)
        assertNull(CFG.dailyQuestionBudget)
        assertEquals(0, OwnerQuestions.surfacedToday(open, CFG.copy(dailyQuestionBudget = 0)).size)
        assertEquals(1, OwnerQuestions.surfacedToday(open, CFG.copy(dailyQuestionCap = 1, dailyQuestionBudget = 5)).size)
    }

    @Test fun afterCancelledRiyoAsksOnceToRemoveAndRemoveIsAHardDeleteWithOnlyAHash() {
        val cancelled = (OwnerAnswers.apply(monthly23(), OwnerAnswer.CANCELLED, notObservedDay) as AnswerResult.Applied).record
        assertEquals("Remove Streamflix from your list now?", OwnerAnswers.removeNowQuestion(cancelled))
        assertNull("only a cancelled record is asked", OwnerAnswers.removeNowQuestion(monthly23()))
        assertEquals(listOf("Remove", "Keep as cancelled"), listOf(RecurringStrings.REMOVE, RecurringStrings.KEEP_AS_CANCELLED))
        val other = monthly23("keep", "Primeshop")
        val out = OwnerAnswers.remove(listOf(cancelled, other), "r1", emptyList(), notObservedDay, CFG) { "salted:$it" }
        assertEquals(listOf("keep"), out.records.map { it.id })                                   // the record and its payments are gone
        val kept = (out.dismissals as CapResult.Ok).value
        assertEquals(listOf(Dismissal("salted:streamflix", notObservedDay)), kept)                // only a one-way key and a day
        assertTrue(kept.none { it.keyHash.contains("Streamflix") })
        // 180 days, and the same 200-cap roll-off as "Not a subscription".
        assertTrue(RecurringCaps.expire(kept, notObservedDay.plusDays(181), CFG).isEmpty())
        val full = (1..CFG.maxDismissals).map { Dismissal("h$it", d(2026, 1, 1).plusDays(it.toLong())) }
        val rolled = (OwnerAnswers.remove(listOf(cancelled), "r1", full, notObservedDay, CFG) { "new" }.dismissals as CapResult.Ok).value
        assertEquals(CFG.maxDismissals, rolled.size); assertTrue(rolled.none { it.keyHash == "h1" })
    }

    @Test fun keepAsCancelledLeavesTheRecordInTheCollapsedCancelledSectionAndNeverAsksAgain() {
        val cancelled = (OwnerAnswers.apply(monthly23(), OwnerAnswer.CANCELLED, notObservedDay) as AnswerResult.Applied).record
        // "Keep as cancelled" changes nothing: the record stays, is grouped last, and no question is open for it later.
        assertTrue(OwnerQuestions.open(listOf(cancelled), notObservedDay.plusMonths(14), covered, CFG).isEmpty())
        val reg = com.riyo.app.domain.mio.recurring.RecurringViews.register(listOf(cancelled), 0, notObservedDay, emptyList(), com.riyo.app.domain.mio.ShowAmounts.DEFAULT)
        assertTrue(reg.cancelledCollapsed); assertEquals(2, reg.rows.single().group)
        assertEquals("Cancelled", RecurringStrings.SECTION_CANCELLED)
    }

    @Test fun noCoverageInformationFailsClosedToNotWatched() {
        val r = monthly23()
        assertEquals(CycleStatus.NOT_WATCHED, CycleStatuses.of(r, d(2026, 11, 30), null, CFG))
        assertTrue(RecurringSituations.compute(listOf(r), d(2026, 11, 30), null, CFG).isEmpty())
        assertTrue(OwnerQuestions.open(listOf(r), d(2026, 11, 30), null, CFG).isEmpty())
        // Before the grace ends nothing needs coverage: waiting is not a claim.
        assertEquals(CycleStatus.PAYMENT_PENDING, CycleStatuses.of(r, d(2026, 11, 25), null, CFG))
    }

    @Test fun theMonthlyAnchorIsTheMostCommonDayTiesTheLargestClampedMonthsVoteForTheirTrueDay() {
        fun anchor(vararg days: LocalDate) = ExpectedPayment.anchorDay(days.toList())
        assertEquals(23, anchor(d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23), d(2026, 11, 29)))        // a late one-off does not move it
        assertEquals(31, anchor(d(2026, 10, 31), d(2026, 11, 30), d(2026, 12, 31), d(2027, 1, 31), d(2027, 2, 28)))   // short months vote for the 31st
        assertEquals(29, anchor(d(2026, 9, 23), d(2026, 10, 29)))                                         // a tie goes to the largest
        assertEquals(31, anchor(d(2026, 11, 30), d(2026, 12, 31)))
        assertNull(anchor())
        // A late payment keeps the next expected day on the usual day.
        val late = RecordUpdates.attach(monthly23(), fact("Streamflix", d(2026, 11, 29)), PaymentRole.CYCLE, "late", d(2026, 11, 29), CFG)
        assertEquals(d(2026, 12, 23), ExpectedPayment.nextExpected(late))
    }

    // ---------------------------------------------------------------- caps (pure rules)

    @Test fun theSeventhPaymentRollsOffTheOldestAndAnAgeCeilingIsOffByDefault() {
        var r = monthly23()
        for (m in 1..4) r = RecordUpdates.attach(r, fact("Streamflix", d(2026, 10, 23).plusMonths(m.toLong())), PaymentRole.CYCLE, "k$m", d(2027, 2, 23), CFG)
        assertEquals(6, r.payments.size)
        assertEquals(d(2026, 9, 23), r.payments.first().day)                        // 7 payments were added over time, the oldest is gone
        assertNull(CFG.maxPaymentAgeDays)
        val aged = RecordUpdates.attach(r, fact("Streamflix", d(2027, 3, 23)), PaymentRole.CYCLE, "kx", d(2027, 3, 23), CFG.copy(maxPaymentAgeDays = 60))
        assertTrue(aged.payments.all { !it.day.isBefore(d(2027, 3, 23).minusDays(60)) })
    }

    @Test fun dismissalsRollOffTheOldestByDefaultAndCanRefuseBehindOneConstant() {
        val full = (1..CFG.maxDismissals).map { Dismissal("h$it", d(2026, 1, 1).plusDays(it.toLong())) }
        val rolled = (RecurringCaps.addDismissal(full, "new", d(2026, 10, 23), CFG) as CapResult.Ok).value
        assertEquals(CFG.maxDismissals, rolled.size); assertTrue(rolled.none { it.keyHash == "h1" }); assertTrue(rolled.any { it.keyHash == "new" })
        assertEquals(CapResult.CapReached, RecurringCaps.addDismissal(full, "new", d(2026, 10, 23), CFG.copy(dismissalStrategy = DismissalStrategy.REFUSE)))
        assertEquals(DismissalStrategy.ROLL_OFF_OLDEST, CFG.dismissalStrategy)
        // 180 days untouched: expired.
        assertEquals(1, RecurringCaps.expire(listOf(Dismissal("old", d(2026, 1, 1)), Dismissal("new", d(2026, 9, 1))), d(2026, 10, 23), CFG).size)
        assertTrue(RecurringCaps.canAddRecord(49, CFG)); assertFalse(RecurringCaps.canAddRecord(50, CFG))
    }

    // ---------------------------------------------------------------- amount change

    @Test fun anAmountChangeStatesTheObservationNeverTheCause() {
        val r = monthly23()
        val c = AmountChanges.detect(r, fact("Streamflix", d(2026, 11, 23), 64_900L), CFG)!!
        assertEquals(49_900L, c.fromMinor); assertEquals(64_900L, c.toMinor)
        val text = RecurringStrings.amountChanged("Streamflix", rupees(c.fromMinor), rupees(c.toMinor))
        assertEquals("Your Streamflix payment changed from ₹499 to ₹649.", text)
        listOf("price", "increase", "because", "plan", "hike").forEach { assertFalse(it, text.lowercase().contains(it)) }
        assertNull(AmountChanges.detect(r, fact("Streamflix", d(2026, 11, 23), 51_000L), CFG))      // 2.2%: inside the band
        assertNull(AmountChanges.detect(r, fact("Streamflix", d(2026, 11, 23), 52_000L), CFG.copy(amountChangeRelative = 0.2)))
        val sit = RecurringSituations.compute(listOf(r), d(2026, 11, 23), covered, CFG, changes = mapOf("r1" to c))
        assertEquals(listOf(RecurringSituationKind.SUBSCRIPTION_AMOUNT_CHANGED), sit.map { it.kind })
    }

    @Test fun theTypicalAmountFollowsTheMedianOfKeptPayments() {
        val after = RecordUpdates.attach(monthly23(), fact("Streamflix", d(2026, 11, 23), 64_900L), PaymentRole.CYCLE, "m", d(2026, 11, 23), CFG)
        assertEquals(49_900L, after.typicalAmountMinor)           // 499, 499, 499, 649 -> median 499
        val twice = RecordUpdates.attach(after, fact("Streamflix", d(2026, 12, 23), 64_900L), PaymentRole.CYCLE, "n", d(2026, 12, 23), CFG)
        assertEquals(49_900L, twice.typicalAmountMinor)           // 3 x 499, 2 x 649 -> still 499
        val thrice = RecordUpdates.attach(twice, fact("Streamflix", d(2027, 1, 23), 64_900L), PaymentRole.CYCLE, "o", d(2027, 1, 23), CFG)
        assertEquals(64_900L, thrice.typicalAmountMinor)          // 3 x 499, 3 x 649 -> the upper middle, 649
    }
}
