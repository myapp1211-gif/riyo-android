package com.riyo.app.domain

import com.riyo.app.domain.Msg.group
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.Msg.uber
import com.riyo.app.domain.Msg.why
import com.riyo.app.domain.engine.RideStage
import com.riyo.app.domain.engine.TextSignals
import com.riyo.app.domain.model.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** When Android or the app hides the content, Riyo reads nothing into the placeholder. */
class RedactionTest {
    @Test fun hiddenGroupMessageIsNotInterpreted() {
        val n = run(group("Sales Team", "Sensitive notification content hidden"))
        assertNull(n.event)
        assertFalse(n.needsAttention)
        assertFalse(Reason.SMALL_TALK in n.reasonCodes)
        assertFalse(Reason.PLANS_CHANGED in n.reasonCodes)
        // What Android did expose (the conversation's name) is still used, and nothing else is claimed.
        assertEquals("Sales Team", n.conversation?.name)
        assertTrue(why(n).none { it.contains("meeting", ignoreCase = true) || it.contains("request", ignoreCase = true) })
    }

    @Test fun hiddenSignalsCarryNoMeaning() {
        val s = TextSignals.extract("Uber", "Contents hidden")
        assertTrue(s.contentHidden)
        assertFalse(s.smallTalk || s.routineInfo || s.occasion)
        assertEquals(RideStage.NONE, s.rideStage)
    }

    @Test fun hiddenRideNotificationIsNotARideEvent() {
        assertNull(run(uber("Uber", "Sensitive notification content hidden")).event)
    }
}
