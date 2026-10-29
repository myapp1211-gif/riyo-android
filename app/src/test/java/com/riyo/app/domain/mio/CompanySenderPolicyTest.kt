package com.riyo.app.domain.mio

import com.riyo.app.domain.Msg
import com.riyo.app.domain.mio.MioTestKit.sms
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Phase 2C probes on 89fb7a3: a real EMI or bill-due notice from a company-style or unlisted business sender must not be dropped.
 * Person-shaped senders with the same words, chats and promotions stay out. Debits and credits never take the due road.
 */
class CompanySenderPolicyTest {
    private fun cls(n: RiyoNotification) = MoneySources.classify(SourceEvidence(n.packageName, n.title, n.sender, n.isGroupConversation, null, n.text))

    @Test fun companyStyleNamesWithADueNoticeAreKeptAsBillPayments() {
        val bajaj = sms("Bajaj Finserv", "Your EMI of Rs 4,500 is due on 5 Nov. Pay now to avoid charges")
        assertEquals(EventType.EMI_DUE, bajaj.event?.type); assertEquals(MoneySourceClass.BILL_PAYMENT, cls(bajaj))
        val kissht = sms("Kissht", "Your loan EMI Rs 2,100 is due tomorrow")
        assertEquals(EventType.EMI_DUE, kissht.event?.type); assertEquals(MoneySourceClass.BILL_PAYMENT, cls(kissht))
        assertEquals(MoneySources.SourceTrust.UNRECOGNISED, MoneySources.trustOf(SourceEvidence(kissht.packageName, kissht.title, kissht.sender, false, null, kissht.text)))
    }

    @Test fun theControlsKeepWorking() {
        val tata = sms("Tata Capital", "Your EMI of Rs 3,200 is due on 5 Nov")
        assertEquals(EventType.EMI_DUE, tata.event?.type); assertEquals(MoneySourceClass.BILL_PAYMENT, cls(tata))
        val ax = sms("AX-BAJAJF", "Your EMI of Rs 4,500 is due on 5 Nov")
        assertEquals(EventType.EMI_DUE, ax.event?.type); assertEquals(MoneySourceClass.BILL_PAYMENT, cls(ax))
        val card = sms("HDFC Card", "Your credit card bill of Rs 15,000 is due on 25 Oct. Minimum due Rs 750")
        assertEquals(EventType.CARD_DUE, card.event?.type); assertEquals(MoneySourceClass.BANK_CARD, cls(card))
        val airtel = sms("Airtel Payments Bank", "Rs 299 debited from your account for mobile recharge")
        assertEquals(EventType.DEBIT, airtel.event?.type); assertEquals(MoneySourceClass.BANK_CARD, cls(airtel))
        assertEquals(MoneySources.SourceTrust.RECOGNISED, MoneySources.trustOf(SourceEvidence(card.packageName, card.title, card.sender, false, null, card.text)))
    }

    @Test fun anUnlistedPersonNameWithDueWordingIsKeptAsAnUnrecognisedBillPaymentInferredAtMostMedium() {
        // Documented limit (Phase 2C note 2): the person list is short, so an UNLISTED person's name with an EMI or bill notice is kept
        // (dropping a due would hide an obligation), but it is never presented as a confirmed biller: UNRECOGNISED, INFERRED, at most MEDIUM.
        val n = sms("Zubin", "Your EMI of Rs 2,000 is due on 5 Nov")
        assertEquals(EventType.EMI_DUE, n.event?.type)
        assertEquals(MoneySourceClass.BILL_PAYMENT, cls(n))
        val trust = MoneySources.trustOf(SourceEvidence(n.packageName, n.title, n.sender, false, null, n.text))
        assertEquals(MoneySources.SourceTrust.UNRECOGNISED, trust)
        assertEquals(com.riyo.app.evidence.Provenance.INFERRED, trust.provenance)
        assertEquals(com.riyo.app.evidence.Confidence.MEDIUM, trust.maxConfidence)
        // A listed person name stays out; a debit or credit from the unlisted name never takes this road.
        assertFalse(cls(sms("Ravi", "Your EMI of Rs 2,000 is due on 5 Nov")).countsAsMoneyEvidence)
        assertFalse(cls(sms("Zubin", "Rs 2,000 credited to your account")).countsAsMoneyEvidence)
    }

    @Test fun aMinimumDueIsLabelledAsAMinimumInTheModelButNothingDownstreamReadsItYet() {
        // Phase 2C note 1: TextSignals.amountIsMinimum is produced and pinned here. No screen or event field reads it yet (documented in the report).
        val only = com.riyo.app.domain.engine.TextSignals.extract("HDFC Bank", "Minimum due Rs 750 by 25 Oct")
        assertEquals(true, only.amountIsMinimum); assertEquals(750.0, only.amountValue!!, 0.0)
        assertEquals(false, com.riyo.app.domain.engine.TextSignals.extract("HDFC Bank", "Total due Rs 15,000, minimum due Rs 750").amountIsMinimum)
    }

    @Test fun moreCompanyNamesAreFinancialWithStrongWording() {
        listOf("HDFC Life" to "Your premium of Rs 12,000 is due on 5 Nov", "Axis Bank Credit Card" to "Your card bill of Rs 8,000 is due on 5 Nov",
            "Jio Payments" to "Rs 399 debited for your recharge. Transaction successful", "Muthoot Housing Finance" to "Your EMI Rs 9,000 is due on 7 Nov",
            "Zerodha Securities" to "Rs 5,000 credited to your account. Transaction successful").forEach { (sender, text) ->
            val n = sms(sender, text)
            assertEquals("$sender: $text", true, cls(n).countsAsMoneyEvidence)
        }
    }

    @Test fun personShapedSendersWithTheSameWordsStayAmbiguousOrConversational() {
        listOf("Ravi" to "EMI due Rs 4500", "Ravi Kumar" to "Your EMI of Rs 4,500 is due on 5 Nov", "Mom" to "Your bill of Rs 800 is due on 5 Nov",
            "Ravi" to "Payment of Rs 500 credited to your account").forEach { (sender, text) ->
            val n = sms(sender, text)
            assertFalse("$sender: $text", cls(n).countsAsMoneyEvidence)
            assertFalse("$sender: $text", n.event?.type in setOf(EventType.EMI_DUE, EventType.BILL_DUE, EventType.CARD_DUE, EventType.DEBIT, EventType.CREDIT))
        }
        assertEquals(MoneySourceClass.AMBIGUOUS, cls(sms("Ravi", "EMI due Rs 4500")))
    }

    @Test fun promotionsWithAPriceAndChatsAreNeverFinancial() {
        val promo = sms("Bajaj Finserv", "Flat Rs 500 off on your next loan! Shop now, limited time offer")
        assertFalse(cls(promo).countsAsMoneyEvidence); assertFalse(promo.event?.type in setOf(EventType.EMI_DUE, EventType.BILL_DUE))
        val chat = Msg.run(Msg.whatsapp("Bajaj Finserv", "Your EMI of Rs 4,500 is due on 5 Nov"))
        assertEquals(MoneySourceClass.CONVERSATIONAL, MoneySources.classify(SourceEvidence(chat.packageName, chat.title, chat.sender, false, "msg", chat.text)))
        assertFalse(chat.event?.type in setOf(EventType.EMI_DUE, EventType.BILL_DUE))
    }

    @Test fun theDueRoadIsNotExtendedToDebitsAndCreditsFromAnUnlistedNameSender() {
        // "Kissht" with a debit or credit wording and no company word is not kept: only an obligation is.
        assertFalse(cls(sms("Kissht", "Rs 2,100 debited from your account")).countsAsMoneyEvidence)
        assertFalse(cls(sms("Kissht", "Rs 2,100 credited to your account")).countsAsMoneyEvidence)
    }
}
