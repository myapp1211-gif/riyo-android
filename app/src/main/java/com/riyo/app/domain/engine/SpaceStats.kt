package com.riyo.app.domain.engine

import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification

/**
 * One activity number on a Space card ("3 transactions", "4 conversations"). Counted only from what
 * Riyo actually recognised (events, conversations, event threads); a metric Riyo can't count
 * reliably is simply not shown. Never message text, names or amounts.
 */
data class SpaceStat(val count: Int, val singular: String, val plural: String) {
    val text: String get() = "$count ${if (count == 1) singular else plural}"
}

/**
 * Spaces show ACTIVITY (what's happening across your life), Home shows ATTENTION. These are the
 * privacy-safe aggregates a Space card and a Space overview are built from.
 */
object SpaceStats {
    private val MONEY_EVENTS = setOf(EventType.DEBIT, EventType.CREDIT, EventType.REFUND, EventType.UPI_REQUEST, EventType.AUTOPAY)
    private val DUE_EVENTS = setOf(EventType.BILL_DUE, EventType.CARD_DUE, EventType.EMI_DUE)
    private val ALERT_EVENTS = setOf(EventType.SUSPICIOUS, EventType.PAYMENT_FAILED)

    /** Distinct real-world events of these kinds (several notifications about one parcel count once). */
    private fun distinctEvents(items: List<RiyoNotification>, threads: Map<Long, EventThread>, kinds: Set<EventKind>, types: Set<EventType> = emptySet()): Int =
        items.mapNotNull { n ->
            val t = threads[n.id]
            when {
                t != null && t.kind in kinds -> t.key
                n.event?.type in types -> "n:${n.id}"
                else -> null
            }
        }.toSet().size

    /** Conversations: chats (group or direct), not bank SMS that merely have a sender code. */
    private fun conversations(items: List<RiyoNotification>): Int =
        items.filter { it.event?.type?.isFinancial != true }.mapNotNull { it.conversation?.name?.lowercase() }.toSet().size

    /** Distinct senders in human chats and human groups; a business or an app's title is not a person (entity boundary). */
    private fun people(items: List<RiyoNotification>): Int =
        items.filter { it.event?.type?.isFinancial != true && Senders.kind(it).isPeople }.mapNotNull { it.sender?.lowercase() }.toSet().size

    /**
     * The stats worth showing for a Space, most telling first, zeros dropped (at most [max]).
     * [space] null = a custom Space: only the generic, always-reliable ones.
     */
    fun of(space: Category?, items: List<RiyoNotification>, threads: Map<Long, EventThread>, max: Int = 2): List<SpaceStat> {
        val stats = when (space) {
            Category.FINANCE -> listOf(
                SpaceStat(distinctEvents(items, threads, setOf(EventKind.TRANSACTION, EventKind.PAYMENT), MONEY_EVENTS), "transaction", "transactions"),
                SpaceStat(items.count { it.event?.type in ALERT_EVENTS || Reason.SECURITY_ALERT in it.reasonCodes }, "alert", "alerts"),
                SpaceStat(items.count { it.event?.type in DUE_EVENTS }, "payment due", "payments due"),
            )
            Category.WORK -> listOf(
                SpaceStat(conversations(items), "conversation", "conversations"),
                SpaceStat(items.count { it.event?.type == EventType.WORK_REQUEST }, "request", "requests"),
                SpaceStat(distinctEvents(items, threads, setOf(EventKind.MEETING), setOf(EventType.MEETING_CHANGE, EventType.APPOINTMENT)), "meeting", "meetings"),
            )
            Category.PERSONAL, Category.SOCIAL -> listOf(
                SpaceStat(conversations(items), "conversation", "conversations"),
                SpaceStat(people(items), "person", "people"),
            )
            Category.SHOPPING -> listOf(
                SpaceStat(distinctEvents(items, threads, setOf(EventKind.DELIVERY, EventKind.FOOD), setOf(EventType.DELIVERY)), "order", "orders"),
                SpaceStat(items.count { Reason.PROMOTIONAL in it.reasonCodes }, "offer", "offers"),
            )
            Category.TRAVEL_DELIVERY -> listOf(
                SpaceStat(distinctEvents(items, threads, setOf(EventKind.TRAVEL, EventKind.STAY), setOf(EventType.TRAVEL_CHANGE)), "trip", "trips"),
                SpaceStat(distinctEvents(items, threads, setOf(EventKind.RIDE), setOf(EventType.RIDE)), "ride", "rides"),
                SpaceStat(distinctEvents(items, threads, setOf(EventKind.DELIVERY, EventKind.FOOD), setOf(EventType.DELIVERY)), "delivery", "deliveries"),
            )
            Category.CALENDAR -> listOf(
                SpaceStat(items.count { it.event?.type == EventType.APPOINTMENT }, "event", "events"),
                SpaceStat(items.count { it.event?.type == EventType.MEETING_CHANGE }, "schedule change", "schedule changes"),
            )
            // Entertainment, News, Other and custom Spaces: no Space-specific metric Riyo can count reliably.
            else -> listOf(SpaceStat(conversations(items), "conversation", "conversations"))
        }
        return stats.filter { it.count > 0 }.take(max)
    }

    /** "1 needs attention", "6 need attention", "Nothing needs attention", "Quiet". */
    fun attentionLine(open: Int, total: Int): String = when {
        open == 1 -> "1 needs attention"
        open > 1 -> "$open need attention"
        total == 0 -> "Quiet"
        else -> "Nothing needs attention"
    }

    fun notificationsLine(total: Int): String = if (total == 1) "1 notification" else "$total notifications"
}

/**
 * A thread inside a Space: one conversation, one real-world event, or one app's notifications.
 * Shown as counts and a level; its items are revealed only when the user opens it.
 */
data class SpaceThread(
    val key: String,
    /** Conversation name, event label ("Package delivery") or app name. Never message text. */
    val title: String,
    val packageName: String,
    val appName: String,
    val items: List<RiyoNotification>,
    /** Items in this thread that are in Attention right now. */
    val open: Int,
    val level: PriorityLevel,
    val latestAt: Long,
    /** "2 transaction notifications", "5 messages", "3 updates", "4 notifications". */
    val description: String,
)

object SpaceThreads {
    /** Groups a Space's items into threads, those needing attention first, then the most recent. */
    fun group(items: List<RiyoNotification>, openIds: Set<Long>, threads: Map<Long, EventThread>): List<SpaceThread> =
        items.groupBy { n ->
            val t = threads[n.id]?.takeIf { it.updates > 1 }
            val chat = ThreadResolver.threadId(n).takeIf(ThreadResolver::isConversation)
            when {
                t != null -> "event:${t.key}"
                chat != null -> "chat:$chat"
                else -> "app:${n.packageName}"
            }
        }.map { (key, list) ->
            val first = list.first()
            val t = threads[first.id]?.takeIf { it.updates > 1 && key.startsWith("event:") }
            val chat = first.conversation?.takeIf { key.startsWith("chat:") }
            val money = list.count { it.event?.type?.isFinancial == true && it.event?.type != EventType.OTP }
            val n = list.size
            val description = when {
                t != null -> "${t.stage.label} · $n update${if (n == 1) "" else "s"}"
                chat != null -> "$n message${if (n == 1) "" else "s"}"
                money == n -> "$n transaction notification${if (n == 1) "" else "s"}"
                else -> "$n notification${if (n == 1) "" else "s"}"
            }
            SpaceThread(
                key = key,
                title = t?.kind?.label ?: chat?.let { PrivacyPresentationPolicy.identity(first) } ?: first.appName,
                packageName = first.packageName,
                appName = first.appName,
                items = list.sortedByDescending { it.postedAt },
                open = list.count { it.id in openIds },
                level = list.minOf { it.level },
                latestAt = list.maxOf { it.postedAt },
                description = description,
            )
        }.sortedWith(compareByDescending<SpaceThread> { it.open > 0 }.thenByDescending { it.latestAt })
}
