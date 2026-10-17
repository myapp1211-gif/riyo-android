package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.Known
import com.riyo.app.domain.engine.ModePolicy
import com.riyo.app.domain.engine.ModeTreatment
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.RelayContext
import com.riyo.app.domain.engine.RelayKind
import com.riyo.app.domain.engine.RelayPolicy
import com.riyo.app.domain.engine.ScoringContext
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.service.PseudoSenders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DIO V1 P6 (owner OWNER-DIO-CASE4-FIX, OWNER-P6-AUTH, 2026-10-09; device Case 4). WhatsApp and WhatsApp Business post a
 * group mention with the MessagingStyle person "<megaphone> Mentioned you" and the member as a "<name>: " text prefix.
 * The listener takes <name> as the sender only for a label on the closed list and only when the prefix is there.
 * KNOWN still comes from Known.of on the extracted sender (contact lookup as the repository does it). Synthetic data.
 */
class PseudoSenderTest {
    private val w4b = "com.whatsapp.w4b"
    private val label = "\uD83D\uDCE3 Mentioned you"
    private val deviceText = "R Shaik: @\u2068Riyaz Shaik\u2069 hey bro"
    private val me = "Riyaz Shaik"
    private var ids = 9_100L

    /** What the listener stores, then what the repository scores (contacts looked up on the stored sender). */
    private fun ingest(sender: String?, text: String, contacts: Set<String>, pkg: String = w4b, minutesAgo: Long = 2): RiyoNotification {
        val r = PseudoSenders.resolve(pkg, sender, text)
        val raw = RawNotification("p${ids}", pkg, "WhatsApp Business", "Family group", r.text, sender = r.sender,
            isGroupConversation = true, androidCategory = "msg", postedAt = now - minutesAgo * MIN)
        val isContact = r.sender?.let { it in contacts }
        val p = NotificationProcessor().process(raw, ScoringContext(profileName = me, senderIsContact = isContact))
        return RiyoNotification(ids++, raw.key, pkg, raw.appName, raw.title, raw.text, raw.sender, raw.postedAt, p.space.space,
            p.priority.score, p.priority.level, p.priority.reasons, isRead = false, isPinned = false, feedback = 0, isDemo = false,
            event = p.event, reasonCodes = p.priority.codes, isGroupConversation = true)
    }

    private fun bucket(n: RiyoNotification, known: Boolean): AttentionBucket? {
        val plan = AttentionPlanner.planWithGuard(listOf(n), now, zone, ModeContext(AttentionMode.NORMAL, now - 3_600_000L), known = { known })
        return plan.buckets.entries.firstOrNull { (_, leads) -> leads.any { it.id == n.id } }?.key
    }

    private fun relay(n: RiyoNotification, known: Boolean, alreadyRelayed: Boolean = false, lastForChat: Long? = null) =
        RelayPolicy.decide(n, RelayContext(emptySet(), false, true, AttentionMode.NORMAL, emptyList(), "msg", false,
            surfacedNow = AttentionPlanner.isOpen(n, now, AttentionPlanner.reachEligible(n, known)) &&
                bucket(n, known) == AttentionBucket.NOW &&
                ModePolicy.decide(n, ModeContext(AttentionMode.NORMAL, now - 3_600_000L), now).treatment == ModeTreatment.SURFACE,
            alreadyRelayed = alreadyRelayed, lastAlertForChatAt = lastForChat, now = now, senderKnown = known)).kind

    // (1) saved contact: mention recognised, member KNOWN, NOW, exactly one alert
    @Test fun savedContactMention_isKnown_inNow_alertsOnce() {
        val n = ingest(label, deviceText, contacts = setOf("R Shaik"))
        assertEquals("R Shaik", n.sender)
        assertEquals("@\u2068Riyaz Shaik\u2069 hey bro", n.text)
        assertTrue(Reason.MENTIONED_YOU in n.reasonCodes)
        assertTrue(Reason.KNOWN_CONTACT in n.reasonCodes)
        val known = Known.of(n, emptyList())
        assertTrue(known)
        assertTrue(AttentionPlanner.reachEligible(n, known))
        assertEquals(AttentionBucket.NOW, bucket(n, known))
        assertEquals(RelayKind.ALERT, relay(n, known))
        assertEquals("the same instance is never presented twice", RelayKind.ALREADY_RELAYED, relay(n, known, alreadyRelayed = true))
        val next = ingest(label, "R Shaik: @\u2068Riyaz Shaik\u2069 you there?", contacts = setOf("R Shaik"), minutesAgo = 1)
        assertNotEquals("a second mention a minute later updates silently", RelayKind.ALERT,
            relay(next, Known.of(next, emptyList()), lastForChat = now - 60_000L))
    }

    // (2) not a saved contact: counted only, no alert
    @Test fun unsavedMember_isNotKnown_countedOnly() {
        val n = ingest(label, deviceText, contacts = emptySet())
        assertEquals("R Shaik", n.sender)
        assertTrue(Reason.MENTIONED_YOU in n.reasonCodes)
        assertFalse(Reason.KNOWN_CONTACT in n.reasonCodes)
        val known = Known.of(n, emptyList())
        assertFalse(known)
        assertFalse(AttentionPlanner.reachEligible(n, known))
        assertNotEquals(AttentionBucket.NOW, bucket(n, known))
        assertEquals(RelayKind.BUNDLE, relay(n, known))
    }

    // negative: only listed labels, only with the prefix, only for the listed apps
    @Test fun unlistedOrUnprefixed_isLeftUnchanged() {
        assertEquals(PseudoSenders.Resolved("Ravi", "R Shaik: hello"), PseudoSenders.resolve(w4b, "Ravi", "R Shaik: hello"))
        assertEquals(PseudoSenders.Resolved(label, "hey bro"), PseudoSenders.resolve(w4b, label, "hey bro"))
        assertEquals(PseudoSenders.Resolved(label, ": hey"), PseudoSenders.resolve(w4b, label, ": hey"))
        assertEquals(PseudoSenders.Resolved(label, deviceText), PseudoSenders.resolve("org.telegram.messenger", label, deviceText))
        assertEquals(PseudoSenders.Resolved(null, deviceText), PseudoSenders.resolve(w4b, null, deviceText))
        assertEquals(PseudoSenders.Resolved("R Shaik", "hi"), PseudoSenders.resolve("com.whatsapp", label, "R Shaik: hi"))
    }
}
