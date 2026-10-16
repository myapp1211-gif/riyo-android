package com.riyo.app.domain

import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.engine.EventStage
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.Instances
import com.riyo.app.domain.engine.RelayContext
import com.riyo.app.domain.engine.RelayKind
import com.riyo.app.domain.engine.RelayPolicy
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.EventType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MC-5 emulator rehearsal defects (ledger FABLE-REHEARSAL-0416), on the pure rules. Signed A14 §2.4(iii): every failed-payment
 * alert from a bank or payment app alerts; §2.8 holds bills only. Synthetic texts only.
 */
class Mc5AlertDefectsTest {
    private val paytm = "net.one97.paytm"
    private val hdfc = "com.snapwork.hdfc"

    /** D1: "failed … will be refunded" is the failure itself; a promised refund never settles (ends) the event at once. */
    @Test fun d1_failedPayment_withARefundPromise_isAFailure_notASettledRefund() {
        val n = run(Msg.app(paytm, "Paytm", "Payment failed", "Your payment of Rs 499 to Airtel Prepaid failed. Any amount debited will be refunded in 3-5 days."))
        assertEquals(EventType.PAYMENT_FAILED, n.event?.type)
        assertEquals(EventStage.PAYMENT_FAILED, EventThreads.stageOf(n))
        assertFalse("a promised refund does not settle the failure", Instances.settles(n))
    }

    /** D1 control: a refund that happened still settles the event (unchanged). */
    @Test fun d1_control_aRefundThatHappened_stillSettles() {
        val n = run(Msg.app(paytm, "Paytm", "Refund", "Refund of Rs 499 for your failed payment to Airtel Prepaid has been credited to your account."))
        assertEquals(EventStage.PAYMENT_REFUNDED, EventThreads.stageOf(n))
        assertTrue(Instances.settles(n))
    }

    /** D2: a card's failed payment from the bank's app is a failed payment (§2.4(iii)), not a bill held by §2.8 ("due to" is a cause). */
    @Test fun d2_cardFailedPayment_fromABankApp_isAFailedPaymentAlert_notABill() {
        listOf(
            "Payment of Rs 1,999 on your HDFC card at NETFLIX failed due to insufficient balance.",
            "Payment of Rs.1,999.00 on your HDFC card at NETFLIX failed due to insufficient balance.",
        ).forEach { text ->
            val n = run(Msg.app(hdfc, "HDFC Bank", "HDFC Bank", text))
            assertEquals(text, EventType.PAYMENT_FAILED, n.event?.type)
            assertFalse("$text: not a bill", RelayPolicy.isBill(n))
            assertTrue("$text: §2.4(iii)", RelayPolicy.financialSecurityAlert(n))
            val c = RelayContext(relayOff = emptySet(), missedCalls = true, canNotify = true, mode = AttentionMode.NORMAL, rules = emptyList(),
                androidCategory = null, ongoing = false, chosenOnly = null)
            assertEquals(text, RelayKind.ALERT, RelayPolicy.decide(n, c).kind)
        }
    }

    /** D2 control: a real card bill still is a bill (§2.8 unchanged). */
    @Test fun d2_control_aCardBill_isStillABill() {
        val n = run(Msg.app(hdfc, "HDFC Bank", "HDFC Bank", "Your credit card payment of Rs 8,450 is due today. Pay now to avoid late fees."))
        assertTrue(RelayPolicy.isBill(n))
    }

    /** Every KEEP decision carries a content-free clause code (logged by the listener); other kinds carry none. */
    @Test fun keep_carriesAContentFreeClause() {
        val c = RelayContext(relayOff = emptySet(), missedCalls = true, canNotify = true, mode = AttentionMode.NORMAL, rules = emptyList(),
            androidCategory = null, ongoing = false, chosenOnly = null)
        val otp = run(Msg.app("com.sbi.lotusintouch", "SBI", "SBI", "739104 is your OTP for login. Valid for 5 mins. Do not share."))
        assertEquals("2.2a_code", RelayPolicy.decide(otp, c).clause)
        val bill = run(Msg.app(paytm, "Paytm", "Water bill", "Your water bill of Rs 640 is due on 20-Oct. Pay via UPI to avoid a late fee."))
        assertEquals("2.8_bill", RelayPolicy.decide(bill, c).clause)
        assertEquals("2.2b_hidden", RelayPolicy.decide(bill, c.copy(contentHidden = true)).clause)
        assertEquals("2.9_not_switched_on", RelayPolicy.decide(bill, c.copy(chosenOnly = emptySet())).clause)
        val ok = Regex("""^[0-9a-z._]+$""")
        listOf(otp, bill).forEach { assertTrue(ok.matches(RelayPolicy.decide(it, c).clause)) }
    }

    /**
     * N1 (FABLE-MC5-ALERTFIX-LANDED-1016 review): "Transaction failed. Amount debited will be reversed within 48 hrs" (common UPI
     * wording) is the failure; the reversal is only promised. It never reads "Reversed" (finished), it keeps its obligation, and
     * a failed payment from a bank app still alerts (§2.4(iii)).
     */
    @Test fun n1_failedPayment_withAReversalPromise_isAFailure_notAReversal() {
        val c = RelayContext(relayOff = emptySet(), missedCalls = true, canNotify = true, mode = AttentionMode.NORMAL, rules = emptyList(),
            androidCategory = null, ongoing = false, chosenOnly = null)
        listOf(
            "Transaction failed. Amount debited will be REVERSED within 48 hrs.",
            "UPI payment of Rs 250 to Kirana Store failed. Amount debited will be reversed within 48 hours.",
            "Your payment of Rs.999.00 failed. Amount will be reversed.",
            "Payment of Rs 1,200 failed. If debited, the amount will get reversed in 3-5 working days.",
            "Your UPI transaction of Rs 560 failed. Money debited will be credited back to your account within 2 days.",
            "Payment of Rs 75 declined. Any amount deducted would be credited back shortly.",
        ).forEach { text ->
            val n = run(Msg.app(hdfc, "HDFC Bank", "HDFC Bank", text))
            assertEquals(text, EventType.PAYMENT_FAILED, n.event?.type)
            assertEquals(text, EventStage.PAYMENT_FAILED, EventThreads.stageOf(n))
            assertTrue("$text: the failure keeps its obligation", AttentionLifecycle.hasObligation(n))
            assertFalse("$text: a promise does not settle", Instances.settles(n))
            assertEquals(text, RelayKind.ALERT, RelayPolicy.decide(n, c).kind)
        }
    }

    /** N1 control: a reversal that happened still is a reversal (PAYMENT_REVERSED, unchanged). */
    @Test fun n1_control_aReversalThatHappened_isStillReversed() {
        listOf(
            "Your failed transaction of Rs 250 has been reversed to your account.",
            "Rs 250 debited for your failed UPI payment has been reversed.",
            "Amount of Rs 560 reversed to your account for the failed transaction.",
        ).forEach { text ->
            val n = run(Msg.app(hdfc, "HDFC Bank", "HDFC Bank", text))
            assertEquals(text, EventStage.PAYMENT_REVERSED, EventThreads.stageOf(n))
        }
    }
}
