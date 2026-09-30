package com.riyo.app.domain

import com.riyo.app.domain.engine.DateReader
import com.riyo.app.domain.engine.Money
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.RuleBasedEventExtractor
import com.riyo.app.domain.engine.ScoringContext
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.SuggestedAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Banking intelligence and Notification → Event, on synthetic Indian-style alerts. */
class FinancialEventTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = ZonedDateTime.of(2026, 9, 30, 10, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val processor = NotificationProcessor(extractor = RuleBasedEventExtractor(zone))

    private fun sms(sender: String, text: String) = processor.process(
        RawNotification("k", "com.google.android.apps.messaging", "Messages", sender, text, postedAt = now),
        ScoringContext(hourOfDay = 10),
    )

    private fun app(pkg: String, name: String, title: String, text: String) = processor.process(
        RawNotification("k", pkg, name, title, text, postedAt = now), ScoringContext(hourOfDay = 10),
    )

    private fun dateOf(ms: Long?): LocalDate? = ms?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }

    @Test fun bankSmsSenderCodesAreRecognised() {
        // Found while testing the NOW flood guard: "\bicici\b" does not match the sender "AX-ICICIB",
        // so a failed payment with no other bank word was filed as a personal message.
        val failed = sms("AX-ICICIB", "Your payment of Rs 1,200 has failed.")
        assertEquals(Category.FINANCE, failed.classification.category)
        assertEquals(EventType.PAYMENT_FAILED, failed.event?.type)
        assertEquals(Category.FINANCE, sms("VM-HDFCBK", "Rs 800 spent on your card at FAKE CAFE").classification.category)
        assertEquals(Category.FINANCE, sms("JD-KOTAKB", "Rs 2,000 credited to your account").classification.category)
        // Ordinary words that merely contain the letters are not banks.
        assertEquals(Category.PERSONAL, sms("Ravi", "see you at the sbiinbox cafe").classification.category)
    }

    @Test fun debitIsDetectedWithAmountAccountAndPayee() {
        val r = sms("AX-SBIINB", "Rs.45,000.00 debited from A/c XX4521 to VPA shop@okaxis on 30-Sep. Not you? Call 1800-11-2211")
        val e = r.event!!
        assertEquals(Category.FINANCE, r.classification.category)
        assertEquals(EventType.DEBIT, e.type)
        assertEquals(45000.0, e.amount)
        assertTrue(e.title, e.title.contains("XX4521"))
        assertEquals("shop@okaxis", e.counterparty)
        assertEquals(SuggestedAction.VERIFY, e.action)
        assertEquals(PriorityLevel.CRITICAL, r.priority.level)
    }

    @Test fun notYouBoilerplateIsNotASecurityAlert() {
        val r = sms("AX-HDFCBK", "Rs 250 debited from A/c XX1111 at CAFE. Not you? Report at 1800")
        assertEquals(EventType.DEBIT, r.event!!.type)
        assertTrue(r.priority.reasons.none { it.contains("security", ignoreCase = true) })
    }

    @Test fun creditIsDetected() {
        val e = app("com.phonepe.app", "PhonePe", "Payment received", "₹45,000 received from Vikram S via UPI.").event!!
        assertEquals(EventType.CREDIT, e.type)
        assertEquals("Vikram S", e.counterparty)
    }

    @Test fun cardDueTomorrowHasDueDateAndPayAction() {
        val r = app("com.snapwork.hdfc", "HDFC Bank", "HDFC Bank", "Your credit card payment of ₹12,480 is due tomorrow.")
        val e = r.event!!
        assertEquals(EventType.CARD_DUE, e.type)
        assertEquals(SuggestedAction.PAY, e.action)
        assertEquals(LocalDate.of(2026, 10, 1), dateOf(e.dueAt))
        assertTrue(r.priority.level.needsAttention)
    }

    @Test fun electricityBillExampleFromTheBrief() {
        val e = sms("AD-PWRBIL", "Electricity bill ₹4,820 due October 3.").event!!
        assertEquals(EventType.BILL_DUE, e.type)
        assertEquals("Electricity bill", e.title)
        assertEquals(4820.0, e.amount)
        assertEquals(LocalDate.of(2026, 10, 3), dateOf(e.dueAt))
        assertEquals(SuggestedAction.PAY, e.action)
    }

    @Test fun upiCollectRequestIsFlaggedForReview() {
        val r = app("com.phonepe.app", "PhonePe", "Payment request", "Rohit Sharma has requested ₹45,000. Approve only if you know them.")
        assertEquals(EventType.UPI_REQUEST, r.event!!.type)
        assertEquals("Rohit Sharma", r.event!!.counterparty)
        assertTrue(r.priority.level.needsAttention)
    }

    @Test fun emiReminderWithNumericDate() {
        val e = sms("VM-KOTAKB", "EMI of Rs 18,450 for loan A/c XX8812 is due on 05/10/2026.").event!!
        assertEquals(EventType.EMI_DUE, e.type)
        assertEquals(LocalDate.of(2026, 10, 5), dateOf(e.dueAt))
    }

    @Test fun suspiciousTransactionOutranksEverything() {
        val r = sms("AX-ICICIB", "Suspicious transaction of Rs 9,999 attempted on card XX2233. If not done by you, block now.")
        assertEquals(EventType.SUSPICIOUS, r.event!!.type)
        assertEquals(PriorityLevel.CRITICAL, r.priority.level)
    }

    @Test fun otpIsRecognisedButKeptOutOfAttention() {
        val r = sms("VM-HDFCBK", "123456 is your OTP for transaction of Rs 2,300. Valid for 5 mins. Do not share.")
        assertEquals(EventType.OTP, r.event!!.type)
        assertTrue(!r.priority.level.needsAttention)
    }

    @Test fun statementAndFailedPayment() {
        assertEquals(EventType.STATEMENT, app("com.csam.icici.bank.imobile", "iMobile", "ICICI Bank", "Your monthly statement is available.").event!!.type)
        assertEquals(EventType.PAYMENT_FAILED, sms("AX-AXISBK", "Your UPI transaction of Rs 500 to Ravi has failed.").event!!.type)
    }

    @Test fun autopayMandate() {
        assertEquals(EventType.AUTOPAY, sms("AX-HDFCBK", "Rs 649 will be debited on 02-Oct for Netflix e-mandate.").event!!.type)
    }

    @Test fun promotionsWithRupeesAreNotEvents() {
        assertEquals(null, app("com.flipkart.android", "Flipkart", "Big sale", "Flat ₹500 cashback on your next order. Hurry!").event)
    }

    @Test fun moneyAndDatesFormatIndianStyle() {
        assertEquals("₹1,20,000", Money.format(120000.0))
        assertEquals("₹4,820", Money.format(4820.0))
        assertEquals("₹12.50", Money.format(12.5))
        val dec = ZonedDateTime.of(2026, 12, 28, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
        // "5 Jan" seen in late December means next January.
        assertEquals(LocalDate.of(2027, 1, 5), dateOf(DateReader.find("Pay by 5 Jan", dec, zone)))
    }
}
