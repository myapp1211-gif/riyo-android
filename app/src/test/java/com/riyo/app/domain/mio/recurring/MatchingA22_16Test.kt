package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.mio.recurring.RecurringTestKit.CFG
import com.riyo.app.domain.mio.recurring.RecurringTestKit.d
import com.riyo.app.domain.mio.recurring.RecurringTestKit.fact
import com.riyo.app.domain.mio.recurring.RecurringTestKit.monthly23
import com.riyo.app.domain.mio.recurring.RecurringTestKit.record
import com.riyo.app.evidence.CoverageState
import com.riyo.app.evidence.Provenance
import com.riyo.app.evidence.SourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.math.abs

/**
 * Mio MB-2 T-09 (plan R5 section 3): the owner's MR-1 fixes to A22-16 matching (28 Nov 2026, "Fix the code in MB-2"), built under
 * the delegation's defaults Q-1 (c) (the open cycle moves by time), Q-11 (a) (the status reads the cycle that passed unseen), Q-2 (a)
 * (no created-day rule) and Q-4 (a) (never a guess between two records). Each rule has a negative control: the old or the
 * rejected form, written out here, gives a different answer. If the owner answers any of those questions otherwise, these cases
 * are restated to the answer before the build line (plan T-09, last paragraph).
 */
class MatchingA22_16Test {
    private val covered = CycleStatuses.ALWAYS_COVERED

    private fun attachRole(r: RecurringRecord, day: LocalDate, minor: Long = 49_900L): PaymentRole? =
        (PaymentToRecord.match(fact(r.displayName, day, minor), listOf(r), CFG) as? PaymentMatch.Attach)?.role

    // ---------------------------------------------------------------- point 1: the match band is kept (draft A22-MR1 (1))

    @Test fun point1_aPaymentWithinTheMatchBandAttaches_andOneFurtherAwayDoesNot() {
        val r = monthly23()
        assertEquals(PaymentRole.CYCLE, attachRole(r, d(2026, 11, 23), 69_860L))          // 40 % above 499
        assertNull(attachRole(r, d(2026, 11, 23), 79_840L))                                 // 60 % above
        // The band is the configured one, not a literal: with a 30 % band the 40 % payment is another payment.
        assertEquals(PaymentMatch.None, PaymentToRecord.match(fact("Streamflix", d(2026, 11, 23), 69_860L), listOf(r), CFG.copy(amountMatchBand = 0.3)))
    }

    // ---------------------------------------------------------------- point 2 (E-5): the change band decides between records

    @Test fun point2_twoRecordsInTheBand_thePaymentGoesToTheOneWithinTheChangeBand_elseToNeither() {
        val big = monthly23("big", "Streamflix", 49_900L); val other = monthly23("other", "Streamflix", 39_900L)
        val p = fact("Streamflix", d(2026, 11, 23), 49_000L)                               // within 50 % of both, within 5 % of 499 only
        assertEquals("big", (PaymentToRecord.match(p, listOf(big, other), CFG) as PaymentMatch.Attach).record.id)
        assertTrue(PaymentToRecord.fitsMoreThanOne(p, listOf(big, other), CFG).isEmpty())
        // Negative control: today's rule ("more than one fits" is always Ambiguous) would not attach it.
        val oldFits = listOf(big, other).filter { abs(p.amountMinor - it.typicalAmountMinor) <= it.typicalAmountMinor * CFG.amountMatchBand }
        assertTrue("the old rule saw two", oldFits.size > 1)

        val near = monthly23("near", "Streamflix", 48_900L)
        val both = fact("Streamflix", d(2026, 11, 23), 49_400L)                            // within 5 % of 499 and of 489
        assertEquals(PaymentMatch.Ambiguous, PaymentToRecord.match(both, listOf(big, near), CFG))
        assertEquals(setOf("big", "near"), PaymentToRecord.fitsMoreThanOne(both, listOf(big, near), CFG).toSet())

        val neither = fact("Streamflix", d(2026, 11, 23), 44_900L)                         // within 50 % of 499 and 399, within 5 % of neither (Q-4 a)
        assertEquals(PaymentMatch.Ambiguous, PaymentToRecord.match(neither, listOf(big, other), CFG))
        assertEquals(setOf("big", "other"), PaymentToRecord.fitsMoreThanOne(neither, listOf(big, other), CFG).toSet())
    }

    // ---------------------------------------------------------------- point 3 (E-6, Q-1 (c)): the open cycle moves by time

    /** Monthly, anchor 5, kept cycle payments 5 Aug, 5 Sep and 5 Oct 2026: the open cycle is 5 Nov, window [29 Oct, 20 Nov]. */
    private val m5 = record("m5", "Streamflix", d(2026, 8, 5), d(2026, 9, 5), d(2026, 10, 5))

    /** Negative control: today's bounded loop (this cycle and the next three, re-anchored on the expected day). */
    private fun oldLoopIsCycle(r: RecurringRecord, day: LocalDate): Boolean {
        val expected = ExpectedPayment.nextExpected(r) ?: return false
        var e = expected
        for (k in 0L..3L) {
            if (day in ExpectedPayment.window(e, r.interval, CFG)) return true
            e = ExpectedPayment.after(e, r.interval, expected.dayOfMonth) ?: e
        }
        return false
    }

    @Test fun point3_onlyTheOpenCyclesWindowAttaches_andItMovesWhenAWindowClosesUnpaid() {
        assertEquals(d(2026, 11, 5), ExpectedPayment.openCycle(m5, d(2026, 11, 12), CFG))
        assertEquals(DayWindow(d(2026, 10, 29), d(2026, 11, 20)), ExpectedPayment.window(d(2026, 11, 5), RecurringInterval.MONTHLY, CFG))
        // (i)
        assertEquals(PaymentRole.CYCLE, attachRole(m5, d(2026, 11, 12)))
        // (ii) No payment in November: the cycle open on 7 Dec is 5 Dec, window [28 Nov, 20 Dec].
        assertEquals(d(2026, 12, 5), ExpectedPayment.openCycle(m5, d(2026, 12, 7), CFG))
        assertEquals(PaymentRole.CYCLE, attachRole(m5, d(2026, 12, 7)))
        val afterDec = RecordUpdates.attach(m5, fact("Streamflix", d(2026, 12, 7)), PaymentRole.CYCLE, "dec", d(2026, 12, 7), CFG)
        assertEquals(d(2027, 1, 5), ExpectedPayment.nextExpected(afterDec))
        // (iii) In no window.
        assertNull(attachRole(m5, d(2026, 11, 24)))
        // (iv) After five silent cycles there is no bound of three: 6 Apr is in 5 Apr's window [29 Mar, 20 Apr].
        assertEquals(d(2027, 4, 5), ExpectedPayment.openCycle(m5, d(2027, 4, 6), CFG))
        assertEquals(PaymentRole.CYCLE, attachRole(m5, d(2027, 4, 6)))
        assertTrue("negative control: the old k = 0..3 loop gives None", !oldLoopIsCycle(m5, d(2027, 4, 6)))
        // (vii) nextExpected itself is unchanged (RecurringLifecycleTest.kt:31 and :198).
        assertEquals(d(2026, 11, 23), ExpectedPayment.nextExpected(monthly23()))
        val yes = (OwnerAnswers.apply(monthly23(), OwnerAnswer.STILL_SUBSCRIBED, d(2026, 11, 29)) as AnswerResult.Applied).record
        assertEquals(d(2026, 12, 23), ExpectedPayment.nextExpected(yes))
    }

    /** (v) R3 N-L4: one record's windows never overlap, so the open cycle on any day inside a window is that window's cycle. */
    @Test fun point3v_windowsAreDisjoint_andOpenCycleIsTheOneCycleWhoseWindowHoldsTheDay_everyIntervalAndAnchor() {
        val end = d(2028, 12, 31)
        fun clamp(y: Int, m: Int, a: Int) = LocalDate.of(y, m, 1).let { it.withDayOfMonth(minOf(a, it.lengthOfMonth())) }
        val cases = buildList {
            for (a in 1..31) {
                add(record("mo$a", "Shop", clamp(2026, 10, a), clamp(2026, 11, a), clamp(2026, 12, a), interval = RecurringInterval.MONTHLY, intervalProvenance = Provenance.CONFIRMED) to a)
                add(record("q$a", "Shop", clamp(2026, 4, a), clamp(2026, 7, a), clamp(2026, 10, a), interval = RecurringInterval.QUARTERLY, intervalProvenance = Provenance.CONFIRMED) to a)
                add(record("y$a", "Shop", clamp(2024, 1, a), clamp(2025, 1, a), clamp(2026, 1, a), interval = RecurringInterval.ANNUAL, intervalProvenance = Provenance.CONFIRMED) to a)
            }
            add(record("w", "Shop", d(2026, 12, 6), d(2026, 12, 13), d(2026, 12, 20), interval = RecurringInterval.WEEKLY, intervalProvenance = Provenance.CONFIRMED) to 20)
            add(record("f", "Shop", d(2026, 11, 22), d(2026, 12, 6), d(2026, 12, 20), interval = RecurringInterval.FORTNIGHTLY, intervalProvenance = Provenance.CONFIRMED) to 20)
        }
        var daysChecked = 0
        for ((r, anchor) in cases) {
            val cycles = generateSequence(ExpectedPayment.nextExpected(r)!!) { ExpectedPayment.after(it, r.interval, anchor) }.takeWhile { !it.isAfter(end) }.toList()
            assertTrue("${r.id}: cycles found", cycles.size >= 2)
            cycles.zipWithNext().forEach { (e, next) ->
                val w = ExpectedPayment.window(e, r.interval, CFG); val wn = ExpectedPayment.window(next, r.interval, CFG)
                assertTrue("${r.id}: $e's window ends before $next's starts", w.end.isBefore(wn.start))
            }
            cycles.forEach { e ->
                val w = ExpectedPayment.window(e, r.interval, CFG)
                var day = w.start
                while (!day.isAfter(w.end)) { assertEquals("${r.id} on $day", e, ExpectedPayment.openCycle(r, day, CFG)); day = day.plusDays(1); daysChecked++ }
            }
        }
        assertTrue("sanity: the property ran over many days ($daysChecked)", daysChecked > 10_000)
        // Negative control: a test-only widened window [e - lead, e + len] overlaps the next one for every interval.
        listOf(RecurringInterval.WEEKLY, RecurringInterval.FORTNIGHTLY, RecurringInterval.MONTHLY, RecurringInterval.QUARTERLY, RecurringInterval.ANNUAL).forEach { i ->
            val e = d(2027, 1, 20); val next = ExpectedPayment.after(e, i, 20)!!
            val len = ExpectedPayment.intervalDays(i); val lead = minOf(CFG.leadDaysMax.toLong(), len / 4)
            val widenedEnd = e.plusDays(len); val nextStart = next.minusDays(lead)
            assertTrue("$i: the widened window must overlap", !widenedEnd.isBefore(nextStart))
        }
    }

    /** Negative control for (vi), (xii), (xiii): R2's (c) without the status rule, the status of the OPEN cycle. */
    private fun statusOfOpenCycle(r: RecurringRecord, today: LocalDate, coverage: DayCoverage?): CycleStatus {
        val e = ExpectedPayment.openCycle(r, today, CFG) ?: return CycleStatus.NOT_APPLICABLE
        if (today.isBefore(e)) return CycleStatus.UPCOMING
        val graceEnd = e.plusDays(CFG.graceDays.toLong())
        if (!today.isAfter(graceEnd)) return CycleStatus.PAYMENT_PENDING
        if (coverage == null) return CycleStatus.NOT_WATCHED
        return if (coverage.on(e) == CoverageState.COVERED) CycleStatus.PAYMENT_NOT_OBSERVED else CycleStatus.NOT_WATCHED
    }

    @Test fun point3vi_theStatusAndTheQuestionFollowTime_monthly() {
        val st = { day: LocalDate, cov: DayCoverage? -> CycleStatuses.of(m5, day, cov, CFG) }
        assertEquals(CycleStatus.PAYMENT_NOT_OBSERVED, st(d(2026, 11, 15), covered))
        assertEquals(listOf(OpenQuestion("m5", d(2026, 11, 5))), OwnerQuestions.open(listOf(m5), d(2026, 11, 15), covered, CFG))
        // 21 Nov: the open cycle is 5 Dec and the waiting 5 Nov question is gone (A22-R2-7 (c)); the status stays past grace for 5 Nov.
        assertEquals(d(2026, 12, 5), ExpectedPayment.openCycle(m5, d(2026, 11, 21), CFG))
        for (day in listOf(d(2026, 11, 21), d(2026, 12, 1), d(2026, 12, 5))) {
            assertEquals("$day", d(2026, 11, 5), ExpectedPayment.statusCycle(m5, day, CFG))
            assertEquals("$day", CycleStatus.PAYMENT_NOT_OBSERVED, st(day, covered))
            assertEquals("$day", CycleStatus.NOT_WATCHED, st(day, null))                // Route B: no coverage source
            assertTrue("$day", OwnerQuestions.open(listOf(m5), day, covered, CFG).isEmpty())
        }
        // Negative control: R2's (c) without the status rule.
        assertEquals(CycleStatus.UPCOMING, statusOfOpenCycle(m5, d(2026, 11, 21), null))
        assertEquals(CycleStatus.UPCOMING, statusOfOpenCycle(m5, d(2026, 12, 1), null))
        assertEquals(CycleStatus.PAYMENT_PENDING, statusOfOpenCycle(m5, d(2026, 12, 5), null))
        // "Not sure" on 15 Nov: no 5 Nov question on any later day; on 11 Dec, with 5 Dec unseen, one question for 5 Dec.
        val unsure = (OwnerAnswers.apply(m5, OwnerAnswer.NOT_SURE, d(2026, 11, 15), CFG) as AnswerResult.Applied).record
        assertEquals(d(2026, 11, 5), unsure.askedForCycleDay)
        var day = d(2026, 11, 16)
        while (day.isBefore(d(2026, 12, 11))) { assertTrue("$day", OwnerQuestions.open(listOf(unsure), day, covered, CFG).isEmpty()); day = day.plusDays(1) }
        assertEquals(d(2026, 12, 5), ExpectedPayment.statusCycle(unsure, d(2026, 12, 11), CFG))
        assertEquals(listOf(OpenQuestion("m5", d(2026, 12, 5))), OwnerQuestions.open(listOf(unsure), d(2026, 12, 11), covered, CFG))
        // A payment on 7 Dec (in 5 Dec's window) ends the past-grace line: the next cycle is 5 Jan, UPCOMING.
        val paid = RecordUpdates.attach(m5, fact("Streamflix", d(2026, 12, 7)), PaymentRole.CYCLE, "p", d(2026, 12, 7), CFG)
        assertEquals(CycleStatus.UPCOMING, CycleStatuses.of(paid, d(2026, 12, 11), null, CFG))
    }

    /** (xii) Weekly: kept Tue 3, 10 and 17 Nov 2026; next 24 Nov, window [23 Nov, 27 Nov], grace end 29 Nov. */
    private val weekly = record("w", "Milkman", d(2026, 11, 3), d(2026, 11, 10), d(2026, 11, 17), interval = RecurringInterval.WEEKLY, intervalProvenance = Provenance.CONFIRMED)

    @Test fun point3xii_weekly_aPassedCycleIsNeverQuiet() {
        assertEquals(d(2026, 11, 24), ExpectedPayment.nextExpected(weekly))
        assertEquals(DayWindow(d(2026, 11, 23), d(2026, 11, 27)), ExpectedPayment.window(d(2026, 11, 24), RecurringInterval.WEEKLY, CFG))
        val expectStatus = listOf(
            d(2026, 11, 25) to CycleStatus.PAYMENT_PENDING, d(2026, 11, 28) to CycleStatus.PAYMENT_PENDING, d(2026, 11, 30) to CycleStatus.NOT_WATCHED,
            d(2026, 12, 3) to CycleStatus.NOT_WATCHED, d(2026, 12, 7) to CycleStatus.NOT_WATCHED,
        )
        expectStatus.forEach { (day, s) -> assertEquals("$day", s, CycleStatuses.of(weekly, day, null, CFG)) }
        val expectCycle = listOf(d(2026, 11, 25) to d(2026, 11, 24), d(2026, 11, 28) to d(2026, 11, 24), d(2026, 11, 30) to d(2026, 11, 24),
            d(2026, 12, 3) to d(2026, 11, 24), d(2026, 12, 7) to d(2026, 12, 1))
        expectCycle.forEach { (day, c) -> assertEquals("$day", c, ExpectedPayment.statusCycle(weekly, day, CFG)) }
        assertEquals(d(2026, 12, 1), ExpectedPayment.openCycle(weekly, d(2026, 11, 30), CFG))     // the expected line names 1 Dec on 30 Nov
        // With ALWAYS_COVERED: PAYMENT_NOT_OBSERVED on 30 Nov, and no question on any day from 24 Nov to 11 Dec, because the open
        // cycle is never past its grace. This is the stated effect of Q-11 (a) for a weekly record (LP-new-4, owner question Q-11).
        assertEquals(CycleStatus.PAYMENT_NOT_OBSERVED, CycleStatuses.of(weekly, d(2026, 11, 30), covered, CFG))
        var day = d(2026, 11, 24)
        while (!day.isAfter(d(2026, 12, 11))) { assertTrue("$day", OwnerQuestions.open(listOf(weekly), day, covered, CFG).isEmpty()); day = day.plusDays(1) }
        // Negative control: R2's (c) without the status rule never says NOT_WATCHED on these days.
        assertEquals(CycleStatus.UPCOMING, statusOfOpenCycle(weekly, d(2026, 11, 28), null))
        assertEquals(CycleStatus.UPCOMING, statusOfOpenCycle(weekly, d(2026, 11, 30), null))
        assertEquals(CycleStatus.UPCOMING, statusOfOpenCycle(weekly, d(2026, 12, 7), null))
        assertEquals(CycleStatus.PAYMENT_PENDING, statusOfOpenCycle(weekly, d(2026, 12, 3), null))
        // Matching is unchanged by the status rule: 28 Nov is between windows; 2 Dec is in 1 Dec's window.
        assertNull(attachRole(weekly, d(2026, 11, 28)))
        assertEquals(PaymentRole.CYCLE, attachRole(weekly, d(2026, 12, 2)))
        val paid = RecordUpdates.attach(weekly, fact("Milkman", d(2026, 12, 2)), PaymentRole.CYCLE, "p", d(2026, 12, 2), CFG)
        assertEquals(d(2026, 12, 9), ExpectedPayment.nextExpected(paid))                          // 7 days after the payment's own day
        assertEquals(CycleStatus.UPCOMING, CycleStatuses.of(paid, d(2026, 12, 3), null, CFG))
    }

    @Test fun point3xiii_fortnightly() {
        val f = record("f", "Maid", d(2026, 10, 6), d(2026, 10, 20), d(2026, 11, 3), interval = RecurringInterval.FORTNIGHTLY, intervalProvenance = Provenance.CONFIRMED)
        assertEquals(d(2026, 11, 17), ExpectedPayment.nextExpected(f))
        assertEquals(DayWindow(d(2026, 11, 14), d(2026, 11, 24)), ExpectedPayment.window(d(2026, 11, 17), RecurringInterval.FORTNIGHTLY, CFG))
        listOf(d(2026, 11, 23), d(2026, 11, 24), d(2026, 11, 25), d(2026, 12, 2), d(2026, 12, 10)).forEach { assertEquals("$it", CycleStatus.NOT_WATCHED, CycleStatuses.of(f, it, null, CFG)) }
        listOf(d(2026, 11, 23) to d(2026, 11, 17), d(2026, 11, 24) to d(2026, 11, 17), d(2026, 11, 25) to d(2026, 11, 17), d(2026, 12, 2) to d(2026, 11, 17),
            d(2026, 12, 10) to d(2026, 12, 1)).forEach { (day, c) -> assertEquals("$day", c, ExpectedPayment.statusCycle(f, day, CFG)) }
        assertEquals(d(2026, 12, 1), ExpectedPayment.openCycle(f, d(2026, 11, 25), CFG))
        assertNull(attachRole(f, d(2026, 11, 26)))
        assertEquals(PaymentRole.CYCLE, attachRole(f, d(2026, 11, 29)))
        // With ALWAYS_COVERED: a 17 Nov question on 23 and 24 Nov only (dropped when the next cycle opens), the status stays past grace.
        assertEquals(listOf(OpenQuestion("f", d(2026, 11, 17))), OwnerQuestions.open(listOf(f), d(2026, 11, 23), covered, CFG))
        assertEquals(listOf(OpenQuestion("f", d(2026, 11, 17))), OwnerQuestions.open(listOf(f), d(2026, 11, 24), covered, CFG))
        assertTrue(OwnerQuestions.open(listOf(f), d(2026, 11, 25), covered, CFG).isEmpty())
        assertEquals(CycleStatus.PAYMENT_NOT_OBSERVED, CycleStatuses.of(f, d(2026, 11, 25), covered, CFG))
        assertEquals(listOf(OpenQuestion("f", d(2026, 12, 1))), OwnerQuestions.open(listOf(f), d(2026, 12, 7), covered, CFG))
        assertEquals(listOf(OpenQuestion("f", d(2026, 12, 1))), OwnerQuestions.open(listOf(f), d(2026, 12, 8), covered, CFG))
        // Negative control: R2's (c) without the status rule.
        assertEquals(CycleStatus.UPCOMING, statusOfOpenCycle(f, d(2026, 11, 25), null))
        assertEquals(CycleStatus.UPCOMING, statusOfOpenCycle(f, d(2026, 12, 10), null))
        assertEquals(CycleStatus.PAYMENT_PENDING, statusOfOpenCycle(f, d(2026, 12, 2), null))
    }

    /** (xiv) R4 R3-L1: MATCHED and NOTICE_SEEN read one window, the status cycle's. Seen payments are passed, not attached. */
    @Test fun point3xiv_matchedReadsTheStatusCyclesWindow() {
        val seenA = listOf(d(2026, 11, 26))
        assertEquals(CycleStatus.MATCHED, CycleStatuses.of(weekly, d(2026, 11, 28), null, CFG, paymentDaysSeen = seenA))
        assertEquals(CycleStatus.MATCHED, CycleStatuses.of(weekly, d(2026, 11, 30), null, CFG, paymentDaysSeen = seenA))
        val seenB = listOf(d(2026, 12, 2))
        assertEquals(CycleStatus.NOT_WATCHED, CycleStatuses.of(weekly, d(2026, 12, 3), null, CFG, paymentDaysSeen = seenB))
        assertEquals(CycleStatus.MATCHED, CycleStatuses.of(weekly, d(2026, 12, 7), null, CFG, paymentDaysSeen = seenB))
        // Negative control: MATCHED over window(openCycle) (R3's form).
        fun matchedOverOpen(day: LocalDate, seen: List<LocalDate>) = ExpectedPayment.openCycle(weekly, day, CFG)!!.let { e -> seen.any { it in ExpectedPayment.window(e, weekly.interval, CFG) && !it.isAfter(day) } }
        assertTrue(!matchedOverOpen(d(2026, 11, 30), seenA))
        assertTrue(matchedOverOpen(d(2026, 12, 3), seenB))
        assertTrue(!matchedOverOpen(d(2026, 12, 7), seenB))
    }

    // ---------------------------------------------------------------- first payment (E-6a, Q-2 (a), the build's default)

    /** A record kept from an AutoPay alert (S-06, confirmAutopay): AutoPay-only, UNKNOWN interval, no payments. */
    private fun s06() = RecurringRecord(
        id = "s06", displayName = "Insurer", merchantKey = "insurer", inSubscriptions = false, autopayStatus = AutopayStatus.ACTIVE,
        autopayConfirmedDay = d(2026, 11, 10), lastAutopayNoticeDay = d(2026, 11, 9), typicalAmountMinor = 49_900L,
        interval = RecurringInterval.UNKNOWN, intervalProvenance = null, lifecycle = RecurringLifecycle.ACTIVE, lifecycleDay = d(2026, 11, 10),
        askedForCycleDay = null, provenance = Provenance.CONFIRMED, sourceKind = SourceKind.USER_CONFIRMED, createdDay = d(2026, 11, 10),
        updatedDay = d(2026, 11, 10), payments = emptyList(),
    )

    /** Negative control: today's created-day rule (`PaymentToRecord.kt:104` before MB-2). */
    private fun oldCreatedDayRule(r: RecurringRecord, day: LocalDate) = r.lastCyclePayment == null && !day.isBefore(r.createdDay.minusDays(CFG.leadDaysMax.toLong()))

    @Test fun firstPayment_viii_anS06RecordGainsNoPaymentFromAlertsUntilTheOwnerAddsOne() {
        val r = s06()
        assertNull(attachRole(r, d(2026, 11, 12)))
        assertNull(attachRole(r, d(2026, 11, 28)))
        assertTrue("negative control: the old rule attached it", oldCreatedDayRule(r, d(2026, 11, 12)))
        val monthly = RecordUpdates.confirmInterval(r, RecurringInterval.MONTHLY, d(2026, 11, 20))
        assertNull("no kept cycle payment: no expected day, no window", attachRole(monthly, d(2026, 12, 28)))
        val withHand = RecordUpdates.addByHand(monthly, d(2026, 11, 28), 49_900L, d(2026, 11, 28), CFG)
        assertEquals(PaymentRole.CYCLE, attachRole(withHand, d(2026, 12, 28)))
    }

    @Test fun firstPayment_ix_anUnknownIntervalAndAHandAddedPaymentGiveNoWindow() {
        val withHand = RecordUpdates.addByHand(s06(), d(2026, 11, 28), 49_900L, d(2026, 11, 28), CFG)
        assertNull(ExpectedPayment.nextExpected(withHand))
        assertNull(attachRole(withHand, d(2026, 12, 28)))
    }

    @Test fun firstPayment_x_xi_aHandMadeMonthlySubscriptionNeedsItsFirstPaymentByHand() {
        val r = s06().copy(id = "s07", displayName = "Gym", merchantKey = "gym", inSubscriptions = true, autopayStatus = AutopayStatus.UNKNOWN,
            autopayConfirmedDay = null, lastAutopayNoticeDay = null, interval = RecurringInterval.MONTHLY, intervalProvenance = Provenance.CONFIRMED,
            sourceKind = SourceKind.USER_CREATED, youAddedThis = true)
        assertNull(attachRole(r, d(2026, 11, 28)))
        assertTrue("negative control: the old rule attached it", oldCreatedDayRule(r, d(2026, 11, 28)))
        // (xi) exactly 7 days before the created day: the look-back the owner's MR-1 point-3 answer removes.
        assertNull(attachRole(r, d(2026, 11, 3)))
        assertTrue(oldCreatedDayRule(r, d(2026, 11, 3)))
        val withHand = RecordUpdates.addByHand(r, d(2026, 11, 28), 49_900L, d(2026, 11, 28), CFG)
        assertEquals(PaymentRole.CYCLE, attachRole(withHand, d(2026, 12, 28)))
    }

    // ---------------------------------------------------------------- point 4 (E-7): EXTRA only inside the same cycle window

    @Test fun point4_extraOnlyInsideTheWindowOfTheLastPaymentsOwnCycle() {
        val r = record("p4", "Streamflix", d(2026, 11, 5), d(2026, 12, 5), d(2027, 1, 5))
        assertEquals(PaymentRole.EXTRA, attachRole(r, d(2027, 1, 12)))                    // 5 Jan's window [29 Dec, 20 Jan]
        assertNull(attachRole(r, d(2027, 1, 25)))                                           // between 5 Jan's window and 5 Feb's [29 Jan, 20 Feb]
        // Negative control: today's rule (after the last payment and before the next window opens) called 25 Jan EXTRA.
        val next = ExpectedPayment.nextExpected(r)!!
        assertTrue(!d(2027, 1, 25).isBefore(r.lastCyclePayment!!.day) && d(2027, 1, 25).isBefore(ExpectedPayment.window(next, r.interval, CFG).start))
        assertNotEquals(PaymentRole.EXTRA, attachRole(r, d(2027, 1, 25)))
    }
}
