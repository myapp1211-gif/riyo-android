package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg.app
import com.riyo.app.domain.Msg.group
import com.riyo.app.domain.Msg.prioritizePerson
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.Msg.whatsapp
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.CommunicationThreads
import com.riyo.app.domain.engine.DashboardApp
import com.riyo.app.domain.engine.EntityKind
import com.riyo.app.domain.engine.Instances
import com.riyo.app.domain.engine.ModePolicy
import com.riyo.app.domain.engine.ModeTreatment
import com.riyo.app.domain.engine.PullDashboard
import com.riyo.app.domain.engine.RelayContext
import com.riyo.app.domain.engine.RelayDecision
import com.riyo.app.domain.engine.RelayKind
import com.riyo.app.domain.engine.RelayPolicy
import com.riyo.app.domain.engine.Senders
import com.riyo.app.domain.engine.ThreadResolver
import com.riyo.app.domain.engine.Transition
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DIO V1 edge-case matrix A–Z (owner, 2026-10-08). Each case runs the real pipeline pieces the repository runs: scoring,
 * the planner with KNOWN and persistence, ModePolicy and RelayPolicy. Where DIO V1 must not change behaviour the case pins
 * it. Synthetic people, numbers and text only.
 */
class DioV1MatrixTest {
    private val wa = Msg.WHATSAPP
    private val sms = "com.google.android.apps.messaging"

    /** What NotificationRepository.relayDecision computes, in the open. */
    private fun decide(
        n: RiyoNotification, known: Boolean, items: List<RiyoNotification> = listOf(n), mode: AttentionMode = AttentionMode.NORMAL,
        cat: String? = "msg", pull: Boolean = true, canNotify: Boolean = true, rules: List<Rule> = emptyList(), missedCalls: Boolean = false,
        lastForChat: Long? = null, at: Long = now, hidden: Boolean = false,
    ): RelayDecision {
        val ctx = ModeContext(mode, at - 3_600_000L)
        val persistent = n.id in CommunicationThreads.persistentIds(items) { known }
        val reach = AttentionPlanner.reachEligible(n, known, persistent)
        val surfacedNow = AttentionPlanner.isOpen(n, at, reach) && AttentionPlanner.bucket(n, at, zone, reach) == AttentionBucket.NOW &&
            ModePolicy.decide(n, ctx, at).treatment == ModeTreatment.SURFACE
        return RelayPolicy.decide(n, RelayContext(emptySet(), missedCalls, canNotify, mode, rules, cat, false, surfacedNow = surfacedNow,
            lastAlertForChatAt = lastForChat, now = at, pullMode = pull, senderKnown = known, contentHidden = hidden))
    }
    /** The bucket of the thread [n] belongs to (one card per conversation: the lead stands for its members). */
    private fun bucket(n: RiyoNotification, known: Boolean, items: List<RiyoNotification> = listOf(n), mode: AttentionMode = AttentionMode.NORMAL): AttentionBucket? {
        val plan = AttentionPlanner.planWithGuard(items, now, zone, ModeContext(mode, now - 3_600_000L), known = { known })
        return plan.buckets.entries.firstOrNull { (_, leads) -> leads.any { lead -> lead.id == n.id || plan.attentionThread(lead).members.any { it.id == n.id } } }?.key
    }

    // A ---------------------------------------------------------------- unknown sender, 20 messages in 5 minutes
    @Test fun a_unknownRepeatedMessages_stayInTheCount() {
        val msgs = (1..20).map { run(whatsapp("+91 90000 00001", "message $it")) }
        assertEquals("one thread", 1, msgs.map { ThreadResolver.threadId(it) }.toSet().size)
        assertTrue(CommunicationThreads.persistentIds(msgs) { false }.isEmpty())
        msgs.forEach { m ->
            assertNull(bucket(m, known = false, items = msgs))
            assertNotEquals(RelayKind.ALERT, decide(m, known = false, items = msgs).kind)
        }
    }

    // B ---------------------------------------------------------------- known non-priority person, repeated (E2)
    @Test fun b_knownPersonRepeated_persistsOnceAtThree() {
        val two = listOf(run(whatsapp("Dad", "Hey")), run(whatsapp("Dad", "Are you busy")))
        two.forEach { assertNull(bucket(it, known = true, items = two)) }
        val three = two + run(whatsapp("Dad", "Lunch?"))
        val third = three.last()
        assertEquals(AttentionBucket.NOW, bucket(third, known = true, items = three))
        assertEquals(RelayKind.ALERT, decide(third, known = true, items = three).kind)
        assertEquals(RelayKind.BUNDLE, decide(third, known = false, items = three).kind)
        assertEquals("the completing message is a (f) transition", Transition.MEANINGFUL,
            Instances.decide(two[1], third, now, persistent = CommunicationThreads.becomesPersistent(two, third, known = true)))
    }

    // C ---------------------------------------------------------------- priority person, repeated (PM-10 unchanged)
    @Test fun c_priorityPersonRepeated_oneAlertThenSilentUpdates() {
        val rules = listOf(prioritizePerson("Dad"))
        val first = run(whatsapp("Dad", "Hey"), rules = rules)
        assertTrue(first.needsAttention)
        assertEquals(RelayKind.ALERT, decide(first, known = true, rules = rules).kind)
        assertEquals(RelayKind.BUNDLE, decide(run(whatsapp("Dad", "You there?"), rules = rules), known = true, rules = rules, lastForChat = now - 60_000L).kind)
        assertEquals("priority alerts in Sleep too", RelayKind.ALERT, decide(first, known = true, rules = rules, mode = AttentionMode.SLEEP).kind)
    }

    // D ---------------------------------------------------------------- direct human reach-out ask (E1)
    @Test fun d_reachOutAsk_reachesOnceFromAKnownPerson() {
        val hey = run(whatsapp("Dad", "Hey"))
        val callMe = run(whatsapp("Dad", "Call me"))
        val please = run(whatsapp("Dad", "Please call"))
        assertEquals(PriorityLevel.NORMAL, callMe.level)
        assertEquals(RelayKind.ALERT, decide(callMe, known = true, items = listOf(hey, callMe)).kind)
        assertEquals(RelayKind.BUNDLE, decide(callMe, known = false, items = listOf(hey, callMe)).kind)
        assertEquals(Transition.MEANINGFUL, Instances.decide(hey, callMe, now))
        assertEquals("same request, same instance: no second alert", Transition.IN_PLACE, Instances.decide(callMe, please, now))
        assertEquals(AttentionBucket.LATER, bucket(callMe, known = true, mode = AttentionMode.FOCUS))
        assertEquals(RelayKind.BUNDLE, decide(callMe, known = true, mode = AttentionMode.FOCUS).kind)
    }

    // E ---------------------------------------------------------------- family group, 83 messages
    @Test fun e_largeFamilyGroup_isOneCount() {
        val msgs = (1..83).map { run(group("Family", "message $it", from = "Ravi")) }
        assertEquals(1, msgs.map { ThreadResolver.threadId(it) }.toSet().size)
        assertTrue(msgs.map { ThreadResolver.threadId(it) }.first().startsWith("g:"))
        msgs.forEach { m -> assertNull(bucket(m, known = true, items = msgs)); assertNotEquals(RelayKind.ALERT, decide(m, known = true, items = msgs).kind) }
        assertEquals("83 waiting", PullDashboard.of(listOf(DashboardApp(wa, "WhatsApp", 83)), 0)!!.text)
        assertTrue(CommunicationThreads.persistentIds(msgs) { true }.isEmpty())
    }

    // F ---------------------------------------------------------------- profile-name @mention (E4)
    @Test fun f_mentionFromAKnownParticipant_reachesInNormal_waitsInFocus() {
        val raw = com.riyo.app.domain.model.RawNotification("g2", wa, "WhatsApp", "Family", "@Riyaz Khan dinner at 8?", sender = "Ravi",
            isGroupConversation = true, androidCategory = "msg", postedAt = now - 2 * MIN)
        val p = com.riyo.app.domain.engine.NotificationProcessor().process(raw, com.riyo.app.domain.engine.ScoringContext(profileName = "Riyaz Khan"))
        val m = RiyoNotification(9_002, raw.key, wa, "WhatsApp", raw.title, raw.text, raw.sender, raw.postedAt, p.space.space, p.priority.score,
            p.priority.level, p.priority.reasons, isRead = false, isPinned = false, feedback = 0, isDemo = false, event = p.event,
            reasonCodes = p.priority.codes, isGroupConversation = true)
        assertTrue(Reason.MENTIONED_YOU in m.reasonCodes)
        assertEquals(RelayKind.ALERT, decide(m, known = true).kind)
        assertEquals(RelayKind.BUNDLE, decide(m, known = false).kind)
        assertEquals(RelayKind.BUNDLE, decide(m, known = true, mode = AttentionMode.FOCUS).kind)
        assertEquals(RelayKind.BUNDLE, decide(m, known = true, mode = AttentionMode.SLEEP).kind)
    }

    // G ---------------------------------------------------------------- bank OTP
    @Test fun g_otp_staysOnThePhone() {
        val otp = run(app(sms, "Messages", "AX-HDFCBK", "482913 is your OTP for txn of Rs 500 at Amazon. Do not share."))
        assertEquals(RelayKind.KEEP_ON_PHONE, decide(otp, known = false).kind)
        assertTrue("codes are never a conversation", ThreadResolver.threadId(otp).startsWith("n:"))
        assertFalse(otp.needsAttention)
    }

    // H ---------------------------------------------------------------- suspicious login
    @Test fun h_suspiciousLogin_isSafetyFloor_relayedA14() {
        val n = run(app("com.google.android.gm", "Gmail", "Google", "Suspicious login detected on your account from a new device in Pune"))
        assertTrue(AttentionPlanner.isSafetyCritical(n))
        // A14 (DRAFT): relayed; not in Now here, so bundled until open question 2 (always push security alerts) is decided.
        assertEquals(RelayKind.BUNDLE, decide(n, known = false, cat = "email").kind)
        assertEquals(RelayKind.BUNDLE, decide(n, known = false, cat = "email", mode = AttentionMode.SLEEP).kind)
    }

    // I ---------------------------------------------------------------- unknown "URGENT" phishing
    @Test fun i_unknownUrgent_neverAlertsOnWordingAlone() {
        val n = run(whatsapp("+91 90000 00002", "URGENT: your account is blocked. Click http://example.test to restore now"))
        assertTrue(Reason.URGENT_WORDING in n.reasonCodes)
        assertNotEquals(AttentionBucket.NOW, bucket(n, known = false))
        assertNotEquals(RelayKind.ALERT, decide(n, known = false).kind)
    }

    // J ---------------------------------------------------------------- promotion
    @Test fun j_promotion_noInstance_counted() {
        val promo = run(app("in.amazon.mShop.android.shopping", "Amazon", "Sale", "Up to 70% off. Shop now!"))
        assertTrue(Reason.PROMOTIONAL in promo.reasonCodes)
        assertEquals(Transition.NONE, Instances.decide(null, promo, now))
        assertEquals(RelayKind.BUNDLE, decide(promo, known = false, cat = "promo").kind)
        assertEquals("A14: relayed, quietly", RelayKind.BUNDLE, decide(promo, known = false, cat = "promo", pull = false).kind)
    }

    // K ---------------------------------------------------------------- spam link
    @Test fun k_spamLink_countedNotAlerted_wordingUnchanged() {
        val n = run(app(sms, "Messages", "VK-REWRDS", "Congratulations! You have won a reward. Claim at http://example.test/claim"))
        assertNotEquals(RelayKind.ALERT, decide(n, known = false).kind)
        assertNull(bucket(n, known = false)?.takeIf { it == AttentionBucket.NOW })
    }

    // L ---------------------------------------------------------------- missed call (E3)
    @Test fun l_missedCall_joinsThePersonsThread_relayUnchanged() {
        val callMe = run(whatsapp("Dad", "Call me"))
        val missed = note(level = PriorityLevel.NORMAL, space = Category.PERSONAL, minutesAgo = 1, title = "Dad", text = "Missed voice call", app = "WhatsApp", pkg = wa, sender = "Dad")
        assertEquals(ThreadResolver.threadId(callMe), ThreadResolver.threadId(missed))
        assertEquals(RelayKind.KEEP_ON_PHONE, decide(missed, known = true, cat = "missed_call").kind)
        assertEquals(RelayKind.BUNDLE, decide(missed, known = true, cat = "missed_call", missedCalls = true).kind)
        assertEquals(RelayKind.ALERT, decide(missed, known = true, cat = "missed_call", missedCalls = true, rules = listOf(prioritizePerson("Dad"))).kind)
        assertEquals("a ringing call never leaves the phone", RelayKind.KEEP_ON_PHONE,
            decide(missed.copy(text = "Incoming voice call"), known = true, cat = "call", missedCalls = true).kind)
    }

    // M ---------------------------------------------------------------- appointment
    @Test fun m_appointment_isRelayedA14() {
        val n = run(app("com.google.android.calendar", "Calendar", "Dentist", "Tomorrow 10:00 – 10:30"))
        assertEquals(Category.CALENDAR, n.category)
        assertEquals(RelayKind.BUNDLE, decide(n, known = false, cat = "event").kind)
    }

    // N ---------------------------------------------------------------- work assignment
    @Test fun n_workAssignment_isUsefulNotAnInterruption() {
        val n = run(app("com.atlassian.android.jira.core", "Jira", "RIYO-12 assigned to you", "Please review the pull request by EOD"))
        assertEquals(Category.WORK, n.category)
        assertNotEquals(RelayKind.ALERT, decide(n, known = false, cat = null).kind)
        assertNotEquals(AttentionBucket.NOW, bucket(n, known = false))
    }

    // O ---------------------------------------------------------------- likes
    @Test fun o_socialLikes_areQuiet() {
        val n = run(app("com.instagram.android", "Instagram", "Instagram", "neha and 14 others liked your photo."))
        assertEquals(PriorityLevel.NOISE, n.level)
        assertEquals(RelayKind.BUNDLE, decide(n, known = false, cat = "social").kind)
        assertEquals("A14: relayed, quietly", RelayKind.BUNDLE, decide(n, known = false, cat = "social", pull = false).kind)
    }

    // P ---------------------------------------------------------------- payment made
    @Test fun p_payment_isMoney_relayedA14() {
        val n = run(app(sms, "Messages", "SBI", "Your A/c XX4521 is debited by Rs.45,000.00 on 30-09-26. Not you? Call 1800 111 109."))
        assertEquals(Category.FINANCE, n.category)
        // A14 (DRAFT): money is relayed; Riyo has it in Now, so the copy alerts ("important items are pushed").
        assertEquals(RelayKind.ALERT, decide(n, known = false).kind)
    }

    // Q ---------------------------------------------------------------- UPI collect request
    @Test fun q_upiRequest_isMoney_inNow_pushedA14() {
        val n = run(app("com.google.android.apps.nbu.paisa.user", "Google Pay", "Payment request", "Ravi is requesting Rs.500 from you. Approve only if you expected it."))
        assertEquals(Category.FINANCE, n.category)
        // A14 (DRAFT): money is relayed; a UPI request is in Now, so the copy alerts.
        assertEquals(RelayKind.ALERT, decide(n, known = false, cat = null).kind)
    }

    // R ---------------------------------------------------------------- refund
    @Test fun r_refund_settlesQuietly() {
        val n = run(app("in.amazon.mShop.android.shopping", "Amazon", "Refund issued", "Refund of Rs.1,299 for order #403-1234567-1234567 has been credited to your card"))
        assertNotEquals(RelayKind.ALERT, decide(n, known = false, cat = null).kind)
        assertNotEquals(AttentionBucket.NOW, bucket(n, known = false))
    }

    // S ---------------------------------------------------------------- regression: nothing changes without a KNOWN reach
    @Test fun s_ordinaryItems_planIdenticallyWithOrWithoutKnown() {
        val items = listOf(run(whatsapp("Dad", "Good morning")), run(group("Family", "Dinner at 8", from = "Ravi")),
            run(app(sms, "Messages", "SBI", "Your A/c XX4521 is debited by Rs.450.00")), run(app("com.instagram.android", "Instagram", "Instagram", "neha liked your photo")))
        val without = AttentionPlanner.planWithGuard(items, now, zone)
        val with = AttentionPlanner.planWithGuard(items, now, zone, known = { true })
        assertEquals(without.buckets.mapValues { it.value.map { n -> n.id } }, with.buckets.mapValues { it.value.map { n -> n.id } })
        assertTrue(with.reached.isEmpty())
    }

    // T ---------------------------------------------------------------- renewal due
    @Test fun t_renewalDue_isAnObligation_leftOnThePhone() {
        val n = run(app(sms, "Messages", "VM-HDFCEG", "Your HDFC ERGO motor policy renewal is due. Renew by 11 Oct 2026. Premium Rs.4,500."))
        assertTrue(Reason.BILL_DUE in n.reasonCodes)
        assertFalse(Reason.PROMOTIONAL in n.reasonCodes)
        assertEquals("A14 §2.8: a bill stays until OD-1", RelayKind.KEEP_ON_PHONE, decide(n, known = false).kind)
    }

    // U ---------------------------------------------------------------- Android 15 hidden content
    @Test fun u_hiddenContent_isUnknownAndProtected() {
        val n = run(whatsapp("WhatsApp", "Sensitive notification content hidden", sender = null))
        assertEquals(EntityKind.UNKNOWN, Senders.kind(n))
        assertFalse(Reason.REACH_OUT_ASK in n.reasonCodes)
        // Signed A14 §2.2(b), OWNER-A14-APPHIDDEN-1015: kept when Android's own signal says it hid the content.
        assertEquals("Android-hidden content stays on the phone", RelayKind.KEEP_ON_PHONE, decide(n, known = true, hidden = true).kind)
    }

    // V ---------------------------------------------------------------- Riyo cannot notify
    @Test fun v_riyoCannotNotify_leavesEverything() {
        val callMe = run(whatsapp("Dad", "Call me"))
        assertEquals(RelayKind.KEEP_ON_PHONE, decide(callMe, known = true, canNotify = false).kind)
    }

    // W, X, Z ------------------------------------------------------------ listener down, reconnect, late arrival
    @Test fun wxz_lateOrBackfilledReachOut_neverPings_andDerivationIsStable() {
        val callMe = run(whatsapp("Dad", "Call me"))
        assertEquals(RelayKind.BUNDLE, decide(callMe, known = true, at = now + 20 * MIN).kind)
        val rows = listOf(run(whatsapp("Dad", "Hey")), run(whatsapp("Dad", "Busy?")), run(whatsapp("Dad", "Lunch?")))
        assertEquals(CommunicationThreads.persistentIds(rows) { true }, CommunicationThreads.persistentIds(rows.reversed()) { true })
    }

    // Y ---------------------------------------------------------------- duplicate
    @Test fun y_duplicateWords_countOnce() {
        val rows = listOf(run(whatsapp("Dad", "Call me")), run(whatsapp("Dad", "Call me")), run(whatsapp("Dad", "call me")))
        assertEquals(1, CommunicationThreads.persistenceWindow(rows).size)
        assertTrue(CommunicationThreads.persistentIds(rows) { true }.isEmpty())
    }
}
