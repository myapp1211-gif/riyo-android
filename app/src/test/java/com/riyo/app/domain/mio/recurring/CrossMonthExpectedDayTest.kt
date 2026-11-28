package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.mio.recurring.RecurringTestKit.CFG
import com.riyo.app.domain.mio.recurring.RecurringTestKit.d
import com.riyo.app.domain.mio.recurring.RecurringTestKit.fact
import com.riyo.app.domain.mio.recurring.RecurringTestKit.monthly23
import com.riyo.app.domain.mio.recurring.RecurringTestKit.record
import com.riyo.app.evidence.Provenance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/**
 * Mio MB-2 T-10 (plan R5 section 3; E-8): the two cross-month expected-day faults the owner said to "Test and fix in MB-2" (MR
 * answers, 28 Nov 2026), the controls that must not move, the quarterly and annual results after MB-2 pinned as KNOWN FAULTS (Q-3
 * a: no cycleDayOf for them now; the later-builds list and the live-problems candidate name them), and MR-2's example.
 */
class CrossMonthExpectedDayTest {
    private fun role(r: RecurringRecord, day: LocalDate): PaymentRole? =
        (PaymentToRecord.match(fact(r.displayName, day), listOf(r), CFG) as? PaymentMatch.Attach)?.role
    private fun attach(r: RecurringRecord, day: LocalDate, key: String, by: PaymentRole = PaymentRole.CYCLE) =
        RecordUpdates.attach(r, fact(r.displayName, day), by, key, day, CFG)

    @Test fun earlyFault_aPaymentOnThe29thForThe5thLeavesTheNextDayOnThe5thOfTheMonthAfter() {
        val r = record("e", "Streamflix", d(2026, 10, 5), d(2026, 11, 5), d(2026, 12, 5), intervalProvenance = Provenance.CONFIRMED)
        assertEquals(PaymentRole.CYCLE, role(r, d(2026, 12, 29)))                         // in 5 Jan's window [29 Dec, 20 Jan]
        val after = attach(r, d(2026, 12, 29), "early")
        assertEquals(d(2027, 2, 5), ExpectedPayment.nextExpected(after))                    // before MB-2: 5 Jan
        assertEquals(d(2027, 1, 5), ExpectedPayment.cycleDayOf(d(2026, 12, 29), RecurringInterval.MONTHLY, 5, CFG))
    }

    @Test fun lateFault_aPaymentOnThe5thForThe28thLeavesTheNextDayOnThe28thOfThatMonth() {
        val r = record("l", "Streamflix", d(2026, 11, 28), d(2026, 12, 28), intervalProvenance = Provenance.CONFIRMED)
        assertEquals(PaymentRole.CYCLE, role(r, d(2027, 2, 5)))                            // in 28 Jan's window [21 Jan, 12 Feb]
        val after = attach(r, d(2027, 2, 5), "late")
        assertEquals(d(2027, 2, 28), ExpectedPayment.nextExpected(after))                   // before MB-2: 28 Mar
        assertEquals(PaymentRole.CYCLE, role(after, d(2027, 2, 28)))                        // before MB-2: EXTRA
    }

    @Test fun controlsThatMustNotMove() {
        // Same-month late (RecurringLifecycleTest.kt:286-287): anchor 23, paid 29 Nov -> 23 Dec.
        val late = attach(monthly23(), d(2026, 11, 29), "late")
        assertEquals(d(2026, 12, 23), ExpectedPayment.nextExpected(late))
        // The 31st clamps (RecurringLifecycleTest.kt:37-43, A22R2AddendumTest.kt:50-61).
        assertEquals(d(2027, 2, 28), ExpectedPayment.nextExpected(record("m", "Gym", d(2026, 11, 30), d(2026, 12, 31), d(2027, 1, 31))))
        assertEquals(d(2027, 3, 31), ExpectedPayment.nextExpected(record("m", "Gym", d(2026, 12, 31), d(2027, 1, 31), d(2027, 2, 28))))
        assertEquals(d(2028, 2, 29), ExpectedPayment.nextExpected(record("m", "Gym", d(2027, 10, 31), d(2027, 11, 30), d(2027, 12, 31), d(2028, 1, 31))))
    }

    /**
     * KNOWN FAULT (plan R5 E-8, Q-3 a; later-builds list, live-problems candidate in plan section 12.1). After MB-2 a quarterly cycle
     * payment that crosses a month boundary late leaves the next expected day one month late, and no later alert attaches until the
     * owner adds a payment by hand. This pins MB-2's result; it is NOT the right result (28 Apr).
     */
    @Test fun knownFault_q1_quarterlyLateAcrossAMonth() {
        val r = record("q1", "Insure", d(2026, 7, 28), d(2026, 10, 28), interval = RecurringInterval.QUARTERLY, intervalProvenance = Provenance.CONFIRMED)
        assertEquals(PaymentRole.CYCLE, role(r, d(2027, 2, 5)))                            // in 28 Jan's window [21 Jan, 14 Mar]
        val after = attach(r, d(2027, 2, 5), "q1")
        assertEquals(d(2027, 5, 28), ExpectedPayment.nextExpected(after))                   // KNOWN FAULT: should be 28 Apr
        assertNull(role(after, d(2027, 4, 28)))                                             // before MB-2: EXTRA
        assertNull(role(after, d(2027, 7, 28)))                                             // 28 May's window closed 12 Jul; 28 Aug's opens 21 Aug
        val healed = RecordUpdates.addByHand(after, d(2027, 4, 28), 49_900L, d(2027, 4, 28), CFG)
        assertEquals(PaymentRole.CYCLE, role(healed, d(2027, 7, 28)))
    }

    /** KNOWN FAULT (as q1): an early quarterly payment shows a month-early expected day until the next payment heals it. */
    @Test fun knownFault_q2_quarterlyEarlyAcrossAMonth() {
        val r = record("q2", "Insure", d(2026, 7, 5), d(2026, 10, 5), interval = RecurringInterval.QUARTERLY, intervalProvenance = Provenance.CONFIRMED)
        assertEquals(PaymentRole.CYCLE, role(r, d(2026, 12, 29)))                          // in 5 Jan's window [29 Dec, 19 Feb]
        val after = attach(r, d(2026, 12, 29), "q2")
        assertEquals(d(2027, 3, 5), ExpectedPayment.nextExpected(after))                    // KNOWN FAULT: should be 5 Apr
        assertEquals(CycleStatus.PAYMENT_PENDING, CycleStatuses.of(after, d(2027, 3, 10), null, CFG))
        assertEquals(CycleStatus.NOT_WATCHED, CycleStatuses.of(after, d(2027, 3, 11), null, CFG))   // past grace from 11 Mar
        assertEquals(PaymentRole.CYCLE, role(after, d(2027, 4, 5)))                        // in [26 Feb, 19 Apr]
        assertEquals(d(2027, 7, 5), ExpectedPayment.nextExpected(attach(after, d(2027, 4, 5), "q2b")))
    }

    /** KNOWN FAULT (as q1), annual. */
    @Test fun knownFault_a1_annualLateAcrossAMonth() {
        val r = record("a1", "Domain", d(2025, 1, 28), d(2026, 1, 28), interval = RecurringInterval.ANNUAL, intervalProvenance = Provenance.CONFIRMED)
        assertEquals(PaymentRole.CYCLE, role(r, d(2027, 2, 5)))
        val after = attach(r, d(2027, 2, 5), "a1")
        assertEquals(d(2028, 2, 28), ExpectedPayment.nextExpected(after))                   // KNOWN FAULT: should be 28 Jan 2028
        assertNull(role(after, d(2028, 1, 28)))                                             // before MB-2: EXTRA
    }

    /** MR-2 (draft amendment R3C-MR2, no code change): "31st stays on the 31st". */
    @Test fun mr2_thirtiethThirtyFirstThirtiethGivesTheThirtyFirst() {
        assertEquals(d(2027, 7, 31), ExpectedPayment.nextExpected(record("mr2", "Gym", d(2027, 4, 30), d(2027, 5, 31), d(2027, 6, 30))))
    }
}
