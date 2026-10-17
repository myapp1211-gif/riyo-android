package com.riyo.app.domain

import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.engine.RelayAction
import com.riyo.app.domain.engine.RelayContext
import com.riyo.app.domain.engine.RelayDecision
import com.riyo.app.domain.engine.RelayKind
import com.riyo.app.domain.engine.RelayPolicy
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner rulings before the MC-5 switch-on (ledger OWNER-MC5-SWITCHON-RULINGS-1016), on the pure relay rules. Synthetic texts.
 *  (2) "Not you?" boilerplate does not by itself make a bank card spend unusual (signed A14 §2.4(iii)): alert only on fraud or
 *      suspicious wording, or a card spend the bank itself flags as unusual.
 *  (3) Pay / Block / Accept keep an item on the phone (§2.2(c)) only on fraud or suspicious, UPI-request and AutoPay-type items.
 *      An ordinary bill's "Pay now", Truecaller's "Block" and a social app's "Accept" no longer keep it; a bill still stays,
 *      by §2.8 (RelayPolicy.Flags.billsMove = false), and its keep reason says so.
 *  (4) Failed bill / card payments alert (unchanged; a control here).
 */
class Mc5SwitchOnRulingsTest {
    private val hdfc = "com.snapwork.hdfc"
    private val icici = "com.csam.icici.bank.imobile"
    private val kotak = "com.msf.kbank.mobile"
    private val sms = "com.google.android.apps.messaging"

    @After fun resetFlags() { RelayPolicy.Flags.billsMove = false }

    private val c = RelayContext(relayOff = emptySet(), missedCalls = true, canNotify = true, mode = AttentionMode.NORMAL, rules = emptyList(),
        androidCategory = null, ongoing = false, chosenOnly = null)

    private fun decide(n: RiyoNotification, actions: List<String> = emptyList(), cat: String? = null): RelayDecision =
        RelayPolicy.decide(n, c.copy(actions = actions.map { RelayAction(it) }, androidCategory = cat))

    // ---------------------------------------------------------------- ruling (2): "Not you?" boilerplate

    /** Ordinary card spends whose only "risk" wording is the bank's standard dispute footer. */
    private val boilerplateSpends = listOf(
        Triple(hdfc, "HDFC Bank", "Spent Rs.500 On HDFC Bank Card 1234 At AMAZON On 2026-10-16:10:00:00. Not You? To Block+Reissue Call 18002586161/SMS BLOCK CC 1234 to 7308080808"),
        Triple(hdfc, "HDFC Bank", "Rs 500 spent on HDFC Bank Credit Card XX1234 at AMAZON. Not you? Call 1800 258 6161"),
        Triple(icici, "ICICI Bank", "INR 1,250.00 spent using ICICI Bank Card XX4321 on 16-Oct-26 on SWIGGY. If not done by you, call 18002662 or SMS BLOCK 4321 to 9215676766"),
        Triple(kotak, "Kotak Bank", "Rs.899 spent via Kotak Debit Card XX5678 at FLIPKART on 16/10/2026. Not you? Report unauthorised transaction at https://kotak.test/fraud"),
        Triple(sms, "AX-HDFCBK", "Rs 320 debited from your HDFC Bank Card XX1234 at ZOMATO. If not initiated by you, call 18002586161 to block your card"),
    )

    @Test fun r2_notYouBoilerplate_doesNotMakeACardSpendUnusual_movesQuietly() {
        boilerplateSpends.forEach { (pkg, title, text) ->
            val n = run(Msg.app(pkg, title, title, text))
            assertTrue("$text: from a bank", RelayPolicy.fromBank(n))
            assertFalse("$text: boilerplate is not the bank flagging this spend", RelayPolicy.unusualCardSpend(n))
            assertFalse("$text: boilerplate is not fraud wording", RelayPolicy.fraudLooking(n))
            assertFalse("$text: no §2.4(iii) alert", RelayPolicy.financialSecurityAlert(n))
            assertEquals(text, RelayKind.BUNDLE, decide(n).kind)
        }
    }

    /** Control: real fraud or suspicious wording from a bank still alerts, with or without the footer. */
    @Test fun r2_control_fraudWording_fromABank_stillAlerts() {
        listOf(
            Triple(hdfc, "HDFC Bank", "Suspicious transaction on your account. Not you? Call 1800"),
            Triple(sms, "AX-HDFCBK", "Unauthorised transaction detected on your card XX1234. Call 1800 if not you"),
            Triple(icici, "ICICI Bank", "Fraud alert: a login attempt from a new device on your account. If not done by you, call 18002662"),
            Triple(kotak, "Kotak Bank", "Unauthorized transaction of Rs 4,999 on your Kotak card XX5678"),
        ).forEach { (pkg, title, text) ->
            val n = run(Msg.app(pkg, title, title, text))
            assertTrue("$text: fraud wording", RelayPolicy.fraudLooking(n))
            assertTrue("$text: §2.4(iii)", RelayPolicy.financialSecurityAlert(n))
            assertEquals(text, RelayKind.ALERT, decide(n).kind)
        }
    }

    /** Control: a card spend the bank itself flags (international or foreign, declined, first online use) still alerts, footer or not. */
    @Test fun r2_control_bankFlaggedUnusualSpend_stillAlerts() {
        listOf(
            Triple(hdfc, "HDFC Bank", "International transaction of USD 40 on your HDFC Bank Credit Card XX1234. Not you? Call 1800 258 6161"),
            Triple(icici, "ICICI Bank", "Your ICICI Bank Card XX4321 was used for a foreign transaction of EUR 25 at PARIS. If not done by you, call 18002662"),
            Triple(hdfc, "HDFC Bank", "Transaction of Rs 12,000 on your HDFC Bank Card XX1234 at CROMA was declined"),
            Triple(sms, "VM-ICICIB", "First online transaction on your ICICI Bank Debit Card XX4321: Rs 2,100 spent at MYNTRA"),
        ).forEach { (pkg, title, text) ->
            val n = run(Msg.app(pkg, title, title, text))
            assertTrue("$text: flagged by the bank", RelayPolicy.financialSecurityAlert(n))
            assertEquals(text, RelayKind.ALERT, decide(n).kind)
        }
    }

    /** Control: fraud wording from an unrecognised sender still moves quietly (unchanged). */
    @Test fun r2_control_fraudFromAnUnrecognisedSender_movesQuietly() {
        val n = run(Msg.app(sms, "VK-REWRDS", "VK-REWRDS", "Suspicious activity on your card. Not you? Click http://x.test"))
        assertFalse(RelayPolicy.financialSecurityAlert(n))
        assertEquals(RelayKind.BUNDLE, decide(n).kind)
    }

    /** Phase 2 note A: an alert that LEADS with the question is read whole, so its fraud wording still alerts. */
    @Test fun r2_control_alertThatLeadsWithTheQuestion_stillAlerts() {
        listOf(
            Triple(hdfc, "HDFC Bank", "Not you? Suspicious transaction of Rs 50,000 on your card XX1234 at ELECTRO."),
            Triple(icici, "ICICI Bank", "Was this not you? Unauthorised login from a new device on your account."),
            Triple(sms, "AX-HDFCBK", "Not you? Fraud alert: unauthorized transaction on your card XX1234."),
        ).forEach { (pkg, title, text) ->
            val n = run(Msg.app(pkg, title, title, text))
            assertTrue("$text: fraud wording is read", RelayPolicy.fraudLooking(n))
            assertEquals(text, RelayKind.ALERT, decide(n).kind)
        }
    }

    // ---------------------------------------------------------------- ruling (3): Pay / Block / Accept

    private val waterBill = { run(Msg.app("net.one97.paytm", "Paytm", "Water bill", "Your water bill of Rs 640 is due on 20-Oct. Pay now to avoid a late fee.")) }
    private val cardBill = { run(Msg.app(hdfc, "HDFC Bank", "HDFC Bank", "Your credit card payment of Rs 8,450 is due today. Pay now to avoid late fees.")) }

    @Test fun r3_billPayNow_doesNotKeepByItsAction_staysAsABill_2_8() {
        for ((what, bill) in listOf("water bill" to waterBill(), "card bill" to cardBill())) {
            assertTrue("$what: a bill", RelayPolicy.isBill(bill))
            for (labels in listOf(listOf("Pay now"), listOf("Pay"), listOf("Pay ₹640", "View details"), listOf("Pay bill"))) {
                assertFalse("$what $labels: not a safety action", RelayPolicy.consequentialActions(bill, labels.map { RelayAction(it) }))
                val d = decide(bill, labels)
                assertEquals("$what $labels", RelayKind.KEEP_ON_PHONE, d.kind)
                assertEquals("$what $labels: kept by §2.8, not by the action", "2.8_bill", d.clause)
                assertEquals("a bill (waits for OD-1)", d.reason)
            }
        }
    }

    /** Once bills may move (§2.8, after OD-1), a bill's "Pay now" moves too: the action never kept it. */
    @Test fun r3_billPayNow_movesOnceBillsMove() {
        RelayPolicy.Flags.billsMove = true
        assertEquals(RelayKind.BUNDLE, decide(waterBill(), listOf("Pay now")).kind)
    }

    @Test fun r3_truecallerBlock_moves() {
        val spam = run(Msg.app("com.truecaller", "Truecaller", "Likely spam: +91 98765 43210", "Identified as spam by 2,345 people"))
        for (labels in listOf(listOf("Block"), listOf("Block number"), listOf("Block & report spam"), listOf("Block", "Call back")))
            assertEquals("$labels", RelayKind.BUNDLE, decide(spam, labels).kind)
        val missed = run(Msg.app("com.truecaller", "Truecaller", "Missed call", "Ravi Kumar, +91 98765 43210"))
        assertEquals(RelayKind.BUNDLE, decide(missed, listOf("Call back", "Block"), cat = "missed_call").kind)
    }

    @Test fun r3_socialAccept_moves() {
        val linkedin = run(Msg.app("com.linkedin.android", "LinkedIn", "Priya Sharma", "Priya Sharma wants to connect with you"))
        assertEquals(RelayKind.BUNDLE, decide(linkedin, listOf("Accept", "Ignore")).kind)
        val insta = run(Msg.app("com.instagram.android", "Instagram", "Instagram", "asha.k requested to follow you"))
        assertEquals(RelayKind.BUNDLE, decide(insta, listOf("Accept")).kind)
    }

    /** Control: on fraud or suspicious, UPI-request and AutoPay-type items, Pay / Block / Accept still keep the original. */
    @Test fun r3_control_paymentSafetyItems_payBlockAccept_stillStay() {
        val upi = run(Msg.app("com.google.android.apps.nbu.paisa.user", "Google Pay", "Ravi", "Ravi has requested Rs 500 from you"))
        assertEquals(EventType.UPI_REQUEST, upi.event?.type)
        for (labels in listOf(listOf("Pay"), listOf("Accept"), listOf("Pay", "Decline")))
            assertEquals("UPI request $labels", "2.2c_action", decide(upi, labels).clause)
        val autopay = run(Msg.app(hdfc, "HDFC Bank", "HDFC Bank", "Autopay of Rs 649 for Netflix will be debited on 20 Oct"))
        assertEquals(EventType.AUTOPAY, autopay.event?.type)
        for (labels in listOf(listOf("Pay"), listOf("Accept"), listOf("Block")))
            assertEquals("autopay $labels", "2.2c_action", decide(autopay, labels).clause)
        val mandate = run(Msg.app("com.phonepe.app", "PhonePe", "PhonePe", "UPI mandate request from Netflix for Rs 649 every month"))
        assertEquals("mandate", "2.2c_action", decide(mandate, listOf("Accept")).clause)
        val fraud = run(Msg.app(hdfc, "HDFC Bank", "HDFC Bank", "Suspicious transaction of Rs 9,999 on your card XX1234"))
        for (labels in listOf(listOf("Block"), listOf("Pay"), listOf("Accept")))
            assertEquals("fraud $labels", "2.2c_action", decide(fraud, labels).clause)
    }

    /** Control: every other §2.2(c) keep is unchanged. */
    @Test fun r3_control_otherSafetyActions_unchanged() {
        val debit = run(Msg.app(hdfc, "HDFC Bank", "HDFC Bank", "Rs 500 spent on HDFC Bank Credit Card XX1234 at AMAZON"))
        for (label in listOf("Block card", "Block my card", "Freeze card", "Lock card", "Block"))
            assertEquals("$label on a bank's card spend", "2.2c_action", decide(debit, listOf(label)).clause)
        val footerSpend = run(Msg.app(hdfc, "HDFC Bank", "HDFC Bank", "Rs 500 spent on HDFC Bank Credit Card XX1234 at AMAZON. Not you? Call 1800 258 6161"))
        assertEquals("a bank's plain 'Block' on its card spend is block card (§2.2(c))", "2.2c_action", decide(footerSpend, listOf("Block")).clause)
        assertEquals("unreadable label on a money item", "2.2c_action", decide(debit, listOf("विवरण देखें")).clause)
        val login = run(Msg.app("com.azure.authenticator", "Authenticator", "Approve sign-in?", "contoso.test"))
        assertEquals("2.2c_action", decide(login, listOf("Approve", "Deny")).clause)
        assertEquals("2.2c_action", decide(login, listOf("Yes, it’s me")).clause)
        val failed = run(Msg.app("com.phonepe.app", "PhonePe", "Payment failed", "Your payment of Rs 999 to Amazon failed."))
        assertEquals("failed payment: any non-convenience action (unchanged)", "2.2c_action", decide(failed, listOf("Retry")).clause)
        val reminder = run(Msg.app("com.google.android.keep", "Keep", "Reminder", "Call the plumber"))
        assertEquals("2.2c_action", decide(reminder, listOf("Snooze", "Done"), cat = "reminder").clause)
        assertEquals("2.2d_alarm", decide(reminder, listOf("Dismiss"), cat = "alarm").clause)
    }

    // ---------------------------------------------------------------- ruling (4): failed payments alert (unchanged)

    @Test fun r4_control_failedBillAndCardPayments_alert() {
        listOf(
            Triple(hdfc, "HDFC Bank", "Payment of Rs 1,999 on your HDFC card at NETFLIX failed due to insufficient balance."),
            Triple("net.one97.paytm", "Paytm", "Your payment of Rs 640 for the water bill failed. Any amount debited will be refunded."),
        ).forEach { (pkg, title, text) ->
            val n = run(Msg.app(pkg, title, title, text))
            assertEquals(text, EventType.PAYMENT_FAILED, n.event?.type)
            assertEquals(text, RelayKind.ALERT, decide(n).kind)
        }
    }
}
