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
 * class rising to a higher band or the safety floor, (d) a new, distinct ask. (e) "materially different amount or deadline"
 * awaits a product decision (docs/CONTRACT_V4_OPEN_DECISIONS.md, OD-1) and is not applied. COMPLETED is not a new instance: it SETTLES the event (earlier instances end; it shows in History only).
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

    /** Rule 2: (a)–(d); (e) awaits OD-1. */
    fun meaningful(prev: RiyoNotification, next: RiyoNotification): Boolean {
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
        // (e) "materially different amount or deadline" is NOT implemented: the contract defines no threshold and Riyo
        // does not invent one. Pending product decision: docs/CONTRACT_V4_OPEN_DECISIONS.md (OD-1). Until then such an
        // update is judged by (a)–(d) only.
        return false
    }

    /** What [next] does to the thread whose latest earlier signal is [prev] (null = none). */
    fun decide(prev: RiyoNotification?, next: RiyoNotification, now: Long): Transition = when {
        isPromotional(next) -> Transition.NONE
        settles(next) -> Transition.SETTLES
        prev == null -> Transition.NEW
        AttentionLifecycle.isOtp(next) && AttentionLifecycle.isOtp(prev) -> Transition.MEANINGFUL          // a newer code supersedes
        ended(prev, now) -> Transition.NEW
        meaningful(prev, next) -> Transition.MEANINGFUL
        else -> Transition.IN_PLACE
    }

    /** The instance a row belongs to. */
    fun idOf(n: RiyoNotification): Long = n.instanceId ?: n.id
}
