package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.mio.CurrencyReading
import com.riyo.app.domain.mio.EvidenceStage
import com.riyo.app.domain.mio.FlowDirection
import com.riyo.app.domain.mio.MoneySourceClass
import com.riyo.app.domain.mio.recurring.RecurringTestKit.CFG
import com.riyo.app.domain.mio.recurring.RecurringTestKit.d
import com.riyo.app.domain.mio.recurring.RecurringTestKit.event
import com.riyo.app.domain.mio.recurring.RecurringTestKit.series
import com.riyo.app.domain.mio.recurring.RecurringTestKit.zone
import com.riyo.app.evidence.Confidence
import com.riyo.app.evidence.Provenance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A22 matrix ST-1 to ST-11 and the owner's recognition list: 1, 2, 3 regular, 3 irregular, never amount or merchant alone. */
class RecurringRecognitionTest {
    private fun suggest(events: List<com.riyo.app.domain.mio.CanonicalFinancialEvent>, cfg: RecurringConfig = CFG) =
        RecurringSuggestions.compute(events, emptyList(), emptyList(), { false }, cfg, zone)

    @Test fun onePaymentIsNeverASubscription() {
        val s = suggest(series("Streamflix", d(2026, 10, 23)))
        assertTrue(s.subscriptions.isEmpty() && s.insufficient.isEmpty())
    }

    @Test fun twoPaymentsAboutAMonthApartAreNotMonthlyAndSayNotEnoughHistory() {
        val ev = series("Streamflix", d(2026, 9, 23), d(2026, 10, 23))
        val s = suggest(ev)
        assertTrue(s.subscriptions.isEmpty())
        assertEquals(listOf("streamflix"), s.insufficient.map { it.merchantKey })
        assertTrue(RecurrenceInference.infer(ev.map { d(2026, 9, 23) }.take(0), config = CFG) is Inference.Unknown)
        assertEquals(Inference.Why.TOO_FEW, (RecurrenceInference.infer(listOf(d(2026, 9, 23), d(2026, 10, 23)), config = CFG) as Inference.Unknown).why)
        assertEquals("Not enough history kept to tell.", RecurringStrings.NOT_ENOUGH_HISTORY)
    }

    @Test fun threeRegularPaymentsAreWeeklyFortnightlyOrMonthlyAndAreInferredNeverAbove_Medium() {
        fun kind(vararg days: java.time.LocalDate) = suggest(series("Streamflix", *days)).subscriptions.single()
        val weekly = kind(d(2026, 10, 2), d(2026, 10, 9), d(2026, 10, 16))
        assertEquals(RecurringInterval.WEEKLY, weekly.interval); assertEquals(Provenance.INFERRED, weekly.provenance)
        assertTrue(weekly.confidence <= Confidence.MEDIUM); assertEquals(3, weekly.days.size)
        assertEquals(RecurringInterval.FORTNIGHTLY, kind(d(2026, 9, 18), d(2026, 10, 2), d(2026, 10, 16)).interval)
        assertEquals(RecurringInterval.MONTHLY, kind(d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23)).interval)
    }

    @Test fun quarterlyAndAnnualNeedTheirRealSpan() {
        assertEquals(RecurringInterval.QUARTERLY, suggest(series("Insurer", d(2026, 1, 15), d(2026, 4, 15), d(2026, 7, 15))).subscriptions.single().interval)
        assertEquals(RecurringInterval.ANNUAL, suggest(series("Domain", d(2024, 3, 9), d(2025, 3, 9), d(2026, 3, 9))).subscriptions.single().interval)
        // Two yearly payments are not enough, and an owner-stated interval is used at once.
        assertTrue(suggest(series("Domain", d(2025, 3, 9), d(2026, 3, 9))).subscriptions.isEmpty())
        val confirmed = RecordUpdates.confirmInterval(RecurringTestKit.record("x", "Domain", d(2026, 3, 9), interval = RecurringInterval.UNKNOWN, intervalProvenance = null), RecurringInterval.ANNUAL, d(2026, 3, 10))
        assertEquals(Provenance.CONFIRMED, confirmed.intervalProvenance); assertEquals(d(2027, 3, 9), ExpectedPayment.nextExpected(confirmed))
    }

    @Test fun threeIrregularGapsAreUnknownAndNeverGuessed() {
        val days = listOf(d(2026, 9, 1), d(2026, 9, 6), d(2026, 9, 29), d(2026, 10, 8))   // gaps 5, 23, 9
        assertEquals(Inference.Why.IRREGULAR, (RecurrenceInference.infer(days, config = CFG) as Inference.Unknown).why)
        assertTrue(suggest(series("Streamflix", *days.toTypedArray())).subscriptions.isEmpty())
    }

    @Test fun amountAloneNeverSuggests() {
        // Three different shops, the same amount, perfectly regular days: each shop has ONE payment.
        val ev = listOf(event("a", d(2026, 10, 2), "Shop A"), event("b", d(2026, 10, 9), "Shop B"), event("c", d(2026, 10, 16), "Shop C"))
        assertTrue(suggest(ev).subscriptions.isEmpty())
    }

    @Test fun merchantAloneNeverSuggests() {
        val ev = listOf(event("a", d(2026, 9, 1), "Corner Store", 120.0), event("b", d(2026, 9, 4), "Corner Store", 870.0), event("c", d(2026, 10, 2), "Corner Store", 45.0))
        assertTrue(suggest(ev).subscriptions.isEmpty())
    }

    @Test fun twoServicesAtTheSamePriceAreTwoSuggestionsNeverOne() {
        val days = arrayOf(d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23))
        val s = suggest(series("Streamflix", *days, amount = 499.0) + series("Primeshop", *days, amount = 499.0))
        assertEquals(setOf("streamflix", "primeshop"), s.subscriptions.map { it.merchantKey }.toSet())
        assertEquals(2, s.subscriptions.size)
    }

    @Test fun onlySettledInrFinancialPaymentsCount() {
        val days = arrayOf(d(2026, 10, 2), d(2026, 10, 9), d(2026, 10, 16))
        fun many(f: (String, java.time.LocalDate) -> com.riyo.app.domain.mio.CanonicalFinancialEvent) = days.mapIndexed { i, x -> f("e$i", x) }
        // a chat, a UPI handle, a refund, another currency, an initiated-only payment, no merchant: none of them suggests
        assertTrue(suggest(many { id, x -> event(id, x, "Ravi", source = MoneySourceClass.CONVERSATIONAL) }).subscriptions.isEmpty())
        assertTrue(suggest(many { id, x -> event(id, x, "q1234567@ybl") }).subscriptions.isEmpty())
        assertTrue(suggest(many { id, x -> event(id, x, "Streamflix", dir = FlowDirection.IN) }).subscriptions.isEmpty())
        assertTrue(suggest(many { id, x -> event(id, x, "Streamflix", currency = CurrencyReading.Unsupported("USD", 5.0)) }).subscriptions.isEmpty())
        assertTrue(suggest(many { id, x -> event(id, x, "Streamflix", stage = EvidenceStage.INITIATED) }).subscriptions.isEmpty())
        assertTrue(suggest(many { id, x -> event(id, x, null) }).subscriptions.isEmpty())
    }

    @Test fun retentionRealityTheEngineReflectsExactlyTheRowsGiven() {
        val all = series("Streamflix", d(2026, 10, 2), d(2026, 10, 9), d(2026, 10, 16), d(2026, 10, 23))
        val today = d(2026, 10, 23)
        fun within(daysKept: Long) = all.filter { it.firstObservedAt >= RecurringTestKit.epoch(today.minusDays(daysKept)) }
        // 7 days keeps two rows (16th and 23rd): no weekly pattern of 3; 30 days keeps all four: a suggestion.
        assertTrue(suggest(within(7)).subscriptions.isEmpty())
        assertTrue(suggest(within(1)).subscriptions.isEmpty())
        assertEquals(RecurringInterval.WEEKLY, suggest(within(30)).subscriptions.single().interval)
    }

    @Test fun aRecordOrALiveDismissalSilencesASuggestion() {
        val ev = series("Streamflix", d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23))
        assertTrue(RecurringSuggestions.compute(ev, emptyList(), listOf(RecurringTestKit.monthly23()), { false }, CFG, zone).subscriptions.isEmpty())
        assertTrue(RecurringSuggestions.compute(ev, emptyList(), emptyList(), { it == "streamflix" }, CFG, zone).subscriptions.isEmpty())
    }

    @Test fun handAddedPaymentsNeverCountTowardTheThreeObservations() {
        val r = RecurringTestKit.record("x", "Streamflix", d(2026, 9, 23), d(2026, 10, 23), interval = RecurringInterval.UNKNOWN, intervalProvenance = null)
        val withHand = RecordUpdates.addByHand(r, d(2026, 8, 23), 49_900L, d(2026, 10, 24), CFG)
        assertEquals(3, withHand.payments.size)
        assertEquals(1, withHand.payments.count { it.entrySource == EntrySource.HAND_ADDED })
        assertEquals("two observed + one hand-added is not three observations", RecurringInterval.UNKNOWN, withHand.interval)
        assertNull(withHand.intervalProvenance)
        // A third OBSERVED payment does infer it.
        val third = RecordUpdates.attach(r, RecurringTestKit.fact("Streamflix", d(2026, 8, 23)), PaymentRole.CYCLE, "k1", d(2026, 10, 24), CFG)
        assertEquals(RecurringInterval.MONTHLY, third.interval)
    }
}
