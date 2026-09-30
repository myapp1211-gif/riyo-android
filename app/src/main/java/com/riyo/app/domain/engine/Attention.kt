package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Space
import java.time.Instant
import java.time.ZoneId

enum class AttentionBucket(val label: String, val hint: String) {
    NOW("Now", "Worth a look soon"),
    TODAY("Today", "Handle sometime today"),
    LATER("Later", "Not urgent, but not forgotten"),
}

/**
 * Decides what is still "open" for the user and *when* it matters.
 * Pure and clock-injected so it can be tested and reused by Home, Attention and Digest.
 */
object AttentionPlanner {
    private const val HOUR = 60 * 60 * 1000L
    private const val DAY = 24 * HOUR
    private val PLAN_CHANGES = setOf(EventType.TRAVEL_CHANGE, EventType.MEETING_CHANGE)
    private val ALWAYS_NOW = setOf(EventType.SUSPICIOUS, EventType.PAYMENT_FAILED, EventType.UPI_REQUEST)

    /**
     * In Attention right now: Riyo rates it as needing attention, and its lifecycle state is OPEN
     * (not handled, not dismissed, not expired). See [AttentionLifecycle] for the time windows.
     */
    fun isOpen(n: RiyoNotification, now: Long): Boolean =
        n.needsAttention && AttentionLifecycle.effectiveState(n, now) == AttentionState.OPEN

    fun bucket(n: RiyoNotification, now: Long, zone: ZoneId = ZoneId.systemDefault()): AttentionBucket {
        val age = now - n.postedAt
        val type = n.event?.type
        val due = n.event?.dueAt
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val endOfTomorrow = today.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli() - 1
        val postedToday = Instant.ofEpochMilli(n.postedAt).atZone(zone).toLocalDate() == today

        return when {
            type in ALWAYS_NOW && age <= DAY -> AttentionBucket.NOW
            due != null && due <= now + 6 * HOUR -> AttentionBucket.NOW          // due within hours, or overdue
            type in PLAN_CHANGES && age <= 12 * HOUR -> AttentionBucket.NOW
            n.level == PriorityLevel.CRITICAL && age <= 6 * HOUR -> AttentionBucket.NOW
            due != null && due <= endOfTomorrow -> AttentionBucket.TODAY          // "due tomorrow" → deal with it today
            due != null -> AttentionBucket.LATER
            postedToday -> AttentionBucket.TODAY
            else -> AttentionBucket.LATER
        }
    }

    /** Open items grouped NOW → TODAY → LATER, most urgent first inside each group. */
    fun plan(items: List<RiyoNotification>, now: Long, zone: ZoneId = ZoneId.systemDefault()): Map<AttentionBucket, List<RiyoNotification>> =
        planWithGuard(items, now, zone).buckets

    /**
     * NOW flood guard. NOW must stay a short list of things where waiting could matter, never
     * an inbox. The bucket rules above decide what *qualifies* for NOW; this decides what *fits*:
     *
     * 1. Every safety-critical item stays in NOW, however many there are ([isSafetyCritical]).
     * 2. Other items fill NOW, most urgent first, until NOW holds [NOW_LIMIT] items in total.
     * 3. The rest move to the top of TODAY. Nothing is hidden; [AttentionPlan.movedToToday] says how many.
     */
    fun planWithGuard(items: List<RiyoNotification>, now: Long, zone: ZoneId = ZoneId.systemDefault()): AttentionPlan {
        val grouped = items.filter { isOpen(it, now) }.groupBy { bucket(it, now, zone) }
        val (safety, others) = grouped[AttentionBucket.NOW].orEmpty().partition { isSafetyCritical(it) }
            .let { (s, o) -> s.sortedWith(defaultOrder) to o.sortedWith(defaultOrder) }
        val room = (NOW_LIMIT - safety.size).coerceAtLeast(0)
        val keptNow = safety + others.take(room)
        val moved = others.drop(room)

        val buckets = linkedMapOf<AttentionBucket, List<RiyoNotification>>()
        if (keptNow.isNotEmpty()) buckets[AttentionBucket.NOW] = keptNow
        val today = moved + grouped[AttentionBucket.TODAY].orEmpty().sortedWith(defaultOrder)
        if (today.isNotEmpty()) buckets[AttentionBucket.TODAY] = today
        grouped[AttentionBucket.LATER]?.let { buckets[AttentionBucket.LATER] = it.sortedWith(defaultOrder) }
        return AttentionPlan(buckets, movedToToday = moved.size)
    }

    /** At most this many items in NOW, unless more of them are safety-critical. */
    const val NOW_LIMIT = 3

    private val SAFETY_EVENTS = setOf(EventType.SUSPICIOUS, EventType.PAYMENT_FAILED)

    /** Suspicious transaction, failed payment, or a security/account alert. Never demoted from NOW. */
    fun isSafetyCritical(n: RiyoNotification): Boolean =
        n.event?.type in SAFETY_EVENTS || TextSignals.extract(n.title, n.text).securityAlert

    /** Nearest deadline first, then pinned/severity, then newest. In NOW, safety items come before all of these. */
    private val defaultOrder = compareBy<RiyoNotification> { it.event?.dueAt ?: Long.MAX_VALUE }
        .thenBy { if (it.isPinned) -1 else it.level.ordinal }
        .thenByDescending { it.postedAt }
}

/** The Attention plan plus how many items the NOW flood guard moved to TODAY. */
data class AttentionPlan(
    val buckets: Map<AttentionBucket, List<RiyoNotification>>,
    val movedToToday: Int,
) {
    val all: List<RiyoNotification> get() = buckets.values.flatten()
    operator fun get(b: AttentionBucket): List<RiyoNotification> = buckets[b].orEmpty()
}

data class SpaceSummary(
    val space: Space,
    val total: Int,
    val needsAttention: Int,
    val unread: Int,
    /** Most recent item, for "SBI · 10:42" style recent activity. */
    val latest: RiyoNotification?,
)

data class DashboardSnapshot(
    val receivedToday: Int,
    val importantToday: Int,
    val usefulToday: Int,
    val filteredToday: Int,
    /** Same set the Attention screen shows, so the numbers always agree. */
    val openAttention: List<RiyoNotification>,
    val nowItems: List<RiyoNotification>,
    val spaces: List<SpaceSummary>,
    val plan: AttentionPlan = AttentionPlan(emptyMap(), 0),
) {
    val headline: String
        get() = when (openAttention.size) {
            0 -> "Nothing urgent right now."
            1 -> "1 thing needs your attention."
            else -> "${openAttention.size} things need your attention."
        }

    /** Home's first line: what to do, not how much arrived. */
    val focus: Focus get() = Focus.of(plan)
}

/** "2 things need you now" + "1 more for today". Worded around action, never around volume. */
data class Focus(val title: String, val detail: String?) {
    companion object {
        private fun things(n: Int) = if (n == 1) "1 thing" else "$n things"

        fun of(plan: AttentionPlan): Focus {
            val now = plan[AttentionBucket.NOW].size
            val today = plan[AttentionBucket.TODAY].size
            val later = plan[AttentionBucket.LATER].size
            return when {
                now > 0 -> Focus(
                    "${things(now)} ${if (now == 1) "needs" else "need"} you now.",
                    listOfNotNull(
                        if (today > 0) "${things(today)} for today" else null,
                        if (later > 0) "$later later" else null,
                    ).joinToString(" · ").ifEmpty { null },
                )
                today > 0 -> Focus("Nothing urgent. ${things(today)} for today.", if (later > 0) "$later coming up later" else null)
                later > 0 -> Focus("Nothing needs you today.", "${things(later)} coming up later")
                else -> Focus("You're clear.", "If something important arrives, it will be here. No need to keep checking.")
            }
        }
    }
}

object Dashboard {
    fun build(items: List<RiyoNotification>, now: Long, zone: ZoneId = ZoneId.systemDefault()): DashboardSnapshot {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        // Handled items still happened today: counts describe what arrived, not what is open.
        val todays = items.filter { it.postedAt >= start }
        val plan = AttentionPlanner.planWithGuard(items, now, zone)
        return DashboardSnapshot(
            receivedToday = todays.size,
            importantToday = todays.count { it.needsAttention },
            usefulToday = todays.count { !it.needsAttention && it.level == PriorityLevel.NORMAL },
            filteredToday = todays.count { !it.needsAttention && it.level.isFiltered },
            openAttention = plan.all,
            nowItems = plan[AttentionBucket.NOW],
            plan = plan,
            spaces = summarizeSpaces(items.filter { now - it.postedAt <= DAY_MS }, now),
        )
    }

    /** All default Spaces (even empty ones, so the layout is stable), plus OTHER if it has content. */
    fun summarizeSpaces(items: List<RiyoNotification>, now: Long): List<SpaceSummary> {
        val bySpace = items.groupBy { it.space }
        val spaces = Category.DEFAULT_SPACES + if (bySpace[Category.OTHER].isNullOrEmpty()) emptyList() else listOf(Category.OTHER)
        return spaces.map { space ->
            val list = bySpace[space].orEmpty()
            SpaceSummary(
                space = space,
                total = list.size,
                needsAttention = list.count { AttentionPlanner.isOpen(it, now) },
                unread = list.count { !it.isRead },
                latest = list.maxByOrNull { it.postedAt },
            )
        }
    }

    private const val DAY_MS = 24 * 60 * 60 * 1000L
}
