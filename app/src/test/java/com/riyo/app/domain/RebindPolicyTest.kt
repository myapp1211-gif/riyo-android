package com.riyo.app.domain

import com.riyo.app.domain.engine.RebindPolicy
import com.riyo.app.domain.engine.WatchdogLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 0.57.2: the rebind rules with an injected clock. No Android, no storage. */
class RebindPolicyTest {
    private var now = 1_000_000L
    private val policy = RebindPolicy { now }

    @Test fun firstRequestIsAllowed_andCountsFromOne() { assertEquals(1, policy.tryRequest()) }

    @Test fun neverMoreThanOnePer30Seconds() {
        assertEquals(1, policy.tryRequest())
        now += 29_999; assertNull(policy.tryRequest())
        now += 1; assertEquals(2, policy.tryRequest())
    }

    @Test fun afterFiveRequestsInTenMinutes_backsOffToEveryFiveMinutes() {
        repeat(5) { assertEquals(it + 1, policy.tryRequest()); if (it < 4) now += 30_000 }
        // Five requests, 30 s apart, no connect. The fifth was at "now": the next must wait 5 minutes from it.
        now += 30_000
        assertNull("30 s after the fifth is not enough", policy.tryRequest())
        now += 299_999 - 30_000   // 4:59.999 after the fifth
        assertNull(policy.tryRequest())
        now += 1
        assertEquals("5 minutes after the fifth", 6, policy.tryRequest())
        now += 60_000; assertNull("and the back-off holds after the sixth", policy.tryRequest())
    }

    @Test fun fewerThanFiveInTheBurst_isNotBackedOff() {
        repeat(4) { assertEquals(it + 1, policy.tryRequest()); now += 30_000 }
        assertEquals(5, policy.tryRequest())
    }

    @Test fun aSuccessfulConnect_resetsEverything() {
        repeat(5) { policy.tryRequest(); now += 30_000 }
        assertNull(policy.tryRequest())
        policy.connected()
        assertEquals("clean slate: allowed at once, counted from 1", 1, policy.tryRequest())
        now += 30_000
        assertEquals(2, policy.tryRequest())
    }

    @Test fun oldAttemptsLeaveTheTenMinuteWindow() {
        repeat(4) { policy.tryRequest(); now += 30_000 }
        now += 11 * 60_000
        assertEquals("the four old ones are outside the window", 1, policy.tryRequest())
    }

    @Test fun neverLoops_manyDisconnectsInAMinuteMakeFewRequests() {
        var made = 0
        repeat(200) { if (policy.tryRequest() != null) made++; now += 300 }   // 200 disconnects in 60 s
        assertEquals(2, made)
    }

    @Test fun refusal_accessRevoked_paused_locked_orNone() {
        assertEquals("access_revoked", RebindPolicy.refusal(accessGranted = false, processingEnabled = true, captureLocked = false))
        assertEquals("paused", RebindPolicy.refusal(true, processingEnabled = false, captureLocked = false))
        assertEquals("paused", RebindPolicy.refusal(true, processingEnabled = true, captureLocked = true))
        assertNull(RebindPolicy.refusal(true, true, false))
    }

    @Test fun watchdogDecision_isCheapAndTotal() {
        assertEquals(WatchdogLogic.Action.CANCEL, WatchdogLogic.decide(accessGranted = false, bound = false, confirmation = true))
        assertEquals(WatchdogLogic.Action.CANCEL, WatchdogLogic.decide(false, true, false))
        assertEquals(WatchdogLogic.Action.REARM_ONLY, WatchdogLogic.decide(true, bound = true, confirmation = false))
        assertEquals(WatchdogLogic.Action.REARM_ONLY, WatchdogLogic.decide(true, true, true))
        assertEquals(WatchdogLogic.Action.CHECK_AGAIN_SOON, WatchdogLogic.decide(true, bound = false, confirmation = false))
        assertEquals(WatchdogLogic.Action.REQUEST_REBIND, WatchdogLogic.decide(true, bound = false, confirmation = true))
        assertEquals(15 * 60_000L, WatchdogLogic.PERIOD_MS)
        assertEquals(2 * 60_000L, WatchdogLogic.CONFIRM_MS)
    }
}
