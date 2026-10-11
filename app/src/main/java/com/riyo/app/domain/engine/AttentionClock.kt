package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Reminder
import com.riyo.app.domain.model.RiyoNotification
import java.time.Instant
import java.time.ZoneId

/**
 * When Attention can change by time alone: an item expiring, a NOW window closing, an event going quiet, a reminder or
 * snooze falling due, or a new calendar day for something with a due date. Home recomputes every minute while it is on
 * screen; the widget has no clock of its own, so it refreshes at [nextChange]. Pure and clock-injected.
 *
 * Not covered (the widget's periodic update stays the fallback): a clock or time-zone change, learned relevance slowly
 * fading, and the "due today" / "on its way" lines' own windows.
 */
object AttentionClock {
    /**
     * The first instant after [now] at which what Attention shows may differ from what it shows at [now], or null when
     * nothing open can change by time. Every rule below reports the last instant its current answer holds.
     */
    fun nextChange(items: List<RiyoNotification>, reminders: Collection<Reminder>, now: Long, zone: ZoneId): Long? {
        val open = items.filter { !it.isDemo && AttentionLifecycle.effectiveState(it, now) == AttentionState.OPEN }
        val holds = ArrayList<Long>()
        reminders.forEach { holds += it.remindAt - 1 }
        open.forEach { n ->
            AttentionLifecycle.expiresAt(n)?.let { holds += it }
            holds += AttentionPlanner.nowWindowEnds(n)
            holds += ModePolicy.timeSensitiveEnds(n)
        }
        EventThreads.link(items.filter { !it.isDemo }).values.distinct().forEach { t -> EventFreshness.freshUntil(t)?.let { holds += it } }
        // OD-1 windows, "due tomorrow" and "Today" follow the user's calendar day.
        if (open.any { it.event?.dueAt != null }) holds += nextMidnight(now, zone) - 1
        return holds.filter { it >= now }.minOrNull()?.let { it + 1 }
    }

    fun nextMidnight(now: Long, zone: ZoneId): Long =
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
}
