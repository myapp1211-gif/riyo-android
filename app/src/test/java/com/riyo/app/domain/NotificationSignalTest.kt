package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.engine.NotificationSignal
import com.riyo.app.domain.engine.SignalDay
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.ShadeReaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** Your signal: received, surfaced, handled, held quietly and not important stay separate; counts only. */
class NotificationSignalTest {
    private var id = 0L
    private fun n(level: PriorityLevel, minutesAgo: Long = 10, state: AttentionState = AttentionState.OPEN, demo: Boolean = false) =
        Msg.run(Msg.app("com.synthetic.app", "Synth", "t", "x", minutesAgo)).copy(id = ++id, level = level, state = state, isDemo = demo)

    @Test fun eachConceptIsCountedOnItsOwn() {
        val items = listOf(
            n(PriorityLevel.CRITICAL),                                                            // surfaced
            n(PriorityLevel.IMPORTANT, state = AttentionState.HANDLED),                          // surfaced, handled by you
            n(PriorityLevel.IMPORTANT).copy(reaction = ShadeReaction.CLEARED_BY_APP, reactedAt = now - MIN), // surfaced, handled at the source
            n(PriorityLevel.NORMAL),                                                              // neither surfaced nor held
            n(PriorityLevel.LOW),                                                                 // held quietly
            n(PriorityLevel.NOISE, state = AttentionState.DISMISSED),                            // held quietly, not important
            n(PriorityLevel.NOISE, demo = true),                                                  // a loaded sample counts like everywhere else: held quietly
            n(PriorityLevel.IMPORTANT, minutesAgo = 3 * 24 * 60),                                // outside today
        )
        val s = NotificationSignal.of(items, now - 24 * 60 * MIN, now) { "Area" }
        assertEquals(7, s.received)
        assertEquals(3, s.surfaced)
        assertEquals("by you, and inferred from the app clearing it", 2, s.handled)
        assertEquals(3, s.heldQuietly)
        assertEquals(1, s.notImportant)
        assertEquals(listOf("Area" to 7), s.bySpace)
    }

    @Test fun countsFitSmallSpaces() {
        assertEquals("7", NotificationSignal.compact(7)); assertEquals("481", NotificationSignal.compact(481))
        assertEquals("1.2k", NotificationSignal.compact(1234)); assertEquals("2k", NotificationSignal.compact(2000)); assertEquals("24k", NotificationSignal.compact(24_100))
    }

    @Test fun onlyAWholeDayIsCompared() {
        val today = LocalDate.of(2026, 10, 2)
        fun days(vararg v: Int) = v.mapIndexed { i, r -> SignalDay(today.minusDays((v.size - 1 - i).toLong()), r) }
        assertEquals("Yesterday brought fewer notifications than usual.", NotificationSignal.compareLine(days(400, 420, 410, 390, 250, 30)))
        assertEquals("Yesterday brought more notifications than usual.", NotificationSignal.compareLine(days(400, 420, 410, 390, 600, 30)))
        assertEquals("Yesterday brought about as many notifications as usual.", NotificationSignal.compareLine(days(400, 420, 410, 390, 405, 30)))
        assertNull("too little history", NotificationSignal.compareLine(days(400, 30)))
    }
}
