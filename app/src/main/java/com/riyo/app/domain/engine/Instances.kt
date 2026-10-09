package com.riyo.app.domain.engine

import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification

/*
 * ATTENTION INSTANCES — Contract v4 Decision 4. For a new signal on a thread (a conversation, or one real-world event):
 *
 *   1. If the current instance has ended, or has any disposition (explicit or passive), the signal starts a NEW instance.
 *   2. Otherwise, a MEANINGFUL transition starts a new instance; the old one ends as Superseded.
 *   3. Otherwise it updates IN PLACE: content, count, time. No new alert and no re-relay.
 *
 * Meaningful: (a) an event entering a time-critical or action-required stage, (b) FAILED or CANCELLED, (c) the priority
 * class rising to a higher band or the safety floor, (d) a new, distinct ask. (e) Amount and deadline, decided as OD-1
 * (2026-10-04): an amount change, a deadline change, or either appearing for the first time UPDATES the event in place and
 * never starts an instance by itself; a dated payment obligation instead gets its attention from its due date
 * ([Obligations]: T-3…T-1 once per calendar day, T-0 NOW). No money or percentage threshold exists. COMPLETED is not a new instance: it SETTLES the event (earlier instances end; it shows in History only).
 * A newer one-time code supersedes the older one. A promotion is no instance at all. Pure; the repository stores it.
 */
enum class Transition { NEW, MEANINGFUL, IN_PLACE, SETTLES, NONE }

object Instances {
    /** (a) Time-critical or action-required: arriving, out for delivery, boarding, delayed, needs action. */
    private val TIME_CRITICAL = setOf(EventPhase.ARRIVING, EventPhase.OUT_FOR_DELIVERY, EventPhase.BOARDING, EventPhase.DELAYED, EventPhase.ACTION_REQUIRED)

    fun isPromotional(n: RiyoNotification): Boolean = Reason.PROMOTIONAL in n.reasonCodes && Reason.SAFETY_FLOOR !in n.reasonCodes

    /** The event finished: delivered, trip completed, refunded… Never a single transaction, and never a reversal (that is new). */
    fun settles(n: RiyoNotification): Boolean {
        val s = EventThreads.stageOf(n) ?: return false
        return s.phase == EventPhase.COMPLETED && s.kind != EventKind.TRANSACTION && s != EventStage.PAYMENT_REVERSED
    }

    /** The same thread: the same conversation, the same real-world event, or the same app's one-time codes. */
    fun sameThread(a: RiyoNotification, b: RiyoNotification, threads: Map<Long, EventThread>): Boolean {
        if (AttentionLifecycle.isOtp(a) && AttentionLifecycle.isOtp(b)) return a.packageName == b.packageName
        val ta = ThreadResolver.threadId(a)
        if (ThreadResolver.isConversation(ta) && ta == ThreadResolver.threadId(b)) return true
        val ea = threads[a.id]?.key
        return ea != null && ea == threads[b.id]?.key
    }

    /** Rule 1: the instance [prev] belongs to has ended, or the user did anything with it. */
    fun ended(prev: RiyoNotification, now: Long): Boolean =
        AttentionLifecycle.endReason(prev, now) != null || AttentionLifecycle.disposition(prev) != SourceDisposition.NONE

    /**
     * Rule 2: (a)–(d), and (f). (e) never starts an instance (OD-1): see [Obligations].
     * @param persistent DIO V1 (DD-1): storing [next] makes its Communication Thread PERSISTENT (category (f)).
     */
    fun meaningful(prev: RiyoNotification, next: RiyoNotification, persistent: Boolean = false): Boolean {
        val ps = EventThreads.stageOf(prev); val ns = EventThreads.stageOf(next)
        if (ns != null && ns != ps) {
            if (ns.phase in TIME_CRITICAL) return true                                                     // (a)
            if (ns.phase == EventPhase.FAILED || ns.phase == EventPhase.CANCELLED || ns == EventStage.PAYMENT_REVERSED) return true   // (b)
        }
        if (next.level.ordinal < prev.level.ordinal && next.level.needsAttention) return true             // (c) a higher band
        if (Reason.SAFETY_FLOOR in next.reasonCodes && Reason.SAFETY_FLOOR !in prev.reasonCodes) return true
        // (d) a new, distinct ask: the chat was not already asking. A repeated or reworded ask ("call me… please call me")
        // is the same request and updates in place.
        if (next.conversation != null && AskDetector.isAsk(next.text) && !AskDetector.isAsk(prev.text)) return true
        // (d) DIO V1 DD-2 (owner, 2026-10-08): a reach-out ask ("call me", "are you there?") is a distinct kind of ask, even
        // after an ordinary one ("can you send the file"). A repeated or reworded reach-out stays in place.
        if (next.conversation != null && ReachOutLexicon.isReachOut(next.text) && !ReachOutLexicon.isReachOut(prev.text)) return true
        // (d) DD-2: a group message that mentions the user is a distinct ask addressed to the user.
        if (next.conversation?.isGroup == true && Reason.MENTIONED_YOU in next.reasonCodes && Reason.MENTIONED_YOU !in prev.reasonCodes) return true
        // (e) OD-1 (approved 2026-10-04): an amount or deadline change, or one appearing for the first time, is never
        // meaningful by itself; it updates in place, and the due date drives attention through [Obligations].
        // (f) DD-1: the thread became PERSISTENT with this message (N = 3 distinct messages within W = 15 min, KNOWN HUMAN,
        // direct chat, no disposition). Never (d): persistence is its own category.
        if (persistent) return true
        return false
    }

    /** What [next] does to the thread whose latest earlier signal is [prev] (null = none). */
    fun decide(prev: RiyoNotification?, next: RiyoNotification, now: Long, persistent: Boolean = false): Transition = when {
        isPromotional(next) -> Transition.NONE
        settles(next) -> Transition.SETTLES
        prev == null -> Transition.NEW
        AttentionLifecycle.isOtp(next) && AttentionLifecycle.isOtp(prev) -> Transition.MEANINGFUL          // a newer code supersedes
        ended(prev, now) -> Transition.NEW
        meaningful(prev, next, persistent) -> Transition.MEANINGFUL
        else -> Transition.IN_PLACE
    }

    /** The instance a row belongs to. */
    fun idOf(n: RiyoNotification): Long = n.instanceId ?: n.id
}
