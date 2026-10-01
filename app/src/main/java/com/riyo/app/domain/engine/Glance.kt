package com.riyo.app.domain.engine

import com.riyo.app.domain.behaviour.DayRollup
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.RiyoNotification
import java.time.ZoneId

/*
 * Phase 4F — Riyo outside the app: the home-screen widget and the optional calm summary. Both say the
 * same few counts, never content, so they are safe on a home screen or a lock screen.
 */

data class GlanceSummary(
    val needYou: Int,
    val waiting: Int,
    val dueToday: Int,
    val held: Int,
    val live: Int,
) {
    val quiet: Boolean get() = needYou == 0

    /** "All clear" / "1 thing needs you" / "3 things need you". */
    val title: String get() = when (needYou) {
        0 -> "All clear"
        1 -> "1 thing needs you"
        else -> "$needYou things need you"
    }

    /** "1 due today · 4 can wait · 18 held quietly", only the parts that are non-zero. */
    val line: String get() = listOfNotNull(
        if (dueToday > 0) "$dueToday due today" else null,
        if (live > 0) (if (live == 1) "1 thing on its way" else "$live things on their way") else null,
        if (waiting > 0) "$waiting can wait" else null,
        if (held > 0) "$held held quietly" else null,
    ).joinToString(" · ").ifEmpty { "Nothing new. No need to check." }

    /** A summary is worth a notification only when there is something to say. */
    val worthSaying: Boolean get() = needYou > 0 || dueToday > 0 || waiting > 0

    companion object {
        fun of(items: List<RiyoNotification>, now: Long, mode: ModeContext = ModeContext.NORMAL, zone: ZoneId = ZoneId.systemDefault()): GlanceSummary {
            val plan = AttentionPlanner.planWithGuard(items, now, zone, mode)
            val needYou = plan[AttentionBucket.NOW].size
            val waiting = plan[AttentionBucket.TODAY].size + plan[AttentionBucket.LATER].size
            val held = items.count {
                !it.needsAttention && it.level.isFiltered && AttentionLifecycle.effectiveState(it, now) == AttentionState.OPEN
            } + plan.heldBack.size
            val up = ComingUp.of(items, now, zone)
            return GlanceSummary(needYou, waiting, up.count { it.overdue || it.whenLine == "Today" }, held,
                LiveEvents.of(items, now).count { !it.done })
        }
    }
}

/**
 * When to deliver the calm summary: at the moments the user already reaches for the phone (their
 * busiest midday and evening hours for unlocks over the last two weeks), so the summary replaces
 * a check instead of adding one. Falls back to 1 PM and 8 PM.
 */
object DigestTimes {
    val DEFAULT = listOf(13, 20)

    fun infer(rollups: List<DayRollup>): List<Int> {
        val recent = rollups.sortedByDescending { it.day }.take(14).filter { it.hourUnlocks.size == 24 }
        if (recent.size < 4) return DEFAULT
        val avg = (0 until 24).map { h -> recent.sumOf { it.hourUnlocks[h] }.toDouble() / recent.size }
        fun peak(range: IntRange, fallback: Int) = range.maxByOrNull { avg[it] }?.takeIf { avg[it] >= 1.0 } ?: fallback
        return listOf(peak(11..15, 13), peak(18..21, 20))
    }

    fun label(hours: List<Int>): String = hours.joinToString(" and ") { h ->
        when { h == 0 -> "12 AM"; h < 12 -> "$h AM"; h == 12 -> "12 PM"; else -> "${h - 12} PM" }
    }
}
