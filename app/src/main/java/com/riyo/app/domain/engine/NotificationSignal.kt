package com.riyo.app.domain.engine

import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.RiyoNotification

/*
 * YOUR SIGNAL — notification volume as useful intelligence, with each concept kept apart:
 *
 *   RECEIVED       notifications Riyo observed and kept
 *   SURFACED       ones Riyo decided deserved your attention
 *   HANDLED        ones that are handled: by you in Riyo, or inferred from what Android reported
 *   HELD QUIETLY   low-priority ones Riyo kept out of your way
 *   NOT IMPORTANT  your explicit "not important" feedback
 *
 * Never collapsed into a single "useful" number; nothing here grades you. Counts only, never content.
 */

data class SignalCounts(
    val received: Int,
    val surfaced: Int,
    val handled: Int,
    val heldQuietly: Int,
    val notImportant: Int,
    /** Where it came from: area label → received, busiest first. */
    val bySpace: List<Pair<String, Int>>,
)

/** One day's received volume (from Riyo's 90-day counters, so it reaches past what is still stored). */
data class SignalDay(val day: java.time.LocalDate, val received: Int)

object NotificationSignal {
    /** The window's counts from what Riyo still has stored. [spaceOf] names an item's area. */
    fun of(items: List<RiyoNotification>, from: Long, now: Long, spaceOf: (RiyoNotification) -> String): SignalCounts {
        // The same items every other view counts (labelled samples included, when loaded), so the numbers agree.
        val inWindow = items.filter { it.postedAt in from..now }
        return SignalCounts(
            received = inWindow.size,
            surfaced = inWindow.count { it.needsAttention },
            handled = inWindow.count { AttentionLifecycle.effectiveState(it, now) == AttentionState.HANDLED },
            heldQuietly = inWindow.count { !it.needsAttention && it.level.isFiltered },
            notImportant = inWindow.count { it.state == AttentionState.DISMISSED || it.feedback == -1 },
            bySpace = inWindow.groupingBy(spaceOf).eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value },
        )
    }

    /** A count in a small space: 7, 481, 1.2k, 24k. */
    fun compact(n: Int): String = when {
        n < 1000 -> "$n"
        n < 10_000 -> String.format(java.util.Locale.ENGLISH, "%.1fk", n / 1000.0).replace(".0k", "k")
        else -> "${n / 1000}k"
    }

    /**
     * Yesterday (a whole day) against your usual day, only when the difference is real (≥ 15 % and ≥ 10).
     * Today isn't compared: a day half-way through always looks quieter. [days] oldest first, today last.
     */
    fun compareLine(days: List<SignalDay>): String? {
        if (days.size < 5) return null
        val yesterday = days[days.size - 2].received
        val past = days.dropLast(2).map { it.received }.filter { it > 0 }
        if (past.size < 3 || yesterday <= 0) return null
        val usual = past.sorted()[past.size / 2]
        val diff = yesterday - usual
        return when {
            kotlin.math.abs(diff) < maxOf(10, usual * 15 / 100) -> "Yesterday brought about as many notifications as usual."
            diff < 0 -> "Yesterday brought fewer notifications than usual."
            else -> "Yesterday brought more notifications than usual."
        }
    }
}
