package com.riyo.app.domain

import com.riyo.app.domain.engine.TextSignals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MIO M-A (owner lock 2026-10-23, item 3): the transaction amount is chosen from context, not "the first rupee amount".
 * Synthetic alerts only.
 */
class ContextualAmountTest {
    private fun amount(text: String, title: String = "AX-HDFCBK") = TextSignals.extract(title, text).amountValue

    // ---- the owner's example and the balance placements

    @Test fun balanceFirstThenPaymentGivesThePayment() =
        assertEquals(2500.0, amount("Available balance Rs 50,000. Payment of Rs 2,500 received.")!!, 0.0)

    @Test fun balanceLastGivesTheDebit() =
        assertEquals(500.0, amount("Rs.500.00 debited from A/c XX1234 to Swiggy. Avl Bal Rs.4,500.00")!!, 0.0)

    @Test fun balanceFirstGivesTheDebit() =
        assertEquals(500.0, amount("Avl Bal: Rs 50,000. Rs 500 debited from A/c XX1234 at Zomato")!!, 0.0)

    @Test fun balanceInTheSameSentenceBeforeTheDebit() =
        assertEquals(500.0, amount("Bal Rs 50,000 and Rs 500 debited from A/c XX1234 to Swiggy")!!, 0.0)

    @Test fun balanceNamedAfterTheAmount() =
        assertEquals(500.0, amount("Rs 50,000 is your available balance. Rs 500 debited at Uber")!!, 0.0)

    @Test fun closingBalanceAndBalAfterTxnAreNotTheAmount() {
        assertEquals(1200.0, amount("Rs 1,200 credited to A/c XX9876. Closing balance Rs 8,900")!!, 0.0)
        assertEquals(300.0, amount("Rs 300 spent on card XX4321 at Cafe. Bal after txn Rs 7,000")!!, 0.0)
    }

    @Test fun balanceOnlyAlertHasNoTransactionAmount() {
        val s = TextSignals.extract("HDFC Bank", "Your available balance is Rs 50,000")
        assertNull(s.amountValue)
        assertFalse(s.hasMoney)
        // The text still talks about money, so a bank balance notice is classified as before.
        assertTrue(s.mentionsMoney)
        assertNull(amount("Avl Bal: Rs.12,345.67 as on 30-Sep"))
    }

    // ---- no balance, two amounts, existing valid parsing

    @Test fun noBalanceKeepsTheFirstAmountAsBefore() {
        assertEquals(45000.0, amount("Rs.45,000.00 debited from A/c XX4521 to VPA shop@okaxis on 30-Sep")!!, 0.0)
        assertEquals(800.0, amount("Rs 800 spent on your card at FAKE CAFE")!!, 0.0)
        assertEquals(2000.0, amount("Rs 2,000 credited to your account")!!, 0.0)
        assertEquals(2500.0, amount("₹2,500 spent on your card XX1234 at Swiggy", "HDFC Bank")!!, 0.0)
    }

    @Test fun twoTransactionAmountsKeepTheFirst() =
        assertEquals(500.0, amount("Rs 500 debited from A/c XX1234. Earlier Rs 700 credited")!!, 0.0)

    @Test fun actionLanguageBeatsPosition() =
        assertEquals(900.0, amount("Cashback Rs 50 offer. Payment of Rs 900 received from Ravi")!!, 0.0)

    // ---- limits, outstanding, EMI, minimum due

    @Test fun creditLimitIsNeverTheAmount() {
        assertEquals(750.0, amount("Credit card XX1234: min due Rs 750 by 25 Oct. Credit limit Rs 1,00,000")!!, 0.0)
        assertEquals(1500.0, amount("Credit limit Rs 1,00,000. Rs 1,500 spent on card XX1234 at Amazon")!!, 0.0)
        assertNull(amount("Your credit limit is Rs 1,00,000"))
        assertNull(amount("Available limit Rs 85,000 on your card"))
    }

    @Test fun outstandingAndTotalDueAreDueAmounts() {
        assertEquals(15000.0, amount("Total amount due Rs 15,000 for card XX1234, minimum Rs 750, due 25 Oct")!!, 0.0)
        assertEquals(15000.0, amount("Outstanding Rs 15,000 on your credit card, pay by 25 Oct")!!, 0.0)
    }

    @Test fun emiAndMinimumDueAreNotLostToTheLimitWording() {
        assertEquals(5000.0, amount("Your EMI of Rs 5,000 is due on 5 Nov. Loan limit Rs 2,00,000")!!, 0.0)
        assertEquals(600.0, amount("Minimum due Rs 600 on card XX1234 due 28 Oct")!!, 0.0)
    }

    @Test fun billAmountBeatsAnOlderBillMention() =
        assertEquals(1200.0, amount("Your electricity bill of Rs 1,200 is due on 5 Oct. Last bill Rs 900", "BESCOM")!!, 0.0)

    @Test fun decimalAmountsAndTheRsDotFormStillParse() {
        assertEquals(1999.0, amount("Payment of Rs.1,999.00 on your HDFC card at NETFLIX failed")!!, 0.0)
        assertEquals(12.5, amount("INR 12.50 debited from A/c XX1234")!!, 0.0)
    }

    // ---- OWNER-MIO-PHASE2-PROMPT-1023 matrix: refund, fee, transfer, malformed, balance before/after the payment

    @Test fun refundFeeAndTransferAmountsAreTheMovedAmountNotTheBalance() {
        assertEquals(300.0, amount("Refund of Rs 300 credited to A/c XX1234. Avl bal Rs 9,000")!!, 0.0)
        assertEquals(5.9, amount("Rs 5.90 SMS charges debited from A/c XX1234. Avl Bal Rs 4,000")!!, 0.0)
        assertEquals(1000.0, amount("Rs 1,000 transferred to Ravi via UPI. Avl bal Rs 2,000")!!, 0.0)
        assertEquals(1000.0, amount("Avl bal Rs 2,000. Rs 1,000 transferred to Ravi via UPI")!!, 0.0)
    }

    @Test fun malformedAmountsAreNeverInvented() {
        assertNull(amount("Rs. debited from your account"))
        assertNull(amount("Rs abc debited"))
        assertNull(amount("amount debited, balance unknown"))
        assertNull(amount("Rs - credited"))
    }

    @Test fun balanceBeforeAndAfterThePaymentBothGiveThePayment() {
        assertEquals(2500.0, amount("Payment of Rs 2,500 received. Available balance Rs 50,000.")!!, 0.0)
        assertEquals(2500.0, amount("Available balance Rs 50,000. Payment of Rs 2,500 received.")!!, 0.0)
        assertEquals(2500.0, amount("Closing balance Rs 50,000 after Rs 2,500 debited")!!, 0.0)
    }

    // ---- Phase 2C probes: a total is never replaced by the minimum; "Bal." spellings are balances

    @Test fun aTotalDueIsPreferredOverTheMinimumInEveryOrder() {
        val a = TextSignals.extract("HDFC Bank", "Total Amt Due Rs 12,345 Min Amt Due Rs 617 due 5 Nov")
        assertEquals(12345.0, a.amountValue!!, 0.0); assertFalse(a.amountIsMinimum); assertEquals("617", a.otherAmount)
        assertEquals(12345.0, amount("Min Amt Due Rs 617, Total Amt Due Rs 12,345 due 5 Nov")!!, 0.0)
        assertEquals(12345.0, amount("Minimum due Rs 617. Total due Rs 12,345 by 5 Nov")!!, 0.0)
        assertEquals(12345.0, amount("MAD Rs 617 Total due Rs 12,345 due 5 Nov")!!, 0.0)
        assertEquals(12345.0, amount("Outstanding Rs 12,345. Minimum Amount Due Rs 617 payable by 5 Nov")!!, 0.0)
        assertEquals(12345.0, amount("Total Amt Due Rs 12,345 due on 5 Nov. Min Amt Due Rs 617")!!, 0.0)
    }

    @Test fun onlyAMinimumIsUsedAndLabelledAsTheMinimum() {
        val s = TextSignals.extract("HDFC Bank", "Minimum due Rs 600 on card XX1234 due 28 Oct")
        assertEquals(600.0, s.amountValue!!, 0.0); assertTrue(s.amountIsMinimum)
        assertTrue(TextSignals.extract("HDFC Bank", "MAD Rs 600 due 28 Oct").amountIsMinimum)
        assertFalse(TextSignals.extract("HDFC Bank", "Total due Rs 6,000 due 28 Oct").amountIsMinimum)
        assertNull("a minimum balance is not a minimum due", amount("Rs 5,000 minimum balance required in your account"))
    }

    @Test fun balDotAndOtherBalanceSpellingsAreBalances() {
        listOf("Bal. Rs 5,000", "Avl. Bal. Rs 5,000", "Avail Bal. Rs 5,000", "Av Bal Rs 5,000", "Avl Bal Rs 5,000", "Bal: Rs 5,000", "Avl Lmt Rs 5,000").forEach {
            assertNull(it, amount(it))
        }
        assertEquals(500.0, amount("Rs 500 debited from A/c XX1234. Bal. Rs 5,000")!!, 0.0)
        assertEquals(500.0, amount("Avl. Bal. Rs 5,000. Rs 500 debited at Uber")!!, 0.0)
    }
}
