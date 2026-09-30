package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg.group
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.Msg.uber
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Many important messages still respect the NOW limit. */
class MessageNowFloodTest {
    @Test fun manyUrgentGroupMessagesKeepNowShort() {
        val items = (1..6).map { run(group("Sales Team $it", "Client meeting moved to ${it + 1} PM.")) } +
            run(uber("Your driver is 2 minutes away"))
        items.forEach { assertTrue(it.needsAttention) }
        val plan = AttentionPlanner.planWithGuard(items, now, zone)
        assertEquals(AttentionPlanner.NOW_LIMIT, plan[AttentionBucket.NOW].size)
        assertEquals(items.size - AttentionPlanner.NOW_LIMIT, plan.movedToToday)
        assertEquals(items.size, plan.all.size)            // nothing hidden
    }
}
