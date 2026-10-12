package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.event
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.DailyStats
import com.riyo.app.domain.engine.ValidationMetrics
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.CategorySource
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.ShadeReaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ValidationMetricsTest {
    private val stats = listOf(
        DailyStats("2026-09-29", captured = 40, ignoredByPolicy = 3, filteredAtSource = 20, grouped = 7),
        DailyStats("2026-09-30", captured = 10, ignoredByPolicy = 1, filteredAtSource = 5, grouped = 2),
    )

    @Test fun pipelineCountsComeFromCounters() {
        val r = ValidationMetrics.compute(emptyList(), stats, now, zone, inputs = com.riyo.app.domain.engine.AttentionInputs.NONE)
        assertEquals(4, r.ignoredByPolicy)
        assertEquals(25, r.filteredAtSource)
        assertEquals(9, r.grouped)
    }

    @Test fun lifecycleFeedbackAndAttentionAreCounted() {
        val items = listOf(
            note(state = AttentionState.HANDLED),
            note(state = AttentionState.DISMISSED, feedback = -1),
            note(minutesAgo = 4 * 24 * 60),                                   // expired
            note(event = event(EventType.SUSPICIOUS), level = PriorityLevel.CRITICAL, minutesAgo = 2),   // NOW
            note(level = PriorityLevel.NORMAL, feedback = 1),
            note(level = PriorityLevel.NORMAL).copy(categorySource = CategorySource.OVERRIDE),
        )
        val r = ValidationMetrics.compute(items, emptyList(), now, zone, inputs = com.riyo.app.domain.engine.AttentionInputs.NONE)
        assertEquals(6, r.stored)
        assertEquals(1, r.handled)
        assertEquals(1, r.dismissed)
        assertEquals(1, r.expired)
        assertEquals(1, r.now)
        assertEquals(1, r.thumbsUp)
        assertEquals(1, r.thumbsDown)
        assertEquals(1, r.corrections)
    }

    @Test fun falsePositiveCandidates() {
        val dismissed = note(state = AttentionState.DISMISSED, app = "Naukri")
        val swiped = note(app = "Meesho").copy(reaction = ShadeReaction.DISMISSED, reactedAt = now)
        val fine = note(app = "HDFC")
        val r = ValidationMetrics.compute(listOf(dismissed, swiped, fine), emptyList(), now, zone, inputs = com.riyo.app.domain.engine.AttentionInputs.NONE)
        assertEquals(setOf(dismissed.id, swiped.id), r.falsePositives.map { it.id }.toSet())
    }

    @Test fun falseNegativeCandidates() {
        val liked = note(level = PriorityLevel.LOW, feedback = 1)
        val pinned = note(level = PriorityLevel.NOISE, pinned = true)
        val quick = note(level = PriorityLevel.NORMAL, minutesAgo = 30).let { it.copy(reaction = ShadeReaction.OPENED, reactedAt = it.postedAt + 2 * MIN) }
        val slow = note(level = PriorityLevel.NORMAL, minutesAgo = 90).let { it.copy(reaction = ShadeReaction.OPENED, reactedAt = it.postedAt + 60 * MIN) }
        val r = ValidationMetrics.compute(listOf(liked, pinned, quick, slow), emptyList(), now, zone, inputs = com.riyo.app.domain.engine.AttentionInputs.NONE)
        assertEquals(setOf(liked.id, pinned.id, quick.id), r.falseNegatives.map { it.id }.toSet())
    }

    @Test fun moneyBelowImportantIsListedForReview() {
        val debit = note(level = PriorityLevel.NORMAL, event = event(EventType.DEBIT, amount = 500.0))
        val promo = note(level = PriorityLevel.NOISE, space = Category.FINANCE)
        val r = ValidationMetrics.compute(listOf(debit, promo), emptyList(), now, zone, inputs = com.riyo.app.domain.engine.AttentionInputs.NONE)
        assertEquals(listOf(debit.id), r.reviewBelowImportant.map { it.id })
    }

    @Test fun demoDataIsNeverMeasured() {
        val demo = note().copy(isDemo = true)
        assertEquals(0, ValidationMetrics.compute(listOf(demo), emptyList(), now, zone, inputs = com.riyo.app.domain.engine.AttentionInputs.NONE).stored)
    }

    @Test fun candidatesCarryNoMessageText() {
        val n = note(title = "SECRET TITLE", text = "SECRET BODY 482913", state = AttentionState.DISMISSED)
        val c = ValidationMetrics.compute(listOf(n), emptyList(), now, zone, inputs = com.riyo.app.domain.engine.AttentionInputs.NONE).falsePositives.single()
        assertTrue(!c.toString().contains("SECRET") && !c.toString().contains("482913"))
    }
}
