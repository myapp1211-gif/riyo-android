package com.riyo.app.domain.engine

import com.riyo.app.domain.behaviour.HoldProtection
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.ShadeReaction

/*
 * RIYO RELAY — the decision for one arriving notification (docs/RIYO_RELAY_ALGORITHM.md §2, §7). Pure.
 * Safety is decided before anything chosen or learned; Riyo removes an original only if it can tell you.
 * The relay changes where a notification is shown, never how Riyo ranks it.
 */

enum class RelayKind { KEEP_ON_PHONE, ALERT, BUNDLE, QUIET }

data class RelayDecision(val kind: RelayKind, val reason: String)

/** Everything the decision needs besides the notification. */
data class RelayContext(
    /** Relay every app (except the never-relayed ones). */
    val relayAll: Boolean,
    /** Apps relayed by your choice ("Straight to Riyo"). */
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
    /** Another item still showing under the same Android notification is protected (a code in the same chat): cancelling would take it too. */
    val sharesWithProtected: Boolean = false,
    /** ALERTs already sent this hour, and when this chat last alerted (for the limits). */
    val alertsThisHour: Int = 0,
    val lastAlertForChatAt: Long? = null,
    val now: Long = System.currentTimeMillis(),
)

object RelayPolicy {
    const val ALERTS_PER_HOUR = 12
    const val CHAT_ALERT_GAP_MS = 5 * 60_000L
    /** Something that arrived longer ago than this (found when Riyo reconnects, or an app you just sent to Riyo) never pings: it bundles. */
    const val STALE_ALERT_MS = 15 * 60_000L

    private val MISSED = Regex("""(?i)\bmissed (voice |video )?call""")
    /** Belt and braces for codes the extractor missed: keeping something on the phone is always safe. */
    private val CODE = Regex("""(?i)\b(otp|one[- ]time|verification|security|login|sign[- ]?in|passcode|code)\b.{0,40}?\b\d{3}[- ]?\d{3,4}\b|\b\d{3}[- ]?\d{3,4}\b.{0,30}?\b(otp|code)\b""")
    private val MENTION = Regex("""(?i)\b(mentioned you|@you)\b""")

    fun isMissedCall(n: RiyoNotification, androidCategory: String?): Boolean =
        androidCategory == "missed_call" || (androidCategory == "call" && MISSED.containsMatchIn(n.title + " " + n.text)) ||
            MISSED.containsMatchIn(n.title)

    /** A Prioritize rule for this person, chat or app. The rules are the priority list; there is no second list. */
    fun isPriority(n: RiyoNotification, rules: List<Rule>): Boolean = rules.any {
        it.action == RuleAction.PRIORITIZE && it.matches(n.packageName, n.sender, n.category, n.spaceId, n.conversation?.name)
    }

    fun decide(n: RiyoNotification, c: RelayContext): RelayDecision {
        // R0: relay is off for this app.
        if (!c.relayAll && n.packageName !in c.apps) return keep("relay is off for this app")
        // R4: Riyo's own data and samples are never relayed.
        if (n.isDemo) return keep("a sample")
        // R1c: a call ringing or in progress always stays on the phone. No setting changes this.
        val missed = isMissedCall(n, c.androidCategory)
        if (c.androidCategory == "call" && !missed) return keep("a call")
        if (c.ongoing) return keep("ongoing (a call, timer or something in progress)")
        // R1m: missed calls only with your yes.
        if (missed && !c.missedCalls) return keep("a missed call (you keep calls on the phone)")
        // R1: safety floor: codes, money, security, alarms, reminders, calendar, anything you pinned.
        if (!missed && (HoldProtection.isProtected(n, c.androidCategory) || CODE.containsMatchIn(n.title + " " + n.text))) return keep("protected (code, money, security, alarm or pinned)")
        if (c.sharesWithProtected) return keep("shares its notification with something protected")
        // R2: never remove what Riyo can't tell you about.
        if (!c.canNotify) return keep("Riyo can't notify you right now")
        // Already in Riyo (relayed, seen or tidied before): an app re-posting it is taken away again, silently. No second ping.
        if (n.reaction == ShadeReaction.RELAYED_BY_RIYO || n.reaction == ShadeReaction.SEEN_IN_APP || n.reaction == ShadeReaction.CLEARED_BY_RIYO)
            return RelayDecision(RelayKind.QUIET, "already in Riyo")

        // RELAY: how loudly.
        val priority = isPriority(n, c.rules)
        val mentioned = MENTION.containsMatchIn(n.text)
        val group = n.conversation?.isGroup == true
        val urgent = n.level == PriorityLevel.CRITICAL || (n.level == PriorityLevel.IMPORTANT && !group) || (missed && priority)
        val wantsAlert = when (c.mode) {
            AttentionMode.SLEEP -> n.level == PriorityLevel.CRITICAL
            AttentionMode.FOCUS -> priority || n.level == PriorityLevel.CRITICAL
            else -> priority || urgent || (group && mentioned)
        }
        if (wantsAlert) {
            // Limits: one alert per chat per 5 minutes (later ones update it quietly), 12 an hour overall.
            if (c.now - n.postedAt > STALE_ALERT_MS) return RelayDecision(RelayKind.BUNDLE, "arrived a while ago")
            val recentForChat = c.lastAlertForChatAt?.let { c.now - it < CHAT_ALERT_GAP_MS } == true
            if (recentForChat) return RelayDecision(RelayKind.BUNDLE, "already alerted for this chat a moment ago")
            if (c.alertsThisHour >= ALERTS_PER_HOUR) return RelayDecision(RelayKind.BUNDLE, "enough alerts this hour; bundled")
            return RelayDecision(RelayKind.ALERT, when {
                priority -> "a priority person or chat"
                group && mentioned -> "you were mentioned"
                else -> "needs you now"
            })
        }
        if (!missed && isQuiet(n)) {
            return RelayDecision(RelayKind.QUIET, "low priority: waits in Riyo and the evening summary")
        }
        return RelayDecision(RelayKind.BUNDLE, if (group) "a group chat" else "bundled with this app")
    }

    /** Noise and routine non-conversation updates: no Riyo notification; they wait in Riyo and the summary. */
    fun isQuiet(n: RiyoNotification): Boolean =
        n.level == PriorityLevel.NOISE || (n.level == PriorityLevel.LOW && n.conversation == null)

    private fun keep(why: String) = RelayDecision(RelayKind.KEEP_ON_PHONE, why)
}
