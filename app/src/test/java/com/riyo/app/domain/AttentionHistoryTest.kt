package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.event
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.History
import com.riyo.app.domain.engine.HistoryFilter
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Attention = what needs you now. History = what happened. Handling moves between them, never deletes. */
class AttentionHistoryTest {
    private val open = note(title = "Card due", event = event(EventType.CARD_DUE, dueAt = now + 3_600_000L * 20), minutesAgo = 30)
    // A different obligation (another app). OD-1 (2026-10-04): a handled copy of the SAME card due would close that
    // obligation for its due date, which [handlingOneUpdateOfAnObligationClosesIt] checks.
    private val handled = open.copy(id = 99, packageName = "com.other.bank", state = AttentionState.HANDLED)
    private val dismissed = note(title = "Promo-ish", state = AttentionState.DISMISSED, minutesAgo = 40)
    private val expired = note(title = "Old", minutesAgo = 3 * 24 * 60)
    private val quiet = note(title = "Liked your photo", level = PriorityLevel.NOISE, minutesAgo = 5)
    private val all = listOf(open, handled, dismissed, expired, quiet)

    @Test fun handledLeavesAttentionButStaysInHistory() {
        val attention = AttentionPlanner.plan(all, now, zone).values.flatten()
        assertTrue(open in attention)
        assertFalse(handled in attention)
        assertTrue(handled in History.select(all, HistoryFilter.ALL, "", now))
        assertEquals(listOf(handled), History.select(all, HistoryFilter.HANDLED, "", now))
    }

    /** OD-1: Close/Complete on one update of an obligation ends it for that due date; both stay in History. */
    @Test fun handlingOneUpdateOfAnObligationClosesIt() {
        val sameCardPaid = open.copy(id = 98, state = AttentionState.HANDLED)
        val items = listOf(open, sameCardPaid)
        assertTrue(AttentionPlanner.plan(items, now, zone).values.flatten().isEmpty())
        assertEquals(2, History.select(items, HistoryFilter.ALL, "", now).size)
    }

    @Test fun everyStateHasItsHistoryFilter() {
        assertEquals(listOf(dismissed), History.select(all, HistoryFilter.NOT_IMPORTANT, "", now))
        assertEquals(listOf(expired), History.select(all, HistoryFilter.EXPIRED, "", now))
        assertEquals(listOf(quiet), History.select(all, HistoryFilter.KEPT_QUIET, "", now))
        assertEquals(all.size, History.select(all, HistoryFilter.ALL, "", now).size)
    }

    @Test fun historyIsNewestFirstAndSearchable() {
        val list = History.select(all, HistoryFilter.ALL, "", now)
        assertEquals(list.sortedByDescending { it.postedAt }, list)
        assertEquals(listOf(quiet), History.select(all, HistoryFilter.ALL, "photo", now))
    }

    @Test fun expiredOtpIsSearchedMaskedNotByItsCode() {
        val otp = note(text = "482913 is your OTP", event = event(EventType.OTP), level = PriorityLevel.NORMAL, minutesAgo = 60)
        assertTrue(History.select(listOf(otp), HistoryFilter.ALL, "482913", now).isEmpty())
        assertEquals(1, History.select(listOf(otp), HistoryFilter.ALL, "OTP", now).size)
    }
}
