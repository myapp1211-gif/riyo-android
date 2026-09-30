package com.riyo.app.domain

import com.riyo.app.domain.Msg.bucket
import com.riyo.app.domain.Msg.conversationRule
import com.riyo.app.domain.Msg.group
import com.riyo.app.domain.Msg.prioritizePerson
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.Msg.whatsapp
import com.riyo.app.domain.Msg.why
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RuleAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Brief §7: WhatsApp as a first-class scenario. App → sender → conversation → message → attention. */
class WhatsAppTest {
    @Test fun a_momPrioritizedDirectMessageIsImportant() {
        val mom = run(whatsapp("Mom", "Call me when you're free."), listOf(prioritizePerson("Mom")))
        assertEquals(PriorityLevel.IMPORTANT, mom.level)
        assertTrue(why(mom).contains("You asked Riyo to prioritize this person"))
        assertTrue(why(mom).contains("Direct message from Mom"))
    }

    @Test fun a_withoutTheRuleMomIsUsefulNotAnAlarm() {
        // A direct message is weighed up, but only the user decides that a person is always important.
        val mom = run(whatsapp("Mom", "Call me when you're free."))
        assertEquals(PriorityLevel.NORMAL, mom.level)
    }

    @Test fun b_workGroupMeetingChangeIsNow() {
        val b = run(group("Sales Team", "Client meeting moved to 3 PM."))
        assertTrue(b.needsAttention)
        assertEquals(EventType.MEETING_CHANGE, b.event?.type)
        assertEquals(AttentionBucket.NOW, bucket(b))
        val reasons = why(b)
        assertTrue(reasons.contains("Work conversation"))
        assertTrue(reasons.contains("Meeting time or plan changed"))
    }

    @Test fun c_workGroupGreetingIsNormal() {
        val c = run(group("Sales Team", "Good morning team"))
        assertEquals(PriorityLevel.NORMAL, c.level)
        assertEquals(null, bucket(c))
        // Even when the user prioritizes the conversation: a greeting is not something to act on.
        val prioritized = run(group("Sales Team", "Good morning team"), listOf(conversationRule("Sales Team", RuleAction.PRIORITIZE)))
        assertEquals(PriorityLevel.NORMAL, prioritized.level)
    }

    @Test fun d_workGroupRequestIsImportantToday() {
        val d = run(group("Sales Team", "Please review the proposal."))
        assertEquals(PriorityLevel.IMPORTANT, d.level)
        assertEquals(EventType.WORK_REQUEST, d.event?.type)
        assertEquals(AttentionBucket.TODAY, bucket(d))
    }

    @Test fun e_collegeGroupChatterIsNotImportant() {
        val e = run(group("College Buddies", "Anyone coming for cricket?"))
        assertFalse(e.needsAttention)
        assertTrue(e.level == PriorityLevel.NORMAL || e.level == PriorityLevel.LOW)
    }

    @Test fun f_examMovedInCollegeGroupIsImportant() {
        val f = run(group("College Buddies", "Tomorrow's exam has been moved to 9 AM."))
        assertTrue(f.needsAttention)
        // The message's meaning beats the conversation's everyday Normal setting.
        val withNormalRule = run(group("College Buddies", "Tomorrow's exam has been moved to 9 AM."),
            listOf(conversationRule("College Buddies", RuleAction.NORMAL)))
        assertTrue(withNormalRule.needsAttention)
    }

    @Test fun urgentMessageInAnEverydayGroupIsSurfaced() {
        val u = run(group("College Buddies", "URGENT: hostel fees due today, pay by 5 pm"))
        assertTrue(u.needsAttention)
    }

    @Test fun prioritizingMomDoesNotPrioritizeWhatsApp() {
        val rules = listOf(prioritizePerson("Mom"))
        assertTrue(run(whatsapp("Mom", "Call me"), rules).needsAttention)
        assertFalse(run(whatsapp("Priya", "Call me"), rules).needsAttention)
        assertFalse(run(group("College Buddies", "Anyone coming for cricket?"), rules).needsAttention)
    }
}
