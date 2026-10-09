package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.Msg.whatsapp
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.Explainer
import com.riyo.app.domain.engine.Instances
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.ScoringContext
import com.riyo.app.domain.engine.Transition
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** DIO V1, E1 and E4 (DD-2) through the one Attention Policy: planner eligibility, mode, explanations. */
class ReachEligibilityTest {
    private val me = "Riyaz Khan"

    private fun plan(items: List<RiyoNotification>, known: Boolean, mode: AttentionMode = AttentionMode.NORMAL) =
        AttentionPlanner.planWithGuard(items, now, zone, ModeContext(mode, now - 3_600_000L), known = { known })
    private fun bucketOf(n: RiyoNotification, known: Boolean, mode: AttentionMode = AttentionMode.NORMAL): AttentionBucket? =
        plan(listOf(n), known, mode).buckets.entries.firstOrNull { n in it.value }?.key

    private fun groupMention(text: String, from: String = "Ravi"): RiyoNotification {
        val raw = RawNotification("g1", Msg.WHATSAPP, "WhatsApp", "Family", text, sender = from, isGroupConversation = true, androidCategory = "msg", postedAt = now - 2 * 60_000L)
        val p = NotificationProcessor().process(raw, ScoringContext(profileName = me))
        return RiyoNotification(id = 9_001, key = raw.key, packageName = raw.packageName, appName = raw.appName, title = raw.title, text = raw.text,
            sender = raw.sender, postedAt = raw.postedAt, category = p.space.space, score = p.priority.score, level = p.priority.level,
            reasons = p.priority.reasons, isRead = false, isPinned = false, feedback = 0, isDemo = false, event = p.event,
            reasonCodes = p.priority.codes, isGroupConversation = true)
    }

    // ------------------------------------------------------------------ E1

    @Test fun reachOutFromAKnownPerson_isNowWithoutALevelChange() {
        val callMe = run(whatsapp("Dad", "Call me"))
        assertEquals("the level is untouched", PriorityLevel.NORMAL, callMe.level)
        assertTrue(Reason.REACH_OUT_ASK in callMe.reasonCodes)
        assertEquals(AttentionBucket.NOW, bucketOf(callMe, known = true))
        assertTrue(callMe.id in plan(listOf(callMe), true).reached)
        assertTrue(AttentionPlanner.isOpen(callMe, now, reach = true))
        assertFalse(AttentionPlanner.isOpen(callMe, now))
    }

    @Test fun reachOutFromAnUnknownOrUndefinedSender_isNotInAttention() {
        val callMe = run(whatsapp("+91 90000 00001", "Call me"))
        assertNull(bucketOf(callMe, known = false))
        assertFalse(AttentionPlanner.reachEligible(callMe, known = false))
    }

    @Test fun ordinaryMessagesFromAKnownPerson_stayAsBefore() {
        assertNull(bucketOf(run(whatsapp("Dad", "Good morning")), known = true))
        assertNull(bucketOf(run(whatsapp("Dad", "How are you?")), known = true))
        assertNull("an ordinary ask is Home's open-asks line, not Now", bucketOf(run(whatsapp("Dad", "Can you send the file?")), known = true))
    }

    @Test fun modePolicyGovernsReachOuts_noDioException() {
        val callMe = run(whatsapp("Dad", "Call me"))
        assertEquals(AttentionBucket.NOW, bucketOf(callMe, true, AttentionMode.WEEKEND))
        assertEquals("Personal waits in Focus", AttentionBucket.LATER, bucketOf(callMe, true, AttentionMode.FOCUS))
        assertEquals("Personal waits in Work", AttentionBucket.LATER, bucketOf(callMe, true, AttentionMode.WORK))
        val sleep = plan(listOf(callMe), true, AttentionMode.SLEEP)
        assertNull(sleep.buckets.entries.firstOrNull { callMe in it.value })
        assertTrue("held by Sleep, still stored", callMe in sleep.heldBack)
    }

    @Test fun businessReachOut_neverQualifies() {
        val biz = run(whatsapp("Domino's Pizza India", "Please call back to confirm your order"))
        assertNull(bucketOf(biz, known = true))
    }

    @Test fun reachOutIsADistinctAsk_repeatsUpdateInPlace() {
        val file = run(whatsapp("Dad", "Can you send the file?"))
        val callMe = run(whatsapp("Dad", "Call me"))
        val please = run(whatsapp("Dad", "Please call"))
        assertEquals(Transition.MEANINGFUL, Instances.decide(file, callMe, now))
        assertEquals("reworded reach-out: same request", Transition.IN_PLACE, Instances.decide(callMe, please, now))
        assertEquals(Transition.MEANINGFUL, Instances.decide(run(whatsapp("Dad", "Hey")), callMe, now))
    }

    // ------------------------------------------------------------------ E4

    @Test fun mentionFromAKnownParticipant_isNow_butModeGoverned() {
        val m = groupMention("@Riyaz Khan can you bring the cake?")
        assertTrue(Reason.MENTIONED_YOU in m.reasonCodes)
        assertFalse(m.needsAttention)
        assertEquals(AttentionBucket.NOW, bucketOf(m, known = true))
        assertNull("unknown participant: recorded, not surfaced", bucketOf(m, known = false))
        val focus = plan(listOf(m), true, AttentionMode.FOCUS)
        assertNull(focus.buckets.entries.firstOrNull { m in it.value })
        assertTrue("group chatter is quiet in Focus", m in focus.heldBack)
        assertTrue(m in plan(listOf(m), true, AttentionMode.SLEEP).heldBack)
    }

    @Test fun groupWithoutAMention_staysAGroup() {
        assertNull(bucketOf(groupMention("Dinner at 8 everyone"), known = true))
        assertNull(bucketOf(groupMention("@Riyaz bring the cake"), known = true))      // first name only: not a mention
    }

    @Test fun mentionIsADistinctAsk() {
        val plain = groupMention("Dinner at 8 everyone")
        val m = groupMention("@Riyaz Khan can you bring the cake?")
        assertEquals(Transition.MEANINGFUL, Instances.decide(plain, m, now))
        assertEquals(Transition.IN_PLACE, Instances.decide(m, groupMention("@Riyaz Khan and the candles"), now))
    }

    // ------------------------------------------------------------------ explanations

    @Test fun explanationsNameThePolicy_neverRiyosOpinion() {
        val callMe = run(whatsapp("Dad", "Call me"))
        val surfaced = Explainer.explain(callMe, now, zone, surfaced = true)
        assertTrue(surfaced.surfaced)
        assertTrue(surfaced.because.any { it == "They're trying to reach you" })
        val kept = Explainer.explain(callMe, now, zone)
        assertFalse(kept.surfaced)
        assertTrue(kept.because.any { it.startsWith("They're trying to reach you. Riyo alerts for this only from saved contacts") })
        assertTrue(Explainer.explain(callMe, now, zone, surfaced = true, persistent = true).because.any { it == "Several messages from them in a short time" })
        assertTrue(Explainer.explain(groupMention("@Riyaz Khan?"), now, zone, surfaced = true).because.any { it == "You were mentioned" })
        (surfaced.because + kept.because).forEach { assertFalse(it, it.contains("Riyo thinks")) }
    }
}
