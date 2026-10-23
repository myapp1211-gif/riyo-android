package com.riyo.app.domain.mio

import com.riyo.app.domain.mio.MioTestKit.candidate
import com.riyo.app.domain.mio.MioTestKit.hdfcApp
import com.riyo.app.domain.mio.MioTestKit.paymentThreads
import com.riyo.app.domain.mio.MioTestKit.phonepe
import com.riyo.app.domain.mio.MioTestKit.sms
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * MIO M-A (owner Q2 A, 2026-10-23): amount, direction and time alone never merge two payments. Same rule for Dio's Event
 * Threads (the rows below run through EventThreads.link) and for Mio's gate (the candidates run through PaymentMatching).
 */
class PaymentMatchingTest {
    private val min = 60_000L

    // ---------------------------------------------------------------- Event Threads (Dio's view)

    @Test fun amazonAndFlipkartAtTheSameAmountAreTwoPayments() {
        val a = sms("AX-HDFCBK", "Rs.2,500 debited from A/c XX1234 to Amazon on 30-09", 10)
        val f = hdfcApp("₹2,500 spent on your card XX1234 at Flipkart", 8)
        assertEquals(2, paymentThreads(a, f))
    }

    @Test fun sameAmountWithNothingElseInCommonIsNotMerged() {
        // Amount, direction and time only: nothing says these are one payment, so they stay two.
        val a = sms("AX-HDFCBK", "Rs 2,500 debited from your account", 10)
        val b = phonepe("PhonePe", "₹2,500 paid successfully", 8)
        assertEquals(2, paymentThreads(a, b))
    }

    @Test fun theSamePaymentSeenByTwoAppsWithEnoughAgreeingEvidenceIsOne() {
        val a = sms("AX-HDFCBK", "Rs.2,500 debited from A/c XX1234 to Swiggy on 30-09", 10)
        val b = hdfcApp("₹2,500 spent on your card XX1234 at Swiggy", 6)
        assertEquals(1, paymentThreads(a, b))
    }

    @Test fun aSharedReferenceIdMergesEvenWithoutAMerchant() {
        val a = sms("AX-HDFCBK", "Rs 2,500 debited from your account. UPI Ref 412345678901", 10)
        val b = phonepe("PhonePe", "₹2,500 paid. UPI Ref 412345678901", 7)
        assertEquals(1, paymentThreads(a, b))
    }

    @Test fun differentReferenceIdsAreTwoPayments() {
        val a = sms("AX-HDFCBK", "Rs.2,500 debited from A/c XX1234 to Swiggy. UPI Ref 412345678901", 10)
        val b = hdfcApp("₹2,500 spent on your card XX1234 at Swiggy. Ref 998877665544", 7)
        assertEquals(2, paymentThreads(a, b))
    }

    @Test fun differentAccountsAreTwoPayments() {
        val a = sms("AX-HDFCBK", "Rs.2,500 debited from A/c XX1234 to Swiggy", 10)
        val b = hdfcApp("₹2,500 spent on your card XX9999 at Swiggy", 7)
        assertEquals(2, paymentThreads(a, b))
    }

    @Test fun aRepeatAlertInsideOneAppIsASecondPayment() {
        val a = sms("AX-HDFCBK", "Rs.2,500 debited from A/c XX1234 to Cafe Moon on 30-09", 12)
        val b = sms("AX-HDFCBK", "Rs.2,500 debited from A/c XX1234 to Cafe Moon on 30-09", 8)
        assertEquals(2, paymentThreads(a, b))
    }

    @Test fun aRefundAfterADebitIsAnotherEvent() {
        val debit = sms("AX-HDFCBK", "Rs.2,500 debited from A/c XX1234 to Amazon", 20)
        val credit = hdfcApp("₹2,500 credited to your account XX1234 from Amazon", 8)
        assertEquals(2, paymentThreads(debit, credit))
    }

    @Test fun paymentsMoreThanThirtyMinutesApartAreTwo() {
        val a = sms("AX-HDFCBK", "Rs.2,500 debited from A/c XX1234 to Swiggy", 50)
        val b = hdfcApp("₹2,500 spent on your card XX1234 at Swiggy", 5)
        assertEquals(2, paymentThreads(a, b))
    }

    @Test fun anAlertAndItsPaymentSuccessfulConfirmationAreOne() {
        // HDFC notification + HDFC confirmation: merchant, account and issuer agree, nothing conflicts.
        val alert = sms("AX-HDFCBK", "Rs.2,500 debited from A/c XX1234 to Amazon on 30-09", 12)
        val confirmation = phonepe("Payment successful", "Payment of Rs 2,500 to Amazon successful from HDFC Bank a/c XX1234.", 9)
        assertEquals(1, paymentThreads(alert, confirmation))
    }

    @Test fun aConfirmationForADifferentMerchantStaysApart() {
        val alert = sms("AX-HDFCBK", "Rs.2,500 debited from A/c XX1234 to Amazon on 30-09", 12)
        val confirmation = phonepe("Payment successful", "Payment of Rs 2,500 to Flipkart successful from HDFC Bank a/c XX1234.", 9)
        assertEquals(2, paymentThreads(alert, confirmation))
    }

    @Test fun threeReportsOfOnePaymentAreOneThread() {
        val bank = hdfcApp("₹2,500 spent on your card XX1234 at Amazon", 12)
        val text = sms("AX-HDFCBK", "Rs.2,500 debited from A/c XX1234 to Amazon on 30-09", 10)
        val confirmation = phonepe("Payment successful", "Payment of Rs 2,500 to Amazon successful from HDFC Bank a/c XX1234.", 8)
        assertEquals(1, paymentThreads(bank, text, confirmation))
    }

    // ---------------------------------------------------------------- the rule itself

    @Test fun relateNeverMergesOnAmountDirectionAndTimeAlone() {
        val a = candidate("a", pkg = "x.one", at = 0)
        val b = candidate("b", pkg = "x.two", at = 2 * min)
        assertEquals(MatchKind.MAY_BE_THE_SAME, PaymentMatching.relate(a, b))
    }

    @Test fun issuerAloneIsNeverEnough() {
        val a = candidate("a", pkg = "x.one", at = 0, issuer = "hdfc")
        val b = candidate("b", pkg = "x.two", at = 2 * min, issuer = "hdfc")
        assertEquals(MatchKind.MAY_BE_THE_SAME, PaymentMatching.relate(a, b))
    }

    @Test fun oneIdentityAgreementNeedsTheIssuerOrTightTime() {
        val m1 = candidate("a", pkg = "x.one", at = 0, merchant = "Amazon")
        val m2 = candidate("b", pkg = "x.two", at = 4 * min, merchant = "AMAZON PAY")
        assertEquals(MatchKind.SAME_SUPPORTED, PaymentMatching.relate(m1, m2))
        val late = candidate("c", pkg = "x.two", at = 20 * min, merchant = "Amazon")
        assertEquals(MatchKind.MAY_BE_THE_SAME, PaymentMatching.relate(m1, late))
        val lateSameIssuer = candidate("d", pkg = "x.two", at = 20 * min, merchant = "Amazon", issuer = "hdfc")
        val m1Issuer = m1.copy(issuer = "hdfc")
        assertEquals(MatchKind.SAME_SUPPORTED, PaymentMatching.relate(m1Issuer, lateSameIssuer))
    }

    @Test fun anyPresentDifferenceIsAConflict() {
        val base = candidate("a", pkg = "x.one", at = 0, merchant = "Amazon", last4 = "1234", issuer = "hdfc")
        fun other(f: (FinancialCandidate) -> FinancialCandidate) = f(candidate("b", pkg = "x.two", at = min, merchant = "Amazon", last4 = "1234", issuer = "hdfc"))
        assertEquals(MatchKind.SAME_SUPPORTED, PaymentMatching.relate(base, other { it }))
        assertEquals(MatchKind.DISTINCT, PaymentMatching.relate(base, other { it.copy(counterparty = "Flipkart") }))
        assertEquals(MatchKind.DISTINCT, PaymentMatching.relate(base, other { it.copy(accountLast4 = "9999") }))
        assertEquals(MatchKind.DISTINCT, PaymentMatching.relate(base, other { it.copy(issuer = "icici") }))
        assertEquals(MatchKind.DISTINCT, PaymentMatching.relate(base, other { it.copy(amount = 2501.0) }))
        assertEquals(MatchKind.DISTINCT, PaymentMatching.relate(base, other { it.copy(direction = FlowDirection.IN) }))
        assertEquals(MatchKind.DISTINCT, PaymentMatching.relate(base, other { it.copy(currency = CurrencyReading.Unsupported("USD", 2500.0)) }))
        assertEquals(MatchKind.DISTINCT, PaymentMatching.relate(base, other { it.copy(observedAt = 31 * min) }))
    }

    @Test fun aMissingFieldIsNeutralNotAConflict() {
        val a = candidate("a", pkg = "x.one", at = 0, merchant = "Amazon", last4 = "1234")
        val b = candidate("b", pkg = "x.two", at = 10 * min, merchant = null, last4 = "1234", issuer = "hdfc")
        // last-4 agrees, merchant absent on one side: one agreement, 10 minutes, no shared issuer on both -> not enough.
        assertEquals(MatchKind.MAY_BE_THE_SAME, PaymentMatching.relate(a, b))
    }

    @Test fun merchantNormalisationKeepsTheOriginalTextAndIgnoresHandlesAndSuffixes() {
        assertEquals("amazon", PaymentMatching.normaliseMerchant("Amazon Pvt Ltd"))
        assertEquals("swiggy", PaymentMatching.normaliseMerchant("swiggy@icici"))
        assertNull(PaymentMatching.normaliseMerchant("q1234567@ybl"))        // an opaque handle names no merchant
        assertNull(PaymentMatching.normaliseMerchant(null))
    }

    @Test fun sameReferenceMergesAndDifferentReferenceSeparates() {
        val a = candidate("a", pkg = "x.one", at = 0, ref = "ABC123456")
        assertEquals(MatchKind.SAME_REFERENCE, PaymentMatching.relate(a, candidate("b", pkg = "x.one", at = min, ref = "ABC123456")))
        assertEquals(MatchKind.DISTINCT, PaymentMatching.relate(a, candidate("c", pkg = "x.two", at = min, ref = "ZZZ999999")))
    }
}
