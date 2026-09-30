package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.PrivacyPresentationPolicy.mask
import com.riyo.app.domain.engine.SpaceThreads
import com.riyo.app.domain.engine.ThreadSummary
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Collapsed UI models (thread cards, list rows, Space threads) never carry message text, codes,
 * amounts, links, email/UPI addresses or full phone numbers. Synthetic values only.
 */
class PrivacyPresentationTest {
    private val phone = "+91 90000 12345"
    private val body = "zq-private-body see https://example.test/x code 482913 amount Rs 7,450.00"
    private val forbidden = listOf("zq-private-body", "https://", "example.test/x", "asha.k@", "482913", "7,450", "90000 12345", "9000012345")

    private fun assertSafe(strings: List<String>) = strings.forEach { s ->
        forbidden.forEach { f -> assertFalse("\"$s\" exposes \"$f\"", s.contains(f)) }
    }

    private fun dm(from: String = phone, text: String = body) = note(level = PriorityLevel.IMPORTANT, space = Category.PERSONAL,
        title = from, text = text, sender = from, app = "WhatsApp Business", pkg = "com.whatsapp.w4b")

    // ------------------------------------------------------------ the policy

    @Test fun phoneNumbersKeepOnlyCountryCodeAndLastDigits() {
        assertEquals("+91 ••••• ••345", mask(phone))
        assertEquals("+91 ••••• ••345", mask("+919000012345"))
        assertEquals("••••• ••345", mask("09000012345"))
    }

    @Test fun linksEmailsUpiAndCodesAreMasked() {
        assertEquals("link", mask("https://example.test/abc?x=1"))
        assertEquals("a•••@example.test", mask("asha.k@example.test"))
        assertEquals("•••@okaxis", mask("asha99@okaxis"))
        assertEquals("Code ••••", mask("Code 482913"))
    }

    @Test fun contactNamesStayReadable() {
        assertEquals("Amma", mask("Amma"))
        assertEquals("Sales Team", mask("Sales Team"))
    }

    @Test fun identityOfANumberIsMaskedAndOfMoneyIsTheApp() {
        assertEquals("+91 ••••• ••345", PrivacyPresentationPolicy.identity(dm()))
        val bank = note(sender = "AX-BANK", title = "AX-BANK", text = body, app = "Messages", event = Fixtures.event(EventType.DEBIT, amount = 7450.0))
        assertEquals("Messages", PrivacyPresentationPolicy.identity(bank))
        val otp = note(sender = "AX-BANK", title = "AX-BANK", text = "482913 is your code", app = "Messages", event = Fixtures.event(EventType.OTP))
        assertEquals("Messages", PrivacyPresentationPolicy.identity(otp))
    }

    // ------------------------------------------------------------ collapsed models

    @Test fun threadSummaryCarriesNoContentOrNumber() {
        val items = (1..3).map { dm() }
        val plan = AttentionPlanner.planWithGuard(items, now, zone)
        val s = ThreadSummary.of(plan.attentionThread(plan.all.single()), now, { "t" })
        assertSafe(listOf(s.title, s.appName, s.countLine.orEmpty(), s.timeLine, s.levelLabel, s.why))
        assertEquals("+91 ••••• ••345", s.title)
        assertEquals("3 new messages", s.countLine)
    }

    @Test fun listRowsCarryNoTitleOrText() {
        val rows: List<RiyoNotification> = listOf(
            dm(),
            note(title = "Order $body", text = body, app = "Shop", event = Fixtures.event(EventType.DELIVERY)),
            note(title = "AX-BANK", sender = "AX-BANK", text = "Rs 7,450.00 debited $body", app = "Messages", event = Fixtures.event(EventType.DEBIT, amount = 7450.0)),
            note(title = "AX-BANK", sender = "AX-BANK", text = "482913 is your code", app = "Messages", event = Fixtures.event(EventType.OTP)),
            note(title = "Subject $body", text = body, app = "Mail", sender = "asha.k@example.test"),
        )
        rows.forEach { assertSafe(PrivacyPresentationPolicy.row(it).strings) }
        assertEquals("One-time code", PrivacyPresentationPolicy.row(rows[3]).kind)
    }

    @Test fun spaceThreadsCarryNoContentOrNumber() {
        val items = (1..3).map { dm() } + note(title = "Order $body", text = body, app = "Shop", event = Fixtures.event(EventType.DELIVERY))
        SpaceThreads.group(items, emptySet(), EventThreads.link(items)).forEach { t ->
            assertSafe(listOf(t.title, t.appName, t.description))
        }
    }

    @Test fun reasonLinesMaskCounterparties() {
        val line = PrivacyPresentationPolicy.reason("Money requested by asha99@okaxis · Direct message from $phone")
        assertSafe(listOf(line))
        assertTrue(line.contains("•••@okaxis"))
    }
}
