package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.event
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A mode can never create a NOW flood: the existing cap still applies after the mode layer. */
class ModeNowFloodTest {
    @Test fun workModeCannotExceedTheNowCap() {
        val criticalWork = (1..8).map { note(space = Category.WORK, level = PriorityLevel.CRITICAL, minutesAgo = it.toLong()) }
        val forward = (1..12).map {
            note(space = Category.WORK, level = PriorityLevel.NORMAL, minutesAgo = 30L + it, event = event(EventType.WORK_REQUEST))
                .copy(reasonCodes = setOf(Reason.WORK_REQUEST))
        }
        val plan = AttentionPlanner.planWithGuard(criticalWork + forward, now, zone, ModeContext(AttentionMode.WORK))
        assertEquals(AttentionPlanner.NOW_LIMIT, plan[AttentionBucket.NOW].size)
        assertEquals(5, plan.movedToToday)
        assertTrue(forward.none { it in plan[AttentionBucket.NOW] })            // brought forward only into TODAY
        assertEquals(criticalWork.size + forward.size, plan.all.size)           // nothing lost
    }

    @Test fun planChangesStillRespectTheCapInFocus() {
        val changes = (1..6).map { note(space = Category.CALENDAR, event = event(EventType.MEETING_CHANGE), minutesAgo = it * 5L) }
        val plan = AttentionPlanner.planWithGuard(changes, now, zone, ModeContext(AttentionMode.FOCUS))
        assertEquals(AttentionPlanner.NOW_LIMIT, plan[AttentionBucket.NOW].size)
        assertEquals(3, plan.movedToToday)
    }
}
