package com.riyo.app.domain.mio

import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.Msg
import com.riyo.app.domain.mio.MioTestKit.SMS
import com.riyo.app.domain.mio.MioTestKit.phonepe
import com.riyo.app.domain.mio.MioTestKit.sms
import com.riyo.app.domain.model.EventType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MIO M-A (owner Q10 A, 2026-10-23): person-to-person chats are not money evidence. The class is decided from the source
 * (app, category, conversation flag, sender), never from the words alone. Synthetic content only.
 */
class PersonChatMoneyTest {
    private val moneyTypes = setOf(EventType.DEBIT, EventType.CREDIT, EventType.REFUND, EventType.UPI_REQUEST, EventType.BILL_DUE, EventType.CARD_DUE,
        EventType.EMI_DUE, EventType.AUTOPAY, EventType.PAYMENT_FAILED, EventType.STATEMENT)

    private fun isMoneyEvent(t: EventType?) = t in moneyTypes

    // ---------------------------------------------------------------- the defect

    @Test fun iReceivedFiveHundredFromRaviIsNotAFinancialEvent() {
        val chat = Msg.run(Msg.whatsapp("Ravi", "I received Rs 500 from Ravi."))
        assertFalse(isMoneyEvent(chat.event?.type))
        assertEquals(MoneySourceClass.CONVERSATIONAL, MoneySources.classify(SourceEvidence(chat.packageName, chat.title, chat.sender, chat.isGroupConversation, "msg")))
        assertTrue(MioEvidenceGate.resolveRows(listOf(chat)).events.isEmpty())
    }

    @Test fun aLegacyRowThatAlreadyCarriesAChatMoneyEventIsRefusedByTheGate() {
        // Rows stored before this change may hold a CREDIT event made from a chat. The gate still refuses to count it.
        val legacy = Fixtures.note(
            space = com.riyo.app.domain.model.Category.PERSONAL, pkg = "com.whatsapp", title = "Ravi", text = "I received Rs 500 from Ravi.",
            event = Fixtures.event(EventType.CREDIT, amount = 500.0, counterparty = "Ravi"),
        )
        val c = FinancialCandidates.from(legacy)
        assertNotNull(c)
        assertEquals(InsufficientReason.NOT_MONEY_EVIDENCE, MioEvidenceGate.validate(c!!))
        val r = MioEvidenceGate.resolveRows(listOf(legacy))
        assertTrue(r.events.isEmpty())
        // Restated at equal strength in the Mio MB-1 engine build (owner's typed "Mio MB-1 pins" line, 27 Nov 2026): a chat is now set
        // aside before any word is read (signed M3 DM-3), exactly as drafted in section 4 (P-2) of PHASE0_PLAN_MIO_MB1.md.
        assertEquals("a chat is set aside before any word is read (signed M3 DM-3), so it is not even counted", 0, r.notCounted)
    }

    @Test fun groupChatsAndOtherMessengersAreConversational() {
        assertFalse(isMoneyEvent(Msg.run(Msg.group("Flat 4B", "Paid Rs 5,000 to the landlord for rent", from = "Ravi")).event?.type))
        listOf("org.telegram.messenger", "com.facebook.orca", "org.thoughtcrime.securesms", "com.whatsapp.w4b").forEach { pkg ->
            val n = Msg.run(Msg.app(pkg, "Chat", "Amma", "Rs 2,000 credited to your account XX1234"))
            assertFalse(pkg, isMoneyEvent(n.event?.type))
        }
    }

    @Test fun aSmsFromAContactIsConversationalButTheSameWordsFromABankAreNot() {
        val words = "Rs 500 credited to A/c XX1234 from RAVI KUMAR"
        assertFalse(isMoneyEvent(sms("Ravi", words).event?.type))
        assertFalse(isMoneyEvent(sms("Amma", "I received Rs 500 from you").event?.type))
        assertEquals(EventType.CREDIT, sms("AX-HDFCBK", words).event?.type)
        assertEquals(EventType.CREDIT, sms("HDFC Bank", words).event?.type)
    }

    @Test fun theSourceDecidesNotTheWords() {
        // The same text from a chat and from a bank sender: only the source differs, and so does the outcome.
        val text = "Rs 2,500 debited from A/c XX1234 to Swiggy"
        assertEquals(EventType.DEBIT, sms("VM-HDFCBK", text).event?.type)
        assertFalse(isMoneyEvent(Msg.run(Msg.whatsapp("VM-HDFCBK", text)).event?.type))
        // A chat that names a bank in its title is still a chat.
        assertFalse(isMoneyEvent(Msg.run(Msg.whatsapp("HDFC Bank", text)).event?.type))
    }

    // ---------------------------------------------------------------- what must keep working

    @Test fun financialSystemBankAndBillerNotificationsStillBecomeEvents() {
        assertEquals(EventType.CREDIT, phonepe("Payment received", "₹1,200 received from Vikram S via UPI.").event?.type)
        assertEquals(EventType.DEBIT, Msg.run(Msg.app("com.snapwork.hdfc", "HDFC Bank", "HDFC Bank", "₹2,500 spent on your card XX1234 at Swiggy")).event?.type)
        assertEquals(EventType.BILL_DUE, sms("JD-BESCOM", "Your electricity bill of Rs 1,200 is due on 5 Nov").event?.type)
        assertEquals(EventType.CARD_DUE, sms("AX-HDFCBK", "Total amount due Rs 15,000 on card XX1234, pay by 25 Oct").event?.type)
        assertEquals(EventType.PAYMENT_FAILED, sms("AX-ICICIB", "Your payment of Rs 1,200 has failed.").event?.type)
    }

    @Test fun anAppPaymentNotificationFromAMerchantStillCounts() {
        val n = Msg.run(Msg.app("in.swiggy.android", "Swiggy", "Payment successful", "Rs 450 paid for your order via UPI"))
        assertEquals(MoneySourceClass.BILL_PAYMENT, MoneySources.classify(SourceEvidence(n.packageName, n.title, n.sender)))
        assertEquals(EventType.DEBIT, n.event?.type)
    }

    @Test fun sourceClassesFromTheSourceAlone() {
        fun cls(pkg: String, title: String, sender: String? = null, group: Boolean = false, cat: String? = null) =
            MoneySources.classify(SourceEvidence(pkg, title, sender, group, cat))
        assertEquals(MoneySourceClass.CONVERSATIONAL, cls("com.whatsapp", "Ravi", "Ravi", cat = "msg"))
        assertEquals(MoneySourceClass.CONVERSATIONAL, cls("com.example.unknownchat", "Ravi", "Ravi", cat = "msg"))
        assertEquals(MoneySourceClass.CONVERSATIONAL, cls("com.example.app", "Team", "Ravi", group = true))
        assertEquals(MoneySourceClass.CONVERSATIONAL, cls(SMS, "Ravi"))
        assertEquals(MoneySourceClass.BANK_CARD, cls(SMS, "AX-HDFCBK"))
        assertEquals(MoneySourceClass.BANK_CARD, cls(SMS, "HDFC Bank"))
        assertEquals(MoneySourceClass.BILL_PAYMENT, cls(SMS, "JD-BESCOM"))
        assertEquals(MoneySourceClass.BILL_PAYMENT, cls("com.google.android.gm", "Airtel"))
        assertEquals(MoneySourceClass.BANK_CARD, cls("com.google.android.gm", "ICICI Bank"))
        assertEquals(MoneySourceClass.CONVERSATIONAL, cls("com.google.android.gm", "Ravi Kumar"))
        assertEquals(MoneySourceClass.FINANCIAL_SYSTEM, cls("com.phonepe.app", "PhonePe"))
        assertEquals(MoneySourceClass.BANK_CARD, cls("com.snapwork.hdfc", "HDFC Bank"))
    }
}
