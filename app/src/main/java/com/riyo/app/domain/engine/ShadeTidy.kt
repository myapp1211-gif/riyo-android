package com.riyo.app.domain.engine

import com.riyo.app.domain.behaviour.HoldProtection
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification

/*
 * TIDY THE SHADE — whether Riyo may take an original notification out of the phone's notification
 * shade once it has understood it. Riyo is the intelligence layer, not a second inbox: what it has
 * fully dealt with need not sit in the shade too.
 *
 * Off by default and only ever with the user's switch on. Safety and doubt always win: anything
 * protected (codes, money, security, calls, alarms, pinned), anything that still needs action, an
 * open personal message that matters, or anything Riyo isn't sure about stays.
 *
 * The notification's lifecycle and the event's lifecycle stay separate: dismissing a notification
 * never completes an event, and Riyo's own dismissals are recorded as Riyo's (CLEARED_BY_RIYO), never
 * as the user's or the app's.
 */
enum class Disposition { RETAIN, DISMISS }

object ShadeTidy {
    /** The same test as Home's open asks ([OpenAsks]): a human's direct message asking something, still open. */
    private fun isOpenAsk(n: RiyoNotification): Boolean =
        n.state == AttentionState.OPEN && n.conversation?.kind == com.riyo.app.domain.model.ConversationKind.DIRECT &&
            n.event?.type?.isFinancial != true && Senders.kind(n) == EntityKind.HUMAN && AskDetector.isAsk(n.text)

    /**
     * @param seenInRiyo you opened it in Riyo: the phone's copy has done its job (Riyo keeps it, and keeps it
     * in Attention until you handle it). Protection and needs-action still win.
     */
    fun decide(n: RiyoNotification, thread: EventThread?, enabled: Boolean, androidCategory: String? = null, seenInRiyo: Boolean = false): Disposition {
        if (!enabled) return Disposition.RETAIN
        // Safety first: never codes, money, security, calls/alarms/reminders, or anything you pinned.
        if (HoldProtection.isProtected(n, androidCategory)) return Disposition.RETAIN
        // Something still to do (a problem with an order, a failed payment, a document needed).
        if (thread != null && thread.stages.getOrNull(thread.items.indexOfFirst { it.id == n.id })?.phase?.needsAction == true) return Disposition.RETAIN
        if (EventThreads.stageOf(n)?.phase?.needsAction == true) return Disposition.RETAIN
        // An open request from a person ("can you send…"): Home shows it as one, whatever its level, so it still needs
        // you (session 24 on the OnePlus: "Asha · Open request" stayed on Home while its notification was tidied away).
        if (isOpenAsk(n)) return Disposition.RETAIN
        return when {
            // The real-world event finished (delivered, trip completed, refunded): its notifications have done their job.
            thread?.isSettled == true -> Disposition.DISMISS
            // You opened it in Riyo: no need to see it twice.
            seenInRiyo -> Disposition.DISMISS
            // You marked it handled in Riyo.
            n.state == AttentionState.HANDLED -> Disposition.DISMISS
            // Riyo is confident it is noise (filtered, never a person you hear from).
            n.level == PriorityLevel.NOISE && !n.needsAttention -> Disposition.DISMISS
            // Everything else, including anything uncertain: leave it where it is.
            else -> Disposition.RETAIN
        }
    }
}
