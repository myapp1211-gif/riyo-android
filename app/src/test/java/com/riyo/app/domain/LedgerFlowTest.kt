package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.EventStage
import com.riyo.app.domain.engine.FlowDetector
import com.riyo.app.domain.engine.FlowEvent
import com.riyo.app.domain.engine.LedgerEvent
import com.riyo.app.domain.engine.LifeLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth
import java.time.ZonedDateTime

/** Phase 5D: the month as real events; flow is measured, and only routine notifications from other apps wait. */
class LedgerFlowTest {
    private fun at(d: Int, h: Int = 12) = ZonedDateTime.of(2026, 9, d, h, 0, 0, 0, zone).toInstant().toEpochMilli()
    private fun ev(kind: EventKind, stage: EventStage, day: Int, done: Boolean = stage.terminal) =
        LedgerEvent(day.toLong() * 10 + kind.ordinal, kind, stage, "pkg", "App", at(day), at(day), 2, done, setOf(day.toLong()))

    @Test fun theMonthSaysWhatHappenedInYourLife() {
        val events = listOf(
            ev(EventKind.DELIVERY, EventStage.DELIVERED, 3), ev(EventKind.DELIVERY, EventStage.OUT_FOR_DELIVERY, 28),
            ev(EventKind.RIDE, EventStage.RIDE_COMPLETED, 5),
            ev(EventKind.PAYMENT, EventStage.PAYMENT_REFUNDED, 9), ev(EventKind.PAYMENT, EventStage.PAYMENT_FAILED, 29),
            LedgerEvent(99, EventKind.TRAVEL, EventStage.TRAVEL_BOOKED, "pkg", "App", at(1), ZonedDateTime.of(2026, 8, 30, 9, 0, 0, 0, zone).toInstant().toEpochMilli(), 1, false, setOf(99)),
        )
        val m = LifeLedger.month(events, YearMonth.of(2026, 9), zone)
        assertEquals(5, m.total)                                                         // August's trip is not September's
        val lines = m.lines.associate { it.kind to it.label }
        assertEquals("2 parcels · 1 delivered", lines[EventKind.DELIVERY])
        assertEquals("1 ride", lines[EventKind.RIDE])
        assertEquals("2 payments followed · 1 sorted out", lines[EventKind.PAYMENT])
        assertFalse(lines.containsKey(EventKind.TRAVEL))
    }

    private val MIN = 60_000L

    @Test fun aStretchIsOneAppWithTheScreenOnForTwentyMinutes() {
        val t0 = at(30, 10)
        val docs = listOf(FlowEvent(t0, FlowDetector.RESUMED, "docs"), FlowEvent(t0 + 5 * MIN, FlowDetector.RESUMED, "docs"))
        assertEquals("docs" to t0, FlowDetector.stretch(docs, t0 + 25 * MIN))
        assertNull(FlowDetector.stretch(docs, t0 + 10 * MIN))                                        // not long enough yet
        assertNull(FlowDetector.stretch(docs + FlowEvent(t0 + 15 * MIN, FlowDetector.SCREEN_OFF, ""), t0 + 25 * MIN))     // screen went off
        val switched = docs + FlowEvent(t0 + 15 * MIN, FlowDetector.RESUMED, "whatsapp")
        assertNull(FlowDetector.stretch(switched, t0 + 25 * MIN))                                    // a new app restarts the clock
        assertNull(FlowDetector.stretch(listOf(FlowEvent(t0, FlowDetector.RESUMED, "launcher")), t0 + 30 * MIN, ignore = setOf("launcher")))
    }

    @Test fun onlyRoutineNotificationsFromOtherAppsWait() {
        assertTrue(FlowDetector.shouldHold("docs", "shopx", filtered = true, protected = false))
        assertFalse(FlowDetector.shouldHold("docs", "docs", filtered = true, protected = false))     // the app you're in
        assertFalse(FlowDetector.shouldHold("docs", "bank", filtered = true, protected = true))      // calls, money, security, codes
        assertFalse(FlowDetector.shouldHold("docs", "whatsapp", filtered = false, protected = false)) // something that matters
        assertFalse(FlowDetector.shouldHold(null, "shopx", filtered = true, protected = false))      // not in a stretch
    }
}
