package com.riyo.app.domain.mio

import com.riyo.app.domain.Msg
import com.riyo.app.domain.mio.MioTestKit.SMS
import com.riyo.app.domain.mio.MioTestKit.sms
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * OWNER-MIO-PHASE2-PROMPT-1023, item 3: SMS/mail-style senders are classified financial / conversational / ambiguous from the
 * source (app, sender or header, structure) PLUS strong financial wording. A rupee amount alone and message text alone never decide.
 */
class SenderPolicyTest {
    private val gmail = "com.google.android.gm"
    private val money = setOf(EventType.DEBIT, EventType.CREDIT, EventType.REFUND, EventType.UPI_REQUEST, EventType.BILL_DUE, EventType.CARD_DUE,
        EventType.EMI_DUE, EventType.AUTOPAY, EventType.PAYMENT_FAILED, EventType.STATEMENT)

    private fun cls(n: RiyoNotification, cat: String? = null) =
        MoneySources.classify(SourceEvidence(n.packageName, n.title, n.sender, n.isGroupConversation, cat, n.text))
    private fun isMoney(n: RiyoNotification) = n.event?.type in money

    @Test fun aKnownBankSenderIsFinancial() {
        val n = sms("AX-HDFCBK", "Rs 500 debited from A/c XX1234 to Swiggy")
        assertEquals(MoneySourceClass.BANK_CARD, cls(n)); assertEquals(EventType.DEBIT, n.event?.type)
    }

    @Test fun aKnownBillerSenderIsFinancial() {
        val n = sms("JD-BESCOM", "Your electricity bill of Rs 1,200 is due on 5 Nov")
        assertEquals(MoneySourceClass.BILL_PAYMENT, cls(n)); assertEquals(EventType.BILL_DUE, n.event?.type)
    }

    @Test fun anUnknownButStronglyFinancialBusinessSenderIsFinancial() {
        val n = sms("VK-ZPAYLT", "Rs 1,500 debited from your wallet. Transaction successful.")
        assertEquals(MoneySourceClass.BILL_PAYMENT, cls(n)); assertEquals(EventType.DEBIT, n.event?.type)
        val mail = Msg.run(Msg.app(gmail, "Gmail", "Acme Utilities Ltd", "Your bill of Rs 800 is due on 5 Nov"))
        assertEquals(MoneySourceClass.BILL_PAYMENT, cls(mail)); assertEquals(EventType.BILL_DUE, mail.event?.type)
    }

    @Test fun aBusinessSenderWithAPromotionalPriceIsAmbiguousNotMoney() {
        val promo = sms("VM-SHOPZZ", "Flat Rs 500 off on your next order! Shop now")
        assertEquals(MoneySourceClass.AMBIGUOUS, cls(promo)); assertFalse(isMoney(promo))
        val mail = Msg.run(Msg.app(gmail, "Gmail", "Acme Utilities Ltd", "Big sale, Rs 800 off today only"))
        assertEquals(MoneySourceClass.AMBIGUOUS, cls(mail)); assertFalse(isMoney(mail))
    }

    @Test fun aRupeeAmountAloneNeverMakesAnythingFinancial() {
        val header = sms("AX-STORES", "Your new phone costs Rs 15,999")
        assertEquals(MoneySourceClass.AMBIGUOUS, cls(header)); assertFalse(isMoney(header))
        assertEquals(MoneySourceClass.AMBIGUOUS, cls(sms("VM-ABCDEF", "Rs 500")))
        assertEquals(MoneySourceClass.CONVERSATIONAL, cls(sms("Ravi", "it was Rs 500")))
    }

    @Test fun ordinaryChatsWithAmountsAreConversational() {
        listOf("I received Rs 500 from Ravi.", "Send me Rs 500", "The product costs Rs 500", "Flat Rs 500 off, shop now").forEach { text ->
            val n = Msg.run(Msg.whatsapp("Ravi", text))
            assertEquals(text, MoneySourceClass.CONVERSATIONAL, cls(n, "msg")); assertFalse(text, isMoney(n))
        }
        // A chat that names a bank is still a chat.
        val bank = Msg.run(Msg.whatsapp("Ravi", "my HDFC account got Rs 500 credited, thanks"))
        assertEquals(MoneySourceClass.CONVERSATIONAL, cls(bank, "msg")); assertFalse(isMoney(bank))
    }

    @Test fun anUnknownPersonLikeSenderWithStrongWordsIsAmbiguousNotFinancial() {
        val n = sms("Ravi", "Payment of Rs 500 credited to your account")
        assertEquals(MoneySourceClass.AMBIGUOUS, cls(n)); assertFalse(isMoney(n))
        assertFalse(MioEvidenceGate.resolveRows(listOf(n)).events.isNotEmpty())
        // The gate names it: kept as an observation, never counted.
        val c = FinancialCandidates.from(n)
        if (c != null) assertEquals(InsufficientReason.AMBIGUOUS_SOURCE, MioEvidenceGate.validate(c))
    }

    @Test fun chatAppsStayConversationalWhateverTheHeaderLooksLike() {
        val n = Msg.run(Msg.whatsapp("AX-HDFCBK", "Rs 500 debited from A/c XX1234 to Swiggy. Transaction successful"))
        assertEquals(MoneySourceClass.CONVERSATIONAL, cls(n, "msg")); assertFalse(isMoney(n))
        assertTrue(SMS.isNotEmpty())
    }
}
