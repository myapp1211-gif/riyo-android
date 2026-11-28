package com.riyo.app.domain.mio

import com.riyo.app.domain.mio.MioTestKit.hdfcApp
import com.riyo.app.domain.mio.MioTestKit.phonepe
import com.riyo.app.domain.mio.MioTestKit.sms
import com.riyo.app.evidence.Confidence
import com.riyo.app.evidence.Provenance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * MIO M-A (owner lock OWNER-MIO-V1-DECISIONS-LOCKED-1023, item 6): the nine acceptance scenarios of the owner's build prompt,
 * one clearly named test each. A scenario is marked PASS only because its test demonstrates it. Scenario notes say what the
 * test proves and what it does NOT (see the final report for the limits that M-A keeps).
 */
class MioAcceptanceScenariosTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val day = 86_400_000L

    // ------------------------------------------------------------------ 1
    /** Bank app notification + SMS + payment confirmation of one purchase = ONE canonical event with 3 observations. */
    @Test fun scenario1_duplicatePaymentAcrossBankSmsAndConfirmationIsOneEventWithThreeObservations() {
        val bank = hdfcApp("₹2,500 spent on your card XX1234 at Amazon", 12)
        val text = sms("AX-HDFCBK", "Rs.2,500 debited from A/c XX1234 to Amazon on 30-09", 10)
        val confirmation = phonepe("Payment successful", "Payment of Rs 2,500 to Amazon successful from HDFC Bank a/c XX1234.", 8)

        val r = MioEvidenceGate.resolveRows(listOf(text, confirmation, bank))     // order of arrival does not matter
        assertEquals(1, r.events.size)
        val event = r.events.single()
        assertEquals(3, event.observations.size)
        assertEquals(setOf(bank.packageName, text.packageName, confirmation.packageName), event.observations.map { it.packageName }.toSet())
        assertEquals(2500.0, event.amount, 0.0)
        assertEquals(FlowDirection.OUT, event.direction)
        // Provenance: the figures were observed; that three reports are one payment is INFERRED (no shared reference id), capped at MEDIUM.
        assertEquals(Provenance.OBSERVED, event.provenance)
        assertTrue(event.relations.all { it.provenance == Provenance.INFERRED })
        assertEquals(Confidence.MEDIUM, event.confidence)
        assertTrue(event.observations.any { it.stage == EvidenceStage.CONFIRMATION })
        assertEquals("Amazon", event.counterparty)                                 // the text as the alert wrote it
        assertEquals(2, r.decisions.count { it is EvidenceDecision.Duplicate })
        // Dio's Event Threads agree (one rule for both).
        assertEquals(1, MioTestKit.paymentThreads(bank, text, confirmation))
    }

    @Test fun scenario1b_aSharedReferenceIdIsObservedAndHighConfidence() {
        val a = sms("AX-HDFCBK", "Rs 2,500 debited from your account. UPI Ref 412345678901", 10)
        val b = phonepe("PhonePe", "₹2,500 paid. UPI Ref 412345678901", 8)
        val e = MioEvidenceGate.resolveRows(listOf(a, b)).events.single()
        assertEquals(2, e.observations.size)
        assertTrue(e.relations.all { it.provenance == Provenance.OBSERVED && it.kind == MatchKind.SAME_REFERENCE })
        assertEquals(Confidence.HIGH, e.confidence)
    }

    // ------------------------------------------------------------------ 2
    /** Two payments of the same amount to different merchants = TWO events (no over-deduplication). */
    @Test fun scenario2_sameAmountDifferentMerchantsAreTwoEvents() {
        val amazon = sms("AX-HDFCBK", "Rs.2,500 debited from A/c XX1234 to Amazon", 10)
        val flipkart = hdfcApp("₹2,500 spent on your card XX1234 at Flipkart", 8)
        val r = MioEvidenceGate.resolveRows(listOf(amazon, flipkart))
        assertEquals(2, r.events.size)
        assertTrue(r.events.none { it.mayIncludeDuplicate })                       // a conflict is DIFFERENT, not "uncertain"
        assertEquals(setOf("Amazon", "Flipkart"), r.events.mapNotNull { it.counterparty }.toSet())
        assertEquals(2, MioTestKit.paymentThreads(amazon, flipkart))
    }

    @Test fun scenario2b_sameAmountWithTooLittleEvidenceStaysTwoAndIsMarkedUncertain() {
        val a = sms("AX-HDFCBK", "Rs 2,500 debited from your account", 10)
        val b = phonepe("PhonePe", "₹2,500 paid successfully", 8)
        val r = MioEvidenceGate.resolveRows(listOf(a, b))
        assertEquals(2, r.events.size)
        assertTrue(r.events.all { it.mayIncludeDuplicate })
        assertEquals(Confidence.MEDIUM, r.events.first().confidence)
        assertEquals(1, r.decisions.count { it is EvidenceDecision.Uncertain })
    }

    // ------------------------------------------------------------------ 3
    /** "Payment received." with no amount = no event and no fabricated zero. */
    @Test fun scenario3_insufficientEvidenceCreatesNoEventAndNoZero() {
        val n = hdfcApp("Payment received.", 5)
        assertNull(n.event)
        val r = MioEvidenceGate.resolveRows(listOf(n))
        assertTrue(r.events.isEmpty())
        val d = r.decisions.single() as EvidenceDecision.Insufficient
        assertEquals(InsufficientReason.NO_AMOUNT, d.reason)
        // Nothing is counted: no 0 total, no "0 spent".
        assertEquals(MoneyTotal.NothingCountable(1), MioTotals.spending(r.events, notCounted = r.notCounted))
    }

    // ------------------------------------------------------------------ 4
    /** INR 10,000 + USD 500 = no meaningless combined total; the dollar alert is "not counted". */
    @Test fun scenario4_mixedCurrenciesAreNeverCombined() {
        val inr = hdfcApp("₹10,000 spent on your card XX1234 at Apple Store", 20)
        val usd = sms("AX-HDFCBK", "USD 500 spent on your card XX1234 at APPLE.COM", 10)
        val dollar = sms("AX-HDFCBK", "$500 spent on your card XX1234 at Airline", 6)
        val r = MioEvidenceGate.resolveRows(listOf(inr, usd, dollar))
        assertEquals(1, r.events.size)
        assertEquals(10000.0, r.events.single().amount, 0.0)
        assertEquals(listOf(InsufficientReason.NON_INR_CURRENCY, InsufficientReason.NON_INR_CURRENCY), r.insufficient.map { it.reason })
        // The total never contains the dollars and says what it did not count.
        assertEquals(MoneyTotal.Sum(10000.0, "INR", 1, 2), MioTotals.spending(r.events, notCounted = r.notCounted))
        // A list that really contains both currencies has no combined total at all.
        val mixed = MioTotals.sum(listOf(MoneyItem(10000.0, "INR"), MoneyItem(500.0, "USD")))
        assertEquals(MoneyTotal.NotSummable(setOf("INR", "USD"), 0), mixed)
        // The currency is never invented.
        assertEquals(CurrencyReading.NotStated, CurrencyDetector.states("payment received"))
    }

    // ------------------------------------------------------------------ 5
    /** One transaction alone is NOT recurring; at least three at a regular interval "look recurring" (INFERRED, pure helper only). */
    @Test fun scenario5_recurringNeedsThreeObservationsAtARegularInterval() {
        fun obs(vararg days: Int, amount: Double = 499.0) = days.map { RecurringObservation(it * day, amount, "INR") }
        assertEquals(RecurringAssessment.Why.SINGLE_OBSERVATION, (MioRecurring.assess(obs(0)) as RecurringAssessment.NotRecurring).why)
        assertEquals(RecurringAssessment.Why.TOO_FEW, (MioRecurring.assess(obs(0, 30)) as RecurringAssessment.NotRecurring).why)
        assertEquals(RecurringAssessment.Why.IRREGULAR_INTERVAL, (MioRecurring.assess(obs(0, 5, 40)) as RecurringAssessment.NotRecurring).why)
        assertEquals(RecurringAssessment.Why.AMOUNTS_DIFFER,
            (MioRecurring.assess(listOf(RecurringObservation(0, 499.0, "INR"), RecurringObservation(30 * day, 999.0, "INR"), RecurringObservation(60 * day, 499.0, "INR"))) as RecurringAssessment.NotRecurring).why)
        assertEquals(RecurringAssessment.Why.MIXED_CURRENCY,
            (MioRecurring.assess(listOf(RecurringObservation(0, 499.0, "INR"), RecurringObservation(30 * day, 499.0, "USD"), RecurringObservation(60 * day, 499.0, "INR"))) as RecurringAssessment.NotRecurring).why)

        val monthly = MioRecurring.assess(obs(0, 30, 61)) as RecurringAssessment.LooksRecurring
        assertEquals(3, monthly.observations)
        assertEquals(Provenance.INFERRED, monthly.provenance)
        assertEquals(Confidence.MEDIUM, monthly.confidence)
        assertEquals(30.0, monthly.intervalDays, 1.0)
        assertTrue(monthly.nextExpectedAt > monthly.latestAt)
        val weekly = MioRecurring.assess(obs(0, 7, 14, 21)) as RecurringAssessment.LooksRecurring
        assertEquals(4, weekly.observations)
    }

    @Test fun scenario5b_recurringIsDerivedFromCanonicalEventsByMerchantAndNeverFromAMissingMerchant() {
        fun event(id: String, atDay: Int, merchant: String?) = CanonicalFinancialEvent(
            id, FlowDirection.OUT, 199.0, MioCurrency.INR,
            listOf(MioTestKit.candidate(id, at = atDay * day, amount = 199.0, merchant = merchant)), emptyList(),
        )
        val events = listOf(event("1", 0, "Netflix"), event("2", 7, "NETFLIX"), event("3", 14, "Netflix"), event("4", 3, null), event("5", 10, null), event("6", 17, null))
        val by = MioRecurring.byMerchant(events)
        assertEquals(setOf("netflix"), by.keys)                                    // the three merchant-less events are never grouped
        assertTrue(by.getValue("netflix") is RecurringAssessment.LooksRecurring)
    }

    // ------------------------------------------------------------------ 6
    /** Budget 30,000 with 20,000 spent = 10,000 remaining. */
    @Test fun scenario6_budgetOf30000WithTwentyThousandSpentLeavesTenThousand() {
        val ok = MioBudgets.remaining(MioBudget(30000.0, MioCurrency.INR), MoneyTotal.Sum(20000.0, "INR", 4, 0)) as BudgetRemaining.Ok
        assertEquals(10000.0, ok.remaining, 0.0)
        assertEquals(20000.0, ok.used, 0.0)
        assertEquals(20000.0 / 30000.0, ok.utilisation, 1e-9)
        // States (thresholds are stated in MioBudgets).
        assertEquals(BudgetState.AHEAD_OF_SPEND, MioBudgets.state(ok, elapsed = 0.40))
        assertEquals(BudgetState.ON_TRACK, MioBudgets.state(ok, elapsed = 0.60))
        assertEquals(BudgetState.UNDETERMINED, MioBudgets.state(ok, elapsed = null))
        val atLimit = MioBudgets.remaining(MioBudget(30000.0, MioCurrency.INR), MoneyTotal.Sum(29000.0, "INR", 9, 0)) as BudgetRemaining.Ok
        assertEquals(BudgetState.AT_LIMIT, MioBudgets.state(atLimit, 0.5))
        val over = MioBudgets.remaining(MioBudget(30000.0, MioCurrency.INR), MoneyTotal.Sum(32000.0, "INR", 9, 0)) as BudgetRemaining.Ok
        assertEquals(-2000.0, over.remaining, 0.0)
        assertEquals(BudgetState.OVER_BUDGET, MioBudgets.state(over, 0.9))
    }

    @Test fun scenario6b_unsafeInputsAreNamedNeverComputed() {
        val spent = MoneyTotal.Sum(20000.0, "INR", 4, 0)
        assertTrue(MioBudgets.remaining(MioBudget(0.0, MioCurrency.INR), spent) is BudgetRemaining.Invalid)
        assertTrue(MioBudgets.remaining(MioBudget(-5.0, MioCurrency.INR), spent) is BudgetRemaining.Invalid)
        assertTrue(MioBudgets.remaining(MioBudget(Double.NaN, MioCurrency.INR), spent) is BudgetRemaining.Invalid)
        assertTrue(MioBudgets.remaining(MioBudget(30000.0, MioCurrency.INR), MoneyTotal.Sum(-1.0, "INR", 1, 0)) is BudgetRemaining.Invalid)
        assertEquals(BudgetRemaining.MixedCurrency, MioBudgets.remaining(MioBudget(30000.0, MioCurrency.INR), MoneyTotal.NotSummable(setOf("INR", "USD"), 0)))
        assertEquals(BudgetRemaining.MixedCurrency, MioBudgets.remaining(MioBudget(30000.0, MioCurrency.INR), MoneyTotal.Sum(10.0, "USD", 1, 0)))
        assertEquals(BudgetRemaining.InsufficientEvidence, MioBudgets.remaining(MioBudget(30000.0, MioCurrency.INR), MoneyTotal.NoEvidence))
        assertEquals(BudgetRemaining.InsufficientEvidence, MioBudgets.remaining(MioBudget(30000.0, MioCurrency.INR), MoneyTotal.NothingCountable(2)))
    }

    // ------------------------------------------------------------------ 7
    /** No budget = unavailable. Never 0, never an assumed figure. */
    @Test fun scenario7_noBudgetIsUnavailableNotZero() {
        val r = MioBudgets.remaining(null, MoneyTotal.Sum(20000.0, "INR", 4, 0))
        assertEquals(BudgetRemaining.Unavailable, r)
        assertFalse(r is BudgetRemaining.Ok)
        assertEquals(BudgetRemaining.Unavailable, MioBudgets.remaining(null, MoneyTotal.NoEvidence))
    }

    // ------------------------------------------------------------------ 8
    /** Partial history: activity can be summarised, the balance stays unavailable and is never computed. */
    @Test fun scenario8_partialHistorySummarisesActivityButNeverComputesABalance() {
        val rows = listOf(
            hdfcApp("₹2,500 spent on your card XX1234 at Amazon", 30),
            sms("AX-HDFCBK", "Rs 40,000 credited to A/c XX1234 by salary", 20),
            sms("AX-HDFCBK", "Avl Bal Rs 38,000 in A/c XX1234", 10),                  // a balance notice: not a transaction
        )
        val r = MioEvidenceGate.resolveRows(rows)
        // Restated at equal strength under the owner's standing build delegation (Master's pin P-17 of the MB-2 plan) (plan R5 section 4; N-2, the owner's Route B Q8 "remove 2, name 2"): MioAccounts, the unused last-four
        // grouping, is removed. The same facts are asserted on the events themselves: the last four digits stay read only for
        // telling payments apart (the named use), the totals are the same sums, and no balance is computed or carried.
        // Was: MioAccounts.activity(r.events).single { it.last4 == "1234" } with events 2, moneyOut 2,500, moneyIn 40,000, balance Unavailable.
        assertEquals(listOf("1234", "1234"), r.events.map { it.accountLast4 })
        assertEquals(MoneyTotal.Sum(2500.0, "INR", 1, 0), MioTotals.spending(r.events))
        assertEquals(MoneyTotal.Sum(40000.0, "INR", 1, 0), MioTotals.sum(r.events.filter { it.direction == FlowDirection.IN }.map { MoneyItem(it.amount, it.currency.code) }))
        assertTrue("no balance is computed or carried", r.events.none { it.amount == 38000.0 || it.amount == 37500.0 })
        // The balance notice created no event and no amount.
        assertEquals(2, r.events.size)
        assertTrue(rows.last().event == null || rows.last().event?.amount == null)
    }

    // ------------------------------------------------------------------ 9
    /**
     * Investment boundary: no advice wording and no advice code path exists. M-A has NO investment feature at all (no event type,
     * no holding, no screen); this scan proves the Mio code and the event vocabulary cannot say or do anything of the kind.
     * The positive half ("observed holding is displayed") is not part of M-A (owner Q11 B: investments only in M-C).
     */
    @Test fun scenario9_noInvestmentAdviceWordingOrCodePathExists() {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val forbidden = Regex("""\b(buy|sell|hold|averaging|market timing|recommend\w*|should (buy|sell|invest)|best time|target price|trade|trading signal)\b""", RegexOption.IGNORE_CASE)
        val mio = File(root, "com/riyo/app/domain/mio")
        val offenders = mio.walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, l -> if (forbidden.containsMatchIn(l)) "${f.name}:${i + 1}: ${l.trim().take(80)}" else null }
        }.toList()
        assertTrue("advice wording in Mio code: $offenders", offenders.isEmpty())
        // No code path: the event vocabulary has no investment or trade type, and Mio writes nothing.
        val types = com.riyo.app.domain.model.EventType.entries.map { it.name }
        assertTrue(types.none { it.contains("INVEST") || it.contains("TRADE") || it.contains("HOLDING") })
        // Restated at equal strength under the owner's standing build delegation (Master's pin P-17 of the MB-2 plan): was assertTrue(MioAccounts.activity(emptyList()).isEmpty()); MioAccounts is removed (N-2).
        assertTrue(MioEvidenceGate.resolveRows(emptyList()).events.isEmpty())
    }

    // ------------------------------------------------------------------ period foundations (item 9, supports 6)
    @Test fun periodsResolveWithAnInjectedZoneAndNoClock() {
        val today = LocalDate.of(2026, 10, 23).atStartOfDay(zone).toInstant().toEpochMilli()
        val cur = MioPeriod.CurrentMonth.bounds(today, zone)!!
        assertEquals(LocalDate.of(2026, 10, 1).atStartOfDay(zone).toInstant().toEpochMilli(), cur.first)
        assertEquals(LocalDate.of(2026, 11, 1).atStartOfDay(zone).toInstant().toEpochMilli() - 1, cur.last)
        val prev = MioPeriod.PreviousMonth.bounds(today, zone)!!
        assertEquals(LocalDate.of(2026, 9, 1).atStartOfDay(zone).toInstant().toEpochMilli(), prev.first)
        assertEquals(22.0 / 31.0, MioPeriod.CurrentMonth.elapsed(today, zone)!!, 1e-9)
        assertNull(MioPeriod.Custom(LocalDate.of(2026, 10, 5), LocalDate.of(2026, 10, 5)).bounds(today, zone))
    }
}
