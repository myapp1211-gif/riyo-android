package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Msg.group
import com.riyo.app.domain.Msg.prioritizePerson
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.Msg.whatsapp
import com.riyo.app.domain.engine.ModePolicy
import com.riyo.app.domain.engine.ModeTreatment
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.ModeContext
import org.junit.Assert.assertEquals
import org.junit.Test

/** Modes change treatment, not meaning: conversations are read by what they are. */
class ContextMessageTest {
    private val meetingMoved = run(group("Sales Team", "Client meeting moved to 3 PM."))
    private val reviewRequest = run(group("Sales Team", "Please review the proposal."))
    private val greeting = run(group("Sales Team", "Good morning team"))
    private val collegeChat = run(group("College Buddies", "Please bring your ID card, it's required for entry"))
    private val mom = run(whatsapp("Mom", "Call me when you're free."), listOf(prioritizePerson("Mom")))

    private fun t(n: com.riyo.app.domain.model.RiyoNotification, m: AttentionMode) = ModePolicy.decide(n, ModeContext(m), now).treatment

    @Test fun normal() {
        listOf(meetingMoved, reviewRequest, collegeChat, mom).forEach { assertEquals(ModeTreatment.SURFACE, t(it, AttentionMode.NORMAL)) }
    }

    @Test fun workBringsWorkConversationsForward() {
        assertEquals(ModeTreatment.SURFACE, t(reviewRequest, AttentionMode.WORK))
        assertEquals(ModeTreatment.QUIET, t(collegeChat, AttentionMode.WORK))
        assertEquals(Category.WORK.name, ModePolicy.modeColumn(greeting))
    }

    @Test fun focusQuietsGroupChatter() {
        assertEquals(ModeTreatment.QUIET, t(collegeChat, AttentionMode.FOCUS))
        assertEquals(ModeTreatment.SURFACE, t(meetingMoved, AttentionMode.FOCUS))      // time-sensitive
        assertEquals(ModeTreatment.SURFACE, t(mom, AttentionMode.FOCUS))               // your rule
    }

    @Test fun sleepKeepsOnlyProtectedAndTimeSensitive() {
        assertEquals(ModeTreatment.SURFACE, t(meetingMoved, AttentionMode.SLEEP))
        assertEquals(ModeTreatment.QUIET, t(reviewRequest, AttentionMode.SLEEP))
        assertEquals(ModeTreatment.DEFER, t(mom, AttentionMode.SLEEP))                 // your rule: waits, still visible
    }

    @Test fun weekendLetsWorkWaitUnlessTimeSensitive() {
        assertEquals(ModeTreatment.DEFER, t(reviewRequest, AttentionMode.WEEKEND))
        assertEquals(ModeTreatment.SURFACE, t(meetingMoved, AttentionMode.WEEKEND))
        assertEquals(ModeTreatment.SURFACE, t(collegeChat, AttentionMode.WEEKEND))
    }

}
