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
        items.filter { isOpen(it, now) }
            .groupBy { bucket(it, now, zone) }
            .mapValues { (_, list) ->
                list.sortedWith(
                    compareBy<RiyoNotification> { it.event?.dueAt ?: Long.MAX_VALUE }
                        .thenBy { if (it.isPinned) -1 else it.level.ordinal }
                        .thenByDescending { it.postedAt }
                )
            }
            .toSortedMap(compareBy { it.ordinal })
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
) {
    val headline: String
        get() = when (openAttention.size) {
            0 -> "Nothing urgent right now."
            1 -> "1 thing needs your attention."
            else -> "${openAttention.size} things need your attention."
        }
}

object Dashboard {
    fun build(items: List<RiyoNotification>, now: Long, zone: ZoneId = ZoneId.systemDefault()): DashboardSnapshot {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        // Handled items still happened today: counts describe what arrived, not what is open.
        val todays = items.filter { it.postedAt >= start }
        val plan = AttentionPlanner.plan(items, now, zone)
        return DashboardSnapshot(
            receivedToday = todays.size,
            importantToday = todays.count { it.needsAttention },
            usefulToday = todays.count { !it.needsAttention && it.level == PriorityLevel.NORMAL },
            filteredToday = todays.count { !it.needsAttention && it.level.isFiltered },
            openAttention = plan.values.flatten(),
            nowItems = plan[AttentionBucket.NOW].orEmpty(),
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
