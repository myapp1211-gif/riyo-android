package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction

/**
 * A THREAD is a communication stream: one person or one conversation in one app ("WhatsApp
 * Business · +91 73311 32223", "WhatsApp · Sales Team"). It is a presentation and attention layer
 * over individually stored notifications: nothing is merged, overwritten or deleted.
 *
 * Not to be confused with an [EventThread] (one real-world event over several notifications, e.g. a
 * ride). Threads come from *who / where*; events come from *what happened*. Both exist side by side.
 */
object ThreadResolver {
    private val NOT_COMMUNICATION = setOf(EventType.OTP)

    /**
     * Stable thread id, from identity only (never from message text):
     * 1. app + group conversation (Android's conversation title for a group chat);
     * 2. app + person (MessagingStyle sender, or the chat title for a direct conversation);
     * 3. otherwise the notification is its own thread.
     *
     * Money and one-time-code notifications stay on their own: a bank's SMS sender code is not a
     * conversation, and each transaction is its own event.
     */
    fun threadId(n: RiyoNotification): String {
        val conv = n.conversation
        val type = n.event?.type
        val communication = conv != null && type?.isFinancial != true && type !in NOT_COMMUNICATION
        return when {
            communication && conv!!.isGroup -> "g:${n.packageName}:${conv.name.trim().lowercase()}"
            communication -> "p:${n.packageName}:${conv!!.name.trim().lowercase()}"
            else -> "n:${n.id}:${n.key}:${n.postedAt}"
        }
    }

    fun isConversation(threadId: String): Boolean = !threadId.startsWith("n:")
}

/** DIO V1: where a Communication Thread stands (docs/DIO_COMMUNICATION_THREAD.md §3). The owner's list; no other state exists. */
enum class ThreadState { NEW, ACTIVE, PERSISTENT, REACHED, SETTLED, LAPSED }

/**
 * DIO V1 COMMUNICATION THREAD (owner, 2026-10-08; docs/DIO_COMMUNICATION_THREAD.md). One person or one conversation in
 * one app, read from the stored rows at read time. Derived, never stored: no table, no column, no copied text, and it
 * cannot drift from History. It reuses [ThreadResolver]'s identity and sits beside [EventThread] (what happened).
 */
data class CommunicationThread(
    val id: String,
    /** Who it is from, by the entity boundary. */
    val kind: EntityKind,
    /** Every stored row of the conversation, oldest first. */
    val members: List<RiyoNotification>,
    val state: ThreadState,
    /** Reach signals seen on members: REACH_OUT_ASK, MENTIONED_YOU, and THREAD_PERSISTENT when §4 holds (never stored). */
    val signals: Set<Reason>,
    /** A member carries a user disposition (Contract v4 Decision 2) or a closed state. */
    val hasDisposition: Boolean,
) {
    val latest: RiyoNotification get() = members.last()
    val count: Int get() = members.size
    val isPersistent: Boolean get() = Reason.THREAD_PERSISTENT in signals
}

object CommunicationThreads {
    /** DD-1 contract values: N distinct messages inside a sliding W. Not the relay gap, the stale rule, the dedupe or the expiry. */
    const val PERSISTENCE_N = 3
    const val PERSISTENCE_W_MS = 15 * 60_000L

    /** Contract v4 Decision 2: the user's passive dispositions. Riyo's own relay and tidy removals are not among them. */
    private val DISPOSED = setOf(
        ShadeReaction.OPENED, ShadeReaction.DISMISSED, ShadeReaction.CLEARED_BY_APP, ShadeReaction.CLEARED_IN_BULK,
        ShadeReaction.SEEN_IN_APP, ShadeReaction.RELAY_DISMISSED,
    )

    /** The user did something with it: a passive disposition, or Handled / Not important. */
    fun disposed(n: RiyoNotification): Boolean = n.state != AttentionState.OPEN || n.reaction in DISPOSED

    /**
     * The messages persistence may count: after the latest disposed member (a disposition resets the count), not
     * themselves disposed, distinct by text (a re-post is one row already; identical words sent twice count once).
     */
    fun persistenceWindow(members: List<RiyoNotification>): List<RiyoNotification> {
        val cutoff = members.filter { disposed(it) }.maxOfOrNull { it.postedAt } ?: Long.MIN_VALUE
        return members.filter { it.postedAt > cutoff && !disposed(it) }.sortedBy { it.postedAt }.distinctBy { it.text.trim().lowercase() }
    }

    /**
     * DD-1: the member that completes N distinct messages within W from a KNOWN HUMAN in a direct chat, or null. Groups,
     * businesses, apps, system senders and unknown senders never qualify, whatever their volume.
     */
    fun persistentFrom(members: List<RiyoNotification>, known: Boolean): RiyoNotification? {
        if (!known) return null
        val lead = members.lastOrNull() ?: return null
        val conv = lead.conversation ?: return null
        if (conv.isGroup || Senders.kind(lead) != EntityKind.HUMAN) return null
        val w = persistenceWindow(members)
        for (i in PERSISTENCE_N - 1 until w.size) {
            if (w[i].postedAt - w[i - (PERSISTENCE_N - 1)].postedAt <= PERSISTENCE_W_MS) return w[i]
        }
        return null
    }

    /** Whether storing [next] after [before] is the moment the thread becomes PERSISTENT (a Decision 4 (f) transition). */
    fun becomesPersistent(before: List<RiyoNotification>, next: RiyoNotification, known: Boolean): Boolean =
        persistentFrom(before, known) == null && persistentFrom((before + next).sortedBy { it.postedAt }, known)?.id == next.id

    /** Ids of the members at or after the message that made their thread PERSISTENT (the planner's NOW eligibility). */
    fun persistentIds(items: List<RiyoNotification>, known: (RiyoNotification) -> Boolean): Set<Long> =
        conversations(items).values.flatMap { members ->
            val from = persistentFrom(members, members.any(known)) ?: return@flatMap emptyList()
            members.filter { it.postedAt >= from.postedAt && !disposed(it) }.map { it.id }
        }.toSet()

    /** Every Communication Thread among [items]. */
    fun derive(items: List<RiyoNotification>, now: Long, known: (RiyoNotification) -> Boolean): List<CommunicationThread> =
        conversations(items).map { (id, members) ->
            val from = persistentFrom(members, members.any(known))
            val signals = buildSet {
                members.forEach { m -> if (Reason.REACH_OUT_ASK in m.reasonCodes) add(Reason.REACH_OUT_ASK); if (Reason.MENTIONED_YOU in m.reasonCodes) add(Reason.MENTIONED_YOU) }
                if (from != null) add(Reason.THREAD_PERSISTENT)
            }
            val disposition = members.any { disposed(it) }
            val reachMember = { m: RiyoNotification ->
                Reason.REACH_OUT_ASK in m.reasonCodes || Reason.MENTIONED_YOU in m.reasonCodes || (from != null && m.postedAt >= from.postedAt)
            }
            val state = when {
                members.all { AttentionLifecycle.effectiveState(it, now) == AttentionState.EXPIRED } -> ThreadState.LAPSED
                members.all { disposed(it) } -> ThreadState.SETTLED
                members.any { it.reaction == ShadeReaction.RELAYED_BY_RIYO && reachMember(it) } -> ThreadState.REACHED
                from != null -> ThreadState.PERSISTENT
                members.size > 1 -> ThreadState.ACTIVE
                else -> ThreadState.NEW
            }
            CommunicationThread(id, Senders.kind(members.last()), members, state, signals, disposition)
        }

    private fun conversations(items: List<RiyoNotification>): Map<String, List<RiyoNotification>> =
        items.groupBy { ThreadResolver.threadId(it) }.filterKeys { ThreadResolver.isConversation(it) }
            .mapValues { (_, v) -> v.sortedWith(compareBy<RiyoNotification> { it.postedAt }.thenBy { it.id }) }
}

/**
 * One thread in Attention: its most important active notification ([lead], which decides where it
 * goes and why), and every active notification in it ([members], oldest first).
 */
data class AttentionThread(
    val id: String,
    val lead: RiyoNotification,
    val members: List<RiyoNotification>,
) {
    val count: Int get() = members.size
    val firstAt: Long get() = members.minOf { it.postedAt }
    val latestAt: Long get() = members.maxOf { it.postedAt }
    val ids: List<Long> get() = members.map { it.id }
    val isConversation: Boolean get() = ThreadResolver.isConversation(id)
    /** The most important level among its active notifications (not simply the latest one's). */
    val level: PriorityLevel get() = members.minOf { it.level }
}

/**
 * What a collapsed thread card may show. Shoulder-safe by construction: app, who/where, how many,
 * when, how important, and why, never message text, amounts, codes, links or locations.
 */
data class ThreadSummary(
    val title: String,
    val appName: String,
    val countLine: String?,
    val timeLine: String,
    val levelLabel: String,
    val why: String,
) {
    companion object {
        /**
         * @param time formats a timestamp ("6:41 PM"); injected so this stays free of Android.
         * @param eventThread the real-world event the lead belongs to, if any ("Ride · Driver arriving").
         */
        fun of(
            t: AttentionThread, now: Long, time: (Long) -> String, eventThread: EventThread? = null,
            /** DIO V1: the thread is in Attention (set by the plan that placed it), even when its lead's level alone would not. */
            surfaced: Boolean = t.lead.needsAttention,
            /** DIO V1 (DD-1): its Communication Thread is PERSISTENT right now. */
            persistent: Boolean = false,
        ): ThreadSummary {
            val lead = t.lead
            val chat = t.isConversation
            // Who / where it is from, or Riyo's own reading of it. Never the notification's text.
            val title = when {
                chat -> PrivacyPresentationPolicy.identity(lead)
                eventThread != null -> "${eventThread.kind.label} · ${eventThread.stage.label}"
                lead.event != null -> lead.event.type.label
                else -> lead.appName
            }
            val countLine = when {
                chat && t.count == 1 -> "1 new message"
                chat -> "${t.count} new messages"
                eventThread != null && eventThread.updates > 1 -> "${eventThread.updates} updates"
                else -> null
            }
            val timeLine = if (t.count > 1 && time(t.firstAt) != time(t.latestAt)) "${time(t.firstAt)} – ${time(t.latestAt)}"
            else "Latest activity · ${time(t.latestAt)}"
            val levelLabel = if (lead.isPinned) "Kept in Attention" else t.level.label
            var why = Explainer.explain(lead, now, thread = eventThread, surfaced = surfaced, persistent = persistent).oneLine
            // Hide names on Home: the reason line names nobody either.
            lead.event?.counterparty?.takeIf { PrivacyPresentationPolicy.hideNames && it.isNotBlank() }?.let { why = why.replace(it, "a person") }
            return ThreadSummary(title, lead.appName, countLine, timeLine, levelLabel, PrivacyPresentationPolicy.reason(why))
        }
    }
}
