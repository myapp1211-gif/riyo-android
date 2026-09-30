package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.DAY
import com.riyo.app.domain.Fixtures.HOUR
import com.riyo.app.domain.Fixtures.event
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.DigestGenerator
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Digest = what happened while you weren't looking, by Space, without repeating Attention. */
class DigestSectionsTest {
    private val gen = DigestGenerator()
    private fun build(vararg items: com.riyo.app.domain.model.RiyoNotification, windowStart: Long = now - DAY) =
        gen.build(items.toList(), windowStart, now, zone)

    private val debit = note(event = event(EventType.DEBIT, amount = 12_500.0), state = AttentionState.HANDLED, minutesAgo = 120)
    private val refund = note(event = event(EventType.REFUND, amount = 1_299.0), level = PriorityLevel.NORMAL, minutesAgo = 100)
    // Handled: an open meeting change would be on Home and is deliberately not repeated here.
    private val meeting = note(space = Category.WORK, event = event(EventType.MEETING_CHANGE), state = AttentionState.HANDLED, minutesAgo = 20 * 60)
    private val flight = note(space = Category.TRAVEL_DELIVERY, event = event(EventType.TRAVEL_CHANGE, counterparty = "IndiGo"),
        state = AttentionState.HANDLED, minutesAgo = 300)
    private val parcel = note(space = Category.SHOPPING, event = event(EventType.DELIVERY, title = "Delivered", counterparty = "Amazon"),
        level = PriorityLevel.NORMAL, minutesAgo = 200)

    @Test fun whatHappenedIsGroupedBySpaceInEvents() {
        val d = build(debit, refund, meeting, flight, parcel)
        assertEquals(listOf(Category.FINANCE, Category.WORK, Category.SHOPPING, Category.TRAVEL_DELIVERY), d.sections.map { it.space })
        val money = d.sections.first { it.space == Category.FINANCE }.lines.map { it.sentence }
        assertEquals(listOf("₹12,500 debited", "₹1,299 refund"), money)
        assertEquals("Meeting changed", d.sections.first { it.space == Category.WORK }.lines.single().sentence)
        assertEquals("Travel plan changed (IndiGo)", d.sections.first { it.space == Category.TRAVEL_DELIVERY }.lines.single().sentence)
        assertEquals("Amazon: delivered", d.sections.first { it.space == Category.SHOPPING }.lines.single().sentence)
        assertEquals("Nothing urgent requires your attention.", d.closing)
    }

    @Test fun handledItemsAreMarked() {
        val d = build(debit, refund)
        val lines = d.sections.single().lines
        assertTrue(lines.first { it.sentence.contains("12,500") }.handled)
        assertFalse(lines.first { it.sentence.contains("1,299") }.handled)
    }

    @Test fun openAttentionItemsAreCountedNotRepeated() {
        val cardDue = note(event = event(EventType.CARD_DUE, amount = 12_480.0, dueAt = now + DAY), minutesAgo = 30)
        val d = build(cardDue, refund)
        assertEquals(1, d.stillOpen)
        assertTrue(d.sections.flatMap { it.lines }.none { it.notificationId == cardDue.id })
        assertEquals("1 thing still needs you. It's on Home.", d.closing)
    }

    @Test fun codesAndNoiseStayOut() {
        val otp = note(event = event(EventType.OTP), level = PriorityLevel.NORMAL, minutesAgo = 10)
        val promo = note(space = Category.SHOPPING, level = PriorityLevel.NOISE, title = "Sale", minutesAgo = 11)
        val d = build(otp, promo, refund)
        assertEquals(listOf("₹1,299 refund"), d.sections.flatMap { it.lines }.map { it.sentence })
        assertEquals(1, d.keptQuiet)
    }

    @Test fun sectionsStayShort() {
        val many = (1..7).map { note(event = event(EventType.CREDIT, amount = 100.0 * it), level = PriorityLevel.NORMAL, minutesAgo = it * 10L) }
        val section = build(*many.toTypedArray()).sections.single()
        assertEquals(DigestGenerator.SECTION_LINES, section.lines.size)
        assertEquals(4, section.more)
    }

    @Test fun windowIsRespected() {
        val old = note(event = event(EventType.DEBIT, amount = 999.0), minutesAgo = 30 * 60, state = AttentionState.HANDLED)
        val d = build(old, refund, windowStart = now - 5 * HOUR)
        assertEquals(listOf("₹1,299 refund"), d.sections.flatMap { it.lines }.map { it.sentence })
    }
}
