package com.riyo.app.domain.mio

import com.riyo.app.domain.mio.MioTestKit.candidate
import com.riyo.app.domain.mio.MioTestKit.hdfcApp
import com.riyo.app.domain.mio.MioTestKit.paymentThreads
import com.riyo.app.domain.mio.MioTestKit.phonepe
import com.riyo.app.domain.mio.MioTestKit.sms
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * OWNER-MIO-PHASE2-PROMPT-1023, item 4: payment matching and lifecycle. Amount alone never establishes the same transaction.
 * Cases A to E of the owner, plus the observation / event / relationship model.
 */
class PaymentLifecycleTest {
    private val min = 60_000L

    private fun initiated(text: String, ago: Long) = phonepe("Payment initiated", text, ago)
    private fun success(text: String, ago: Long) = phonepe("Payment successful", text, ago)

    // ---------------------------------------------------------------- Case A

    @Test fun caseA_initiatedThenSuccessfulFromOneSourceIsOneTransactionWithLifecycleObservations() {
        val i = initiated("Payment of Rs 2,500 to Amazon initiated.", 8)
        val s = success("Payment of Rs 2,500 to Amazon successful.", 4)
        val r = MioEvidenceGate.resolveRows(listOf(s, i))
        val e = r.events.single()
        assertEquals(2, e.observations.size)
        assertEquals(listOf(EvidenceStage.INITIATED, EvidenceStage.CONFIRMATION), e.lifecycle)
        assertEquals(MatchKind.SAME_LIFECYCLE, r.relationships.single().kind)
        assertFalse(e.mayIncludeDuplicate)
        assertFalse(e.pendingOnly)
        assertEquals("Amazon", e.counterparty)
    }

    @Test fun caseA_inDioToo_aDebitAlertAndItsSuccessConfirmationFromOneAppAreOneThread() {
        val alert = phonepe("PhonePe", "Paid Rs 2,500 to Amazon", 8)
        val confirm = success("Payment of Rs 2,500 to Amazon successful.", 5)
        assertEquals(1, paymentThreads(alert, confirm))
    }

    @Test fun anInitiatedPaymentAloneIsNotCountedAsSpendingYet() {
        val i = initiated("Payment of Rs 2,500 to Amazon initiated.", 8)
        val r = MioEvidenceGate.resolveRows(listOf(i))
        assertTrue(r.events.single().pendingOnly)
        assertEquals(MoneyTotal.NoEvidence, MioTotals.spending(r.events))
    }

    @Test fun lifecycleWithoutTheSameMerchantIsNotJoined() {
        val i = initiated("Payment of Rs 2,500 to Amazon initiated.", 8)
        val s = success("Payment of Rs 2,500 to Flipkart successful.", 4)
        assertEquals(2, MioEvidenceGate.resolveRows(listOf(i, s)).events.size)
    }

    @Test fun aSecondSuccessAfterTheLifecycleIsAMayBeTheSameNotAnotherStep() {
        val i = initiated("Payment of Rs 2,500 to Amazon initiated.", 9)
        val s1 = success("Payment of Rs 2,500 to Amazon successful.", 6)
        val s2 = success("Payment of Rs 2,500 to Amazon successful.", 4)
        val r = MioEvidenceGate.resolveRows(listOf(i, s1, s2))
        assertEquals(2, r.events.size)
        assertEquals(2, r.events.first { it.observations.size == 2 }.observations.size)
        assertTrue(r.events.all { it.mayIncludeDuplicate || it.observations.size == 2 })
        assertTrue(r.relationships.any { it.kind == MatchKind.MAY_BE_THE_SAME })
    }

    // ---------------------------------------------------------------- Case B and D

    @Test fun caseB_twoSamePaymentsAtOneMerchantFarApartAreTwo() {
        val a = success("Payment of Rs 2,500 to Amazon successful.", 25)
        val b = success("Payment of Rs 2,500 to Amazon successful.", 5)
        val r = MioEvidenceGate.resolveRows(listOf(a, b))
        assertEquals(2, r.events.size)
        assertTrue(r.events.none { it.mayIncludeDuplicate })              // far apart: DISTINCT, not even "may be the same"
        assertEquals(2, paymentThreads(a, b))
    }

    @Test fun caseD_sameAmountSameMerchantCloseNoReferenceIsMayBeTheSameAndBothAreKept() {
        val a = success("Payment of Rs 2,500 to Amazon successful.", 6)
        val b = success("Payment of Rs 2,500 to Amazon successful.", 4)
        val r = MioEvidenceGate.resolveRows(listOf(a, b))
        assertEquals(2, r.events.size)                                    // not merged
        assertTrue(r.events.all { it.mayIncludeDuplicate && it.observations.size == 1 })
        val rel = r.relationships.single()
        assertEquals(MatchKind.MAY_BE_THE_SAME, rel.kind)
        assertEquals(com.riyo.app.evidence.Provenance.INFERRED, rel.provenance)
        assertEquals(2, paymentThreads(a, b))                             // Dio does not merge either
    }

    // ---------------------------------------------------------------- Case C and E

    @Test fun caseC_differentMerchantsAreAlwaysTwo() {
        val a = success("Payment of Rs 2,500 to Amazon successful.", 6)
        val b = sms("AX-HDFCBK", "Rs.2,500 debited from A/c XX1234 to Flipkart", 5)
        assertEquals(2, MioEvidenceGate.resolveRows(listOf(a, b)).events.size)
    }

    @Test fun caseE_aSharedReferenceIsOneUnlessSomethingClearlyContradictsIt() {
        val ref = "412345678901"
        val a = candidate("a", pkg = "x.one", at = 0, ref = ref, last4 = "1234")
        assertEquals(MatchKind.SAME_REFERENCE, PaymentMatching.relate(a, candidate("b", pkg = "x.two", at = 60_000, ref = ref, last4 = "1234")))
        assertEquals(MatchKind.DISTINCT, PaymentMatching.relate(a, candidate("c", pkg = "x.two", at = 60_000, ref = ref, last4 = "9999")))
        assertEquals(MatchKind.DISTINCT, PaymentMatching.relate(a, candidate("d", pkg = "x.two", at = 60_000, ref = ref, amount = 2600.0)))
        assertEquals(MatchKind.DISTINCT, PaymentMatching.relate(a, candidate("e", pkg = "x.two", at = 60_000, ref = ref, currency = CurrencyReading.Unsupported("USD", 2500.0))))
        // The same source repeating the same reference is the same payment seen again.
        assertEquals(MatchKind.SAME_REFERENCE, PaymentMatching.relate(a, candidate("f", pkg = "x.one", at = 60_000, ref = ref, last4 = "1234")))
    }

    // ---------------------------------------------------------------- the matrix (item 8)

    @Test fun sameAmountCloseTimestampDifferentSourcesWithNothingElseIsMayBeTheSame() {
        val a = candidate("a", pkg = "x.one", at = 0); val b = candidate("b", pkg = "x.two", at = 2 * min)
        assertEquals(MatchKind.MAY_BE_THE_SAME, PaymentMatching.relate(a, b))
    }

    @Test fun sameAmountFarTimestampIsDistinct() {
        val a = candidate("a", pkg = "x.one", at = 0, merchant = "Amazon", last4 = "1234")
        assertEquals(MatchKind.DISTINCT, PaymentMatching.relate(a, candidate("b", pkg = "x.two", at = 45 * min, merchant = "Amazon", last4 = "1234")))
    }

    @Test fun sameMerchantDifferentTransactionsAreDistinctByReferenceOrAmount() {
        val a = candidate("a", pkg = "x.one", at = 0, merchant = "Amazon", ref = "AAA111111")
        assertEquals(MatchKind.DISTINCT, PaymentMatching.relate(a, candidate("b", pkg = "x.two", at = min, merchant = "Amazon", ref = "BBB222222")))
        assertEquals(MatchKind.DISTINCT, PaymentMatching.relate(a, candidate("c", pkg = "x.two", at = min, merchant = "Amazon", amount = 2400.0)))
    }

    @Test fun sameAccountButDifferentIssuerOrAccountConflicts() {
        val a = candidate("a", pkg = "x.one", at = 0, merchant = "Amazon", last4 = "1234", issuer = "hdfc")
        assertEquals(MatchKind.DISTINCT, PaymentMatching.relate(a, candidate("b", pkg = "x.two", at = min, merchant = "Amazon", last4 = "5678", issuer = "hdfc")))
        assertEquals(MatchKind.DISTINCT, PaymentMatching.relate(a, candidate("c", pkg = "x.two", at = min, merchant = "Amazon", last4 = "1234", issuer = "icici")))
    }

    @Test fun observationEventAndRelationshipAreSeparateThings() {
        val bank = hdfcApp("₹2,500 spent on your card XX1234 at Amazon", 8)
        val text = sms("AX-HDFCBK", "Rs.2,500 debited from A/c XX1234 to Amazon", 6)
        val r = MioEvidenceGate.resolveRows(listOf(bank, text))
        val observation: Observation = r.events.single().observations.first()
        assertEquals(bank.id.toString(), observation.observationId)       // an observation keeps its own id and source
        assertEquals(1, r.events.size)                                    // one canonical event
        val rel = r.relationships.single()                                // and the relationship says how they are tied
        assertEquals(setOf(bank.id.toString(), text.id.toString()), setOf(rel.a, rel.b))
        assertEquals(MatchKind.SAME_SUPPORTED, rel.kind)
    }
}
