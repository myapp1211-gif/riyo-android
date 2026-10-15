package com.riyo.app.domain.engine

import com.riyo.app.domain.behaviour.HoldProtection
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.ShadeReaction

/*
 * RIYO RELAY — delegated delivery (Contract v4, Decision 1). For apps the user explicitly enabled (off by default per
 * app), Riyo may present a notification instead of the original: at most one visible presentation per instance, posted
 * and confirmed before the original is cleared, never re-posted for the same instance. It is not Riyo speaking.
 *
 *   KEEP_ON_PHONE    not relayed; the original stays (and the reason says why)
 *   ALERT            what Riyo surfaces as NOW, at the safety floor, or anything on your priority list (1-B)
 *   BUNDLE           everything else that is relayed: one quiet line per app
 *   ALREADY_RELAYED  the app re-posted something Riyo already presented: the copy goes, nothing new is posted
 *
 * Kept-quiet items and promotions are never relayed, except in Pull mode (Contract V4 Decision 1-A, owner 2026-10-05), where
 * every app but the exceptions is covered and they are counted on Riyo's dashboard. Safety is decided before anything chosen or learned.
 */

enum class RelayKind { KEEP_ON_PHONE, ALERT, BUNDLE, ALREADY_RELAYED }

data class RelayDecision(val kind: RelayKind, val reason: String)

/** Everything the decision needs besides the notification. */
data class RelayContext(
    /** Apps the user enabled for relay ("Straight to Riyo"). Ignored in [pullMode]. */
    val apps: Set<String>,
    /** Missed calls may be relayed (never incoming or ongoing calls). */
    val missedCalls: Boolean,
    /** Riyo can post its own notifications (permission granted, relay channels not blocked). */
    val canNotify: Boolean,
    val mode: AttentionMode,
    val rules: List<Rule>,
    /** Android's category for the original, and whether it is ongoing (a call in progress, a timer…). */
    val androidCategory: String?,
    val ongoing: Boolean,
    /** Another item still showing under the same Android notification is protected (a code in the same chat). */
    val sharesWithProtected: Boolean = false,
    /** Riyo surfaces this item as NOW right now (the attention planner and the mode agree). */
    val surfacedNow: Boolean = false,
    /** This instance was already presented by a relay (posted, or posted and removed). */
    val alreadyRelayed: Boolean = false,
    /** ALERTs already sent this hour, and when this chat last alerted (for the limits). */
    val alertsThisHour: Int = 0,
    val lastAlertForChatAt: Long? = null,
    val now: Long = System.currentTimeMillis(),
    /** Contract V4 Decision 1-A: Pull mode relays every app except [pullExceptions], and counts kept-quiet items too. */
    val pullMode: Boolean = false,
    val pullExceptions: Set<String> = emptySet(),
    /**
     * DIO V1 (DD-3): the sender is KNOWN (a saved contact with recognition on, or an explicit rule; `Known.of`). Computed,
     * never stored. False = unknown or undefined, which only narrows what may alert (U-a).
     */
    val senderKnown: Boolean = false,
) {
    fun covers(pkg: String): Boolean = if (pullMode) pkg !in pullExceptions else pkg in apps
}

object RelayPolicy {
    const val ALERTS_PER_HOUR = 12
    const val CHAT_ALERT_GAP_MS = 5 * 60_000L
    /** Something that arrived longer ago than this never pings: it bundles. */
    const val STALE_ALERT_MS = 15 * 60_000L

    private val MISSED = Regex("""(?i)\bmissed (voice |video )?call""")
    /** Belt and braces for codes the extractor missed: keeping something on the phone is always safe. */
    private val CODE = Regex("""(?i)\b(otp|one[- ]time|verification|security|login|sign[- ]?in|passcode|code)\b.{0,40}?\b\d{3}[- ]?\d{3,4}\b|\b\d{3}[- ]?\d{3,4}\b.{0,30}?\b(otp|code)\b""")

    /** DIO V1, E3: the title is the call wording itself ("Missed voice call", "Incoming call"), not a person's name. */
    fun isCallWording(title: String): Boolean = MISSED.containsMatchIn(title) || CALL_WORDS.containsMatchIn(title)
    private val CALL_WORDS = Regex("""(?i)\b(incoming|outgoing|ongoing|missed|declined|rejected|unanswered)\b.*\bcall\b|\bcall (ended|missed|declined)\b""")

    fun isMissedCall(n: RiyoNotification, androidCategory: String?): Boolean =
        androidCategory == "missed_call" || (androidCategory == "call" && MISSED.containsMatchIn(n.title + " " + n.text)) ||
            MISSED.containsMatchIn(n.title)

    /** A Prioritize rule for this person, chat or app. The rules are the priority list; there is no second list. */
    fun isPriority(n: RiyoNotification, rules: List<Rule>): Boolean =
        // The most specific matching rule decides: a muted sender inside a prioritized app is not a priority. Moving to a
        // Space only files it; on a tie, Prioritize wins.
        rules.filter { it.action != RuleAction.MOVE_TO_SPACE && it.matches(n.packageName, n.sender, n.category, n.spaceId, n.conversation?.name) }
            .let { m -> val top = m.maxOfOrNull { it.specificity }; m.any { it.specificity == top && it.action == RuleAction.PRIORITIZE } }

    /** Kept quiet: noise, routine non-conversation updates, promotions. Never relayed (they wait in Riyo). */
    fun isQuiet(n: RiyoNotification): Boolean =
        n.level == PriorityLevel.NOISE || (n.level == PriorityLevel.LOW && n.conversation == null) || Reason.PROMOTIONAL in n.reasonCodes

    /** At the safety floor: a possible fraud, a failed payment, an account-security alert. */
    fun atSafetyFloor(n: RiyoNotification): Boolean = Reason.SAFETY_FLOOR in n.reasonCodes || AttentionPlanner.isSafetyCritical(n)

    fun decide(n: RiyoNotification, c: RelayContext): RelayDecision {
        // Relay is per app, and off unless the user enabled this app (or Pull mode covers it, Decision 1-A).
        if (!c.covers(n.packageName)) return keep(if (c.pullMode) "left alone (Pull mode exception)" else "relay is off for this app")
        if (n.isDemo) return keep("a sample")
        // A call ringing or in progress always stays on the phone. No setting changes this.
        val missed = isMissedCall(n, c.androidCategory)
        if (c.androidCategory == "call" && !missed) return keep("a call")
        if (c.ongoing) return keep("ongoing (a call, timer or something in progress)")
        if (missed && !c.missedCalls) return keep("a missed call (you keep calls on the phone)")
        // What always stays: codes, money, security, alarms, reminders, calendar, anything you pinned. DIO V1 A13: a missed
        // call is outside only the call protection (Android's "call" category); every other protection still applies.
        val holdCategory = if (missed && c.androidCategory == "call") null else c.androidCategory
        if (HoldProtection.isProtected(n, holdCategory) || CODE.containsMatchIn(n.title + " " + n.text)) return keep("protected (code, money, security, alarm or pinned)")
        if (c.sharesWithProtected) return keep("shares its notification with something protected")
        // Never remove what Riyo can't present.
        if (!c.canNotify) return keep("Riyo can't notify you right now")
        // The same instance is never presented twice.
        if (c.alreadyRelayed || n.reaction == ShadeReaction.RELAYED_BY_RIYO) return RelayDecision(RelayKind.ALREADY_RELAYED, "already presented by Riyo")
        // Your priority list always alerts (owner 2026-10-05): whatever Riyo judges, in any mode including Sleep, chatter
        // too, past the hourly budget and however late it reached Riyo. Still one alert per chat; later ones update it silently.
        // A priority app's ads are still ads (owner 2026-10-05): they are counted, not alerted.
        if (isPriority(n, c.rules) && Reason.PROMOTIONAL !in n.reasonCodes) {
            val recentForChat = c.lastAlertForChatAt?.let { c.now - it < CHAT_ALERT_GAP_MS } == true
            return if (recentForChat) RelayDecision(RelayKind.BUNDLE, "your priority: added to its alert") else RelayDecision(RelayKind.ALERT, "your priority")
        }
        // Kept quiet (and promotions): never relayed, except in Pull mode, where they are counted on the dashboard (1-A).
        if (!missed && isQuiet(n)) return if (c.pullMode) RelayDecision(RelayKind.BUNDLE, "kept quiet: counted on the dashboard") else keep("kept quiet: never relayed")

        // ALERT only for what Riyo surfaces as NOW, or at the safety floor.
        if (c.surfacedNow || atSafetyFloor(n)) {
            // DIO V1 narrow ceiling (DD-3, U-a): a human sender Riyo does not know never reaches an alert on urgent wording,
            // a reach-out, a mention or persistence alone. Safety-floor items and your priority rules were decided above.
            if (c.surfacedNow && !atSafetyFloor(n) && !c.senderKnown && Senders.kind(n).isPeople) {
                if (urgencyWasDecisive(n)) return RelayDecision(RelayKind.BUNDLE, "urgent wording from someone Riyo doesn't know: counted, not alerted")
                if (!n.needsAttention && REACH_CODES.any { it in n.reasonCodes }) return RelayDecision(RelayKind.BUNDLE, "a reach-out or mention from someone Riyo doesn't know: counted, not alerted")
            }
            if (c.now - n.postedAt > STALE_ALERT_MS) return RelayDecision(RelayKind.BUNDLE, "arrived a while ago")
            val recentForChat = c.lastAlertForChatAt?.let { c.now - it < CHAT_ALERT_GAP_MS } == true
            if (recentForChat) return RelayDecision(RelayKind.BUNDLE, "already alerted for this chat a moment ago")
            if (c.alertsThisHour >= ALERTS_PER_HOUR) return RelayDecision(RelayKind.BUNDLE, "enough alerts this hour; bundled")
            return RelayDecision(RelayKind.ALERT, if (c.surfacedNow) "in Now" else "at the safety floor")
        }
        return RelayDecision(RelayKind.BUNDLE, if (n.conversation?.isGroup == true) "a group chat" else "bundled with this app")
    }

    /** DIO V1 reach signals (DD-1, DD-2); THREAD_PERSISTENT is reserved and never stored, listed for completeness. */
    private val REACH_CODES = setOf(Reason.REACH_OUT_ASK, Reason.MENTIONED_YOU, Reason.THREAD_PERSISTENT)

    /**
     * U-a: the item is CRITICAL (the only level that is Now by itself) only because of its urgent wording: without those
     * points it would not have reached the CRITICAL band. Event-driven Now reasons (obligations, plan changes, rides, UPI
     * requests) are not "urgency alone" and are untouched.
     */
    fun urgencyWasDecisive(n: RiyoNotification): Boolean =
        Reason.URGENT_WORDING in n.reasonCodes && n.level == PriorityLevel.CRITICAL &&
            PriorityLevel.fromScore(n.score - RuleBasedPriorityEngine.URGENT_POINTS) != PriorityLevel.CRITICAL

    private fun keep(why: String) = RelayDecision(RelayKind.KEEP_ON_PHONE, why)
}
