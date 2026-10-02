package com.riyo.app.domain.engine

import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification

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
        fun of(t: AttentionThread, now: Long, time: (Long) -> String, eventThread: EventThread? = null): ThreadSummary {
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
            var why = Explainer.explain(lead, now, thread = eventThread).oneLine
            // Hide names on Home: the reason line names nobody either.
            lead.event?.counterparty?.takeIf { PrivacyPresentationPolicy.hideNames && it.isNotBlank() }?.let { why = why.replace(it, "a person") }
            return ThreadSummary(title, lead.appName, countLine, timeLine, levelLabel, PrivacyPresentationPolicy.reason(why))
        }
    }
}
