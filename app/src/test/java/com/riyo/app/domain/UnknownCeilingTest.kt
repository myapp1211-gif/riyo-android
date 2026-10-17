package com.riyo.app.domain

import com.riyo.app.domain.Msg.prioritizePerson
import com.riyo.app.domain.engine.RelayContext
import com.riyo.app.domain.engine.RelayKind
import com.riyo.app.domain.engine.RelayPolicy
import com.riyo.app.domain.engine.RuleBasedPriorityEngine
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** DIO V1, DD-3 U-a: the narrow unknown-sender ceiling in RelayPolicy. Safety floor and priority rules stay first. */
class UnknownCeilingTest {
    private val now = 1_800_000_000_000L
    private val wa = Msg.WHATSAPP

    private fun n(score: Int, codes: Set<Reason>, sender: String? = "Asha", group: Boolean = false, title: String = sender ?: "Shop") =
        RiyoNotification(1, "k1", wa, "WhatsApp", title, "URGENT: blocked, act now", sender, now - 30_000L, Category.PERSONAL, score,
            PriorityLevel.fromScore(score), emptyList(), isRead = false, isPinned = false, feedback = 0, isDemo = false,
            isGroupConversation = group, reasonCodes = codes)

    private fun ctx(known: Boolean, surfacedNow: Boolean = true, rules: List<Rule> = emptyList()) =
        RelayContext(emptySet(), false, true, AttentionMode.NORMAL, rules, "msg", false, surfacedNow = surfacedNow, now = now, senderKnown = known)

    private fun kind(n: RiyoNotification, c: RelayContext) = RelayPolicy.decide(n, c).kind

    @Test fun urgencyAloneFromAnUnknownHuman_isCountedNotAlerted() {
        val urgent = n(85, setOf(Reason.URGENT_WORDING, Reason.DIRECT_MESSAGE))
        assertTrue(RelayPolicy.urgencyWasDecisive(urgent))
        assertEquals(RelayKind.BUNDLE, kind(urgent, ctx(known = false)))
        assertEquals("the same words from a KNOWN person alert as before", RelayKind.ALERT, kind(urgent, ctx(known = true)))
    }

    @Test fun urgencyThatWasNotDecisive_isUntouched() {
        val critical = n(80 + RuleBasedPriorityEngine.URGENT_POINTS, setOf(Reason.URGENT_WORDING, Reason.PLANS_CHANGED))
        assertFalse(RelayPolicy.urgencyWasDecisive(critical))
        assertEquals(RelayKind.ALERT, kind(critical, ctx(known = false)))
    }

    @Test fun safetyFloorAndPriorityRules_comeFirst() {
        val safety = n(85, setOf(Reason.URGENT_WORDING, Reason.SAFETY_FLOOR))
        assertEquals(RelayKind.ALERT, kind(safety, ctx(known = false)))
        val priority = n(85, setOf(Reason.URGENT_WORDING))
        assertEquals(RelayKind.ALERT, kind(priority, ctx(known = false, rules = listOf(prioritizePerson("Asha")))))
    }

    @Test fun reachOutOrMentionAloneFromAnUnknownSender_neverAlerts() {
        val reach = n(50, setOf(Reason.REACH_OUT_ASK, Reason.DIRECT_MESSAGE))
        assertEquals(RelayKind.BUNDLE, kind(reach, ctx(known = false)))
        assertEquals(RelayKind.ALERT, kind(reach, ctx(known = true)))
        val mention = n(30, setOf(Reason.MENTIONED_YOU, Reason.GROUP_CHAT), sender = "Ravi", group = true, title = "Family")
        assertEquals(RelayKind.BUNDLE, kind(mention, ctx(known = false)))
        assertEquals(RelayKind.ALERT, kind(mention, ctx(known = true)))
    }

    @Test fun businessAndAppSenders_areNotPeople_soTheCeilingDoesNotApply() {
        // A shop's own CRITICAL notice is not a human sender; nothing changes for it.
        val shop = n(85, setOf(Reason.URGENT_WORDING), sender = null, title = "Shop")
        assertEquals(RelayKind.ALERT, kind(shop, ctx(known = false)))
    }

    @Test fun ceilingNeverBlocksWhatWasNotInNow() {
        val urgent = n(85, setOf(Reason.URGENT_WORDING))
        assertEquals(RelayKind.BUNDLE, kind(urgent, ctx(known = false, surfacedNow = false)))
        assertEquals(RelayKind.BUNDLE, kind(urgent, ctx(known = true, surfacedNow = false)))
    }
}
