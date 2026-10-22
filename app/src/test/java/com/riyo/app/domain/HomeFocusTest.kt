package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.DAY
import com.riyo.app.domain.Fixtures.event
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.engine.Focus
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Home's first line speaks about what to do, never about how many notifications arrived. */
class HomeFocusTest {
    private fun focus(vararg items: com.riyo.app.domain.model.RiyoNotification, fullyObserved: Boolean = true): Focus =
        Focus.of(AttentionPlanner.planWithGuard(items.toList(), now, zone), fullyObserved = fullyObserved)

    @Test fun a18_notFullyObserved_noCalmWords() {
        assertEquals("", focus(note(level = PriorityLevel.NOISE), fullyObserved = false).title)
        val later = focus(note(event = event(EventType.BILL_DUE, dueAt = now + 6 * DAY), minutesAgo = 26 * 60), fullyObserved = false)
        assertEquals("1 thing coming up later", later.title)
    }

    @Test fun nothingOpenMeansClear() {
        val f = focus(note(level = PriorityLevel.NOISE), note(state = AttentionState.HANDLED))
        assertEquals("You're clear.", f.title)
    }

    @Test fun nowItemsLead() {
        val f = focus(
            note(event = event(EventType.SUSPICIOUS), level = PriorityLevel.CRITICAL),
            note(event = event(EventType.CARD_DUE, dueAt = now + DAY)),
        )
        assertEquals("1 thing needs you now.", f.title)
        assertEquals("1 thing for today", f.detail)
    }

    @Test fun onlyTodayIsNotUrgent() {
        val f = focus(note(event = event(EventType.CARD_DUE, dueAt = now + DAY)))
        assertEquals("Nothing urgent. 1 thing for today.", f.title)
        assertNull(f.detail)
    }

    @Test fun onlyLater() {
        val f = focus(note(event = event(EventType.BILL_DUE, dueAt = now + 6 * DAY), minutesAgo = 26 * 60))
        assertEquals("Nothing needs you today.", f.title)
    }

    @Test fun focusNeverMentionsNotificationVolume() {
        val many = (1..30).map { note(level = PriorityLevel.NORMAL, minutesAgo = it.toLong()) }.toTypedArray()
        val f = focus(*many)
        assertFalse(f.title.contains("notification"))
        assertEquals("A18: the dashboard's own focus makes no calm claim", "", Dashboard.build(many.toList(), now, zone).focus.title)
    }
}
