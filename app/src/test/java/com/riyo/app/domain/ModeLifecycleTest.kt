package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.History
import com.riyo.app.domain.engine.HistoryFilter
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.PriorityLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Quiet" is a treatment, not a lifecycle state. Existing states are untouched by any mode. */
class ModeLifecycleTest {
    @Test fun thereAreStillExactlyFourStates() {
        assertEquals(listOf("OPEN", "HANDLED", "DISMISSED", "EXPIRED"), AttentionState.entries.map { it.name })
    }

    @Test fun quietItemsStayOpenAndInHistory() {
        val social = note(space = Category.SOCIAL, level = PriorityLevel.IMPORTANT, minutesAgo = 20)
        val plan = AttentionPlanner.planWithGuard(listOf(social), now, zone, ModeContext(AttentionMode.FOCUS))
        assertTrue(social in plan.heldBack)
        assertEquals(AttentionState.OPEN, AttentionLifecycle.effectiveState(social, now))
        assertEquals(listOf(social), History.select(listOf(social), HistoryFilter.ALL, "", now))
        // Switching back to Normal: it's in Attention again, nothing was lost.
        assertTrue(social in AttentionPlanner.planWithGuard(listOf(social), now, zone, ModeContext.NORMAL).all)
    }

    @Test fun handledDismissedAndExpiredAreUnchangedByModes() {
        val handled = note(state = AttentionState.HANDLED)
        val dismissed = note(state = AttentionState.DISMISSED)
        val expired = note(minutesAgo = 4 * 24 * 60)
        AttentionMode.entries.forEach { m ->
            val plan = AttentionPlanner.planWithGuard(listOf(handled, dismissed, expired), now, zone, ModeContext(m))
            assertTrue(plan.all.isEmpty() && plan.heldBack.isEmpty())
        }
        assertEquals(AttentionState.HANDLED, AttentionLifecycle.effectiveState(handled, now))
        assertEquals(AttentionState.DISMISSED, AttentionLifecycle.effectiveState(dismissed, now))
        assertEquals(AttentionState.EXPIRED, AttentionLifecycle.effectiveState(expired, now))
    }

    @Test fun heldItemsAreFoundByTheKeptQuietHistoryFilter() {
        val held = note(space = Category.SOCIAL, level = PriorityLevel.NORMAL).copy(heldByMode = true, modeAtArrival = AttentionMode.FOCUS)
        val notHeld = note(space = Category.WORK, level = PriorityLevel.NORMAL)
        assertEquals(listOf(held), History.select(listOf(held, notHeld), HistoryFilter.KEPT_QUIET, "", now))
        assertFalse(History.matches(notHeld, HistoryFilter.KEPT_QUIET, now))
    }
}
