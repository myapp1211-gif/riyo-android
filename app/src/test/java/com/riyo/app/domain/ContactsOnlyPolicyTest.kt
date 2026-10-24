package com.riyo.app.domain

import com.riyo.app.domain.engine.RelayAction
import com.riyo.app.domain.engine.RelayContext
import com.riyo.app.domain.engine.RelayDecision
import com.riyo.app.domain.engine.RelayKind
import com.riyo.app.domain.engine.RelayPolicy
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ExtractedEvent
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A19 "Contacts only" (clauses A19-4..A19-6), C-1..C-12, C-21..C-26, C-28..C-33. Synthetic names only ("Test Person A").
 * Governing principle: Riyo may hold a message back; it never loses one, never alerts a person it cannot match, and every
 * existing A14 keep rule is decided BEFORE the mode.
 */
class ContactsOnlyPolicyTest {
    private val now = 1_800_000_000_000L
    private val wa = "com.whatsapp"

    private fun n(
        sender: String? = "Test Person A", title: String = sender ?: "Test", text: String = "Are we still on for dinner?",
        level: PriorityLevel = PriorityLevel.NORMAL, group: Boolean = false, pkg: String = wa, at: Long = now - 30_000L,
        codes: Set<Reason> = emptySet(), event: ExtractedEvent? = null, id: Long = 1,
    ) = RiyoNotification(id, "k$id", pkg, "WhatsApp", title, text, sender, at, Category.PERSONAL, 50, level, emptyList(),
        isRead = false, isPinned = false, feedback = 0, isDemo = false, isGroupConversation = group, reasonCodes = codes, event = event)

    private fun ctx(
        on: Boolean = true, allowed: Boolean = false, cat: String? = "msg", ongoing: Boolean = false, now0: Boolean = false,
        alerts: Int = 0, lastForChat: Long? = null, rules: List<Rule> = emptyList(), actions: List<RelayAction> = emptyList(),
        canNotify: Boolean = true, before: Boolean = false, callStyle: Boolean = false, hidden: Boolean = false,
        nonClearable: Boolean = false, foreground: Boolean = false, media: Boolean = false, progress: Boolean = false, fullScreen: Boolean = false,
        shares: Boolean = false, already: Boolean = false,
    ) = RelayContext(
        relayOff = emptySet(), missedCalls = true, canNotify = canNotify, mode = AttentionMode.NORMAL, rules = rules, androidCategory = cat,
        ongoing = ongoing, sharesWithProtected = shares, surfacedNow = now0, alreadyRelayed = already, alertsThisHour = alerts, lastAlertForChatAt = lastForChat,
        now = now, nonClearable = nonClearable, foregroundService = foreground, postedBeforeRelayOn = before, actions = actions, contentHidden = hidden,
        callStyle = callStyle, fullScreenIntent = fullScreen, media = media, progress = progress,
        contactsOnly = on, senderAllowed = allowed,
    )

    private fun d(n: RiyoNotification, c: RelayContext): RelayDecision = RelayPolicy.decide(n, c)
    private fun kind(n: RiyoNotification, c: RelayContext) = d(n, c).kind
    private fun rule(scope: RuleScope, action: RuleAction, sender: String? = null, pkg: String? = wa) =
        Rule(scope = scope, action = action, packageName = pkg, sender = sender)

    // ---- policy matrix ----

    @Test fun c1_allowedDirectMessage_alerts_evenWhenNotNow() {
        val r = d(n(), ctx(allowed = true, now0 = false))
        assertEquals(RelayKind.ALERT, r.kind)
        assertEquals(RelayPolicy.CLAUSE_CONTACTS_ALLOWED, r.clause)
    }

    @Test fun c2_nonAllowedMessage_isHeld_notLost() {
        val r = d(n(), ctx(allowed = false, now0 = true))
        assertEquals(RelayKind.BUNDLE, r.kind)
        assertEquals(RelayPolicy.CONTACTS_ONLY_HELD, r.reason)
        assertFalse("a held message is never an ALERT, and nothing here deletes it", r.kind == RelayKind.ALERT || r.kind == RelayKind.KEEP_ON_PHONE)
    }

    @Test fun c3_modeOff_behavesExactlyAsBefore() {
        val corpus = listOf(n(), n(level = PriorityLevel.IMPORTANT), n(level = PriorityLevel.NOISE), n(group = true, title = "Test Group"),
            n(sender = null, title = "Sale", level = PriorityLevel.LOW), n(codes = setOf(Reason.PROMOTIONAL)), n(at = now - 20 * 60_000L))
        val contexts = listOf(ctx(on = false), ctx(on = false, now0 = true), ctx(on = false, now0 = true, lastForChat = now - 60_000L),
            ctx(on = false, now0 = true, alerts = RelayPolicy.ALERTS_PER_HOUR), ctx(on = false, cat = "missed_call"), ctx(on = false, cat = "reminder"))
        for (note in corpus) for (c in contexts) {
            val base = RelayPolicy.decide(note, c.copy(senderAllowed = false))
            assertEquals("allowed flag is inert with the mode off", base, RelayPolicy.decide(note, c.copy(senderAllowed = true)))
        }
        assertEquals(RelayKind.BUNDLE, kind(n(), ctx(on = false, allowed = true)))
        assertEquals(RelayKind.ALERT, kind(n(), ctx(on = false, now0 = true)))
    }

    @Test fun c4_everyKeepClassStaysKeep_evenFromAnAllowedPerson() {
        val keep = listOf(
            "call" to (n(text = "Incoming voice call") to ctx(allowed = true, cat = "call")),
            "call style" to (n() to ctx(allowed = true, callStyle = true)),
            "ongoing call" to (n() to ctx(allowed = true, cat = "call", ongoing = true)),
            "alarm" to (n() to ctx(allowed = true, cat = "alarm")),
            "timer" to (n() to ctx(allowed = true, cat = "alarm", ongoing = true)),
            "code" to (n(title = "WhatsApp", sender = null, text = "Your WhatsApp code is 482-913. Don't share it.") to ctx(allowed = true)),
            "system source" to (n(pkg = "android") to ctx(allowed = true)),
            "emergency source" to (n(pkg = "com.google.android.cellbroadcastreceiver") to ctx(allowed = true)),
            "hidden by Android" to (n() to ctx(allowed = true, hidden = true)),
            "safety button" to (n(text = "Approve this payment?") to ctx(allowed = true, actions = listOf(RelayAction("Approve")))),
            "ongoing" to (n() to ctx(allowed = true, ongoing = true)),
            "foreground" to (n() to ctx(allowed = true, foreground = true)),
            "media" to (n() to ctx(allowed = true, media = true)),
            "navigation" to (n() to ctx(allowed = true, cat = "navigation")),
            "download" to (n() to ctx(allowed = true, progress = true)),
            "full screen" to (n() to ctx(allowed = true, fullScreen = true)),
            "non clearable" to (n() to ctx(allowed = true, nonClearable = true)),
            "posted before switch-on" to (n() to ctx(allowed = true, before = true)),
            "cannot notify" to (n() to ctx(allowed = true, canNotify = false)),
            "shares with protected" to (n() to ctx(allowed = true, shares = true)),
        )
        keep.forEach { (name, p) -> assertEquals(name, RelayKind.KEEP_ON_PHONE, kind(p.first, p.second)) }
    }

    @Test fun c4_aBillStaysWhileA14Holds() {
        val bill = n(sender = "Test Power", title = "Test Power", text = "Your electricity bill of Rs 1200 is due on 30 Oct", event = ExtractedEvent(EventType.BILL_DUE, "Bill"))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(bill, ctx(allowed = true)))
    }

    @Test fun c5_financialSecurityAlertsStayAlert_ordinarySpendIsHeld() {
        val bank = "com.snapwork.hdfc"
        val failed = n(sender = "Test Bank", title = "Test Bank", pkg = bank, text = "Payment of Rs 500 failed.", event = ExtractedEvent(EventType.PAYMENT_FAILED, "Payment failed"))
        val c = ctx(allowed = false, lastForChat = now - 10_000L, alerts = RelayPolicy.ALERTS_PER_HOUR)
        assertEquals("no burst suppression, no hourly cap, not on the allowed list", RelayKind.ALERT, kind(failed, c))
        val spend = n(sender = "Test Bank", title = "Test Bank", pkg = bank, text = "Rs 250 spent on your card ending 4321 at Test Shop.", event = ExtractedEvent(EventType.DEBIT, "Rs 250 debited"))
        assertEquals(RelayKind.BUNDLE, kind(spend, ctx(allowed = false)))
    }

    @Test fun c6_promotionsAndNoiseAreHeld_evenFromAnAllowedName() {
        assertEquals(RelayKind.BUNDLE, kind(n(codes = setOf(Reason.PROMOTIONAL)), ctx(allowed = true)))
        assertEquals(RelayKind.BUNDLE, kind(n(level = PriorityLevel.NOISE, sender = "Test Shop"), ctx(allowed = false)))
    }

    @Test fun c7_orderGuard_theModeNeverTurnsAKeepIntoAMove() {
        val notes = listOf(n(), n(group = true, title = "Test Group"), n(sender = null, title = "Test"), n(level = PriorityLevel.CRITICAL),
            n(text = "Missed voice call"), n(title = "Missed voice call", sender = null), n(pkg = "android"), n(codes = setOf(Reason.PROMOTIONAL)))
        val cats = listOf("msg", "call", "missed_call", "alarm", "reminder", "event", "navigation", "progress", "transport", null)
        var checked = 0
        for (note in notes) for (cat in cats) for (allowed in listOf(false, true)) for (now0 in listOf(false, true))
            for (flag in 0 until 32) {
                val base = ctx(on = false, allowed = allowed, cat = cat, now0 = now0, ongoing = flag and 1 != 0, nonClearable = flag and 2 != 0,
                    foreground = flag and 4 != 0, hidden = flag and 8 != 0, canNotify = flag and 16 == 0)
                val without = RelayPolicy.decide(note, base)
                val with = RelayPolicy.decide(note, base.copy(contactsOnly = true))
                if (without.kind == RelayKind.KEEP_ON_PHONE) assertEquals("keep stays keep: $note $cat $flag", RelayKind.KEEP_ON_PHONE, with.kind)
                if (without.kind == RelayKind.ALREADY_RELAYED) assertEquals(RelayKind.ALREADY_RELAYED, with.kind)
                checked++
            }
        assertTrue(checked > 5000)
    }

    @Test fun c7b_anAlreadyRelayedInstance_isStillAlreadyRelayed_underTheMode() {
        assertEquals(RelayKind.ALREADY_RELAYED, kind(n(), ctx(allowed = true, already = true)))
        assertEquals(RelayKind.ALREADY_RELAYED, kind(n(), ctx(allowed = false, already = true, cat = "reminder")))
    }

    // ---- groups, matching, fail closed ----

    @Test fun c8_groupWithReadableAllowedWriter_alerts() {
        assertEquals(RelayKind.ALERT, kind(n(group = true, title = "Test Group", sender = "Test Person A"), ctx(allowed = true)))
    }

    @Test fun c9_groupWithReadableWriterNotAllowed_isHeld() {
        assertEquals(RelayKind.BUNDLE, kind(n(group = true, title = "Test Group", sender = "Test Person B"), ctx(allowed = false)))
    }

    @Test fun c10_groupWhereTheAppShowsOnlyTheGroupTitle_isHeld_evenIfTheCallerSaysAllowed() {
        // The listener falls back to the title as the sender when no writer is readable: sender == group title.
        assertEquals(RelayKind.BUNDLE, kind(n(group = true, title = "Test Group", sender = "Test Group"), ctx(allowed = true)))
        assertEquals(RelayKind.BUNDLE, kind(n(group = true, title = "Test Group", sender = null), ctx(allowed = true)))
        assertEquals(RelayKind.BUNDLE, kind(n(group = true, title = "Test Group (3 messages)", sender = "test group"), ctx(allowed = true)))
    }

    @Test fun c11_aGroupTitledLikeAnAllowedPerson_isNotAContact() {
        assertEquals(RelayKind.BUNDLE, kind(n(group = true, title = "Test Person A", sender = "Test Person A"), ctx(allowed = true)))
        assertEquals(RelayKind.BUNDLE, kind(n(group = true, title = "Test Person A", sender = null), ctx(allowed = true)))
    }

    @Test fun c12_blankOrMissingSender_isHeld() {
        assertEquals(RelayKind.BUNDLE, kind(n(sender = null, title = "Test"), ctx(allowed = true)))
        assertEquals(RelayKind.BUNDLE, kind(n(sender = "  ", title = "Test"), ctx(allowed = true)))
        assertFalse(RelayPolicy.senderReadable(n(sender = null)))
        assertTrue(RelayPolicy.senderReadable(n()))
        assertTrue(RelayPolicy.senderReadable(n(group = true, title = "Test Group", sender = "Test Person A")))
        assertFalse(RelayPolicy.senderReadable(n(group = true, title = "Test Group", sender = "Test Group")))
    }

    // ---- priority list, mute ----

    @Test fun c21_aPriorityPerson_notOnTheAllowedList_stillAlerts() {
        val bySender = listOf(rule(RuleScope.SENDER, RuleAction.PRIORITIZE, "Test Person B"))
        assertEquals(RelayKind.ALERT, kind(n(sender = "Test Person B"), ctx(allowed = false, rules = bySender)))
        val byChat = listOf(rule(RuleScope.CONVERSATION, RuleAction.PRIORITIZE, "Test Group"))
        assertEquals(RelayKind.ALERT, kind(n(group = true, title = "Test Group", sender = "Test Person C"), ctx(allowed = false, rules = byChat)))
    }

    @Test fun c22_aPriorityRuleOnAnApp_isHeldWhileOn_alertsAgainWhenOff() {
        val app = listOf(rule(RuleScope.APP, RuleAction.PRIORITIZE))
        val r = d(n(sender = "Test Person B"), ctx(allowed = false, rules = app))
        assertEquals(RelayKind.BUNDLE, r.kind)
        assertEquals(RelayPolicy.CONTACTS_ONLY_HELD, r.reason)
        assertEquals(RelayKind.ALERT, kind(n(sender = "Test Person B"), ctx(on = false, rules = app)))
    }

    @Test fun c23_allowedAndMuted_theMuteWins() {
        val muted = listOf(rule(RuleScope.SENDER, RuleAction.MUTE, "Test Person A"))
        val r = d(n(), ctx(allowed = true, rules = muted))
        assertEquals(RelayKind.BUNDLE, r.kind)
        assertEquals(RelayPolicy.CONTACTS_ONLY_HELD, r.reason)
        val quiet = listOf(rule(RuleScope.SENDER, RuleAction.QUIET, "Test Person A"))
        assertEquals(RelayKind.BUNDLE, kind(n(), ctx(allowed = true, rules = quiet)))
        assertEquals("a mute on an unrelated person changes nothing", RelayKind.ALERT, kind(n(), ctx(allowed = true, rules = listOf(rule(RuleScope.SENDER, RuleAction.MUTE, "Test Person Z")))))
        assertTrue(RelayPolicy.mutedPerson(n(), muted))
        assertFalse(RelayPolicy.mutedPerson(n(), emptyList()))
    }

    // ---- alerts and limits ----

    @Test fun c24_noHourlyCapForAllowedPeople_theCapStillAppliesToEverythingElse() {
        for (alerts in listOf(12, 13, 14, 40)) assertEquals(RelayKind.ALERT, kind(n(), ctx(allowed = true, alerts = alerts)))
        assertEquals("everything else unchanged", RelayKind.BUNDLE, kind(n(), ctx(on = false, now0 = true, alerts = RelayPolicy.ALERTS_PER_HOUR)))
    }

    @Test fun c25_perChatGapStays() {
        assertEquals(RelayKind.BUNDLE, kind(n(), ctx(allowed = true, lastForChat = now - 60_000L)))
        assertEquals(RelayKind.ALERT, kind(n(), ctx(allowed = true, lastForChat = now - 6 * 60_000L)))
    }

    @Test fun c26_anAllowedMessageThatReachedRiyoMoreThan15MinutesLate_isHeldAndCounted() {
        val r = d(n(at = now - 16 * 60_000L), ctx(allowed = true))
        assertEquals(RelayKind.BUNDLE, r.kind)
        assertEquals(RelayKind.ALERT, kind(n(at = now - 14 * 60_000L), ctx(allowed = true)))
    }

    @Test fun c28_aRePostedAllowedMessageWithinTheGap_updatesAndDoesNotDuplicate() {
        // The same chat alerted a moment ago: the policy asks for no second alert, the poster updates the first silently.
        assertEquals(RelayKind.BUNDLE, kind(n(text = "edited"), ctx(allowed = true, lastForChat = now - 30_000L)))
    }

    // ---- calls, missed calls, reminders and calendar ----

    @Test fun c29_callsStayWithTheModeOn() {
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(text = "Incoming call"), ctx(allowed = true, cat = "call")))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(sender = null, title = "Test"), ctx(allowed = false, callStyle = true)))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(allowed = true, cat = "call", ongoing = true)))
    }

    @Test fun c30_missedCallsStayForEveryone_whileOn() {
        val missed = n(title = "Missed voice call", sender = null)
        val r = d(missed, ctx(allowed = false, cat = "missed_call"))
        assertEquals(RelayKind.KEEP_ON_PHONE, r.kind)
        assertEquals(RelayPolicy.CLAUSE_CONTACTS_MISSED_CALL, r.clause)
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(title = "Test Person A", text = "Missed voice call"), ctx(allowed = true, cat = "missed_call")))
        assertEquals("mode off: moved by default, as before", RelayKind.BUNDLE, kind(missed, ctx(on = false, cat = "missed_call")))
    }

    @Test fun c32_remindersAndCalendarEventsStay_withTheModeOn() {
        val rem = n(sender = null, title = "Test reminder", text = "Take a break")
        for (cat in listOf("reminder", "event")) {
            val r = d(rem, ctx(allowed = false, cat = cat))
            assertEquals(cat, RelayKind.KEEP_ON_PHONE, r.kind)
            assertEquals(RelayPolicy.CLAUSE_CONTACTS_REMINDER, r.clause)
            assertEquals("with native buttons still KEEP", RelayKind.KEEP_ON_PHONE, kind(rem, ctx(allowed = false, cat = cat, actions = listOf(RelayAction("Snooze")))))
            assertEquals("mode off: a reminder without buttons moves as before", RelayKind.BUNDLE, kind(rem, ctx(on = false, cat = cat)))
        }
    }

    @Test fun c33_alarmAndTimerStay() {
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(sender = null), ctx(cat = "alarm")))
    }

    // ---- Phase 2C conditions (C-72..): insertion point after the fraud-looking and quiet branches ----

    @Test fun c72_allowedNameWithFraudLookingWording_fromAnUnrecognisedSender_staysBundled() {
        val fraud = n(text = "Suspicious activity on your account. Verify now.", event = ExtractedEvent(EventType.SUSPICIOUS, "Security alert"))
        val r = d(fraud, ctx(allowed = true))
        assertEquals("a stranger copying an allowed profile name gets no alert for fraud-looking text", RelayKind.BUNDLE, r.kind)
        assertEquals("kept by the existing rule, not by A19's alert", false, r.clause == RelayPolicy.CLAUSE_CONTACTS_ALLOWED)
    }

    @Test fun c73_allowedNameWithAMuteRule_staysBundled_atTheSameOrdering() {
        val rules = listOf(rule(RuleScope.SENDER, RuleAction.MUTE, "Test Person A"))
        assertEquals(RelayKind.BUNDLE, kind(n(level = PriorityLevel.NORMAL), ctx(allowed = true, rules = rules)))
        assertEquals(RelayKind.BUNDLE, kind(n(level = PriorityLevel.NOISE), ctx(allowed = true, rules = rules)))
    }

    @Test fun c74_aFraudLookingBankMessage_stillAlerts_underTheMode() {
        val bank = n(sender = "Test Bank", title = "Test Bank", pkg = "com.snapwork.hdfc", text = "Suspicious activity detected.", event = ExtractedEvent(EventType.SUSPICIOUS, "Security alert"))
        assertEquals(RelayKind.ALERT, kind(bank, ctx(allowed = false)))
    }

    @Test fun c75_priorityAlertsHoweverLate_anAllowedPersonKeepsTheFifteenMinuteRule() {
        val rules = listOf(rule(RuleScope.SENDER, RuleAction.PRIORITIZE, "Test Person B"))
        assertEquals("priority list: however late it reached Riyo", RelayKind.ALERT, kind(n(sender = "Test Person B", at = now - 3 * 3_600_000L), ctx(rules = rules)))
        assertEquals(RelayKind.BUNDLE, kind(n(at = now - 3 * 3_600_000L), ctx(allowed = true)))
    }
}
