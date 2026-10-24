package com.riyo.app.domain.zone

import java.time.Duration
import java.time.Instant

/**
 * Moment-level aggregate counters (OWNER-SECTION9-DECISIONS-1024 item 7): "284 Resonated", "91 I've Been There", "18 Echoes".
 * They belong to the Moment, never to a person. There is no type here that holds a number for an alias, an identity or a reader, no
 * total across Moments, and nothing that orders a feed or triggers a notification from a counter.
 */
data class MomentCounters(val resonance: Int, val beenThere: Int, val echoes: Int) {
    init { require(resonance >= 0 && beenThere >= 0 && echoes >= 0) }
}

/** What a reader may be shown for one counter. [Few] is deliberately non-numeric and carries no number. */
sealed class CountDisplay {
    /** Nobody yet. Says nothing about any person. */
    object None : CountDisplay() { override fun toString() = "None" }

    /** Some, but fewer than the privacy threshold: never a number, so a tiny pool cannot be identified (item 8). */
    object Few : CountDisplay() { override fun toString() = "Few" }

    data class Exact(val value: Int) : CountDisplay()
}

class MomentCounterView(val resonance: CountDisplay, val beenThere: CountDisplay, val echoes: CountDisplay) {
    override fun equals(other: Any?) = other is MomentCounterView && resonance == other.resonance && beenThere == other.beenThere && echoes == other.echoes
    override fun hashCode() = listOf(resonance, beenThere, echoes).hashCode()
    override fun toString() = "MomentCounterView($resonance, $beenThere, $echoes)"
}

/**
 * Small-count hiding as a pure function (ZR-4, signed Zone contract R3, Z5b = 10). K = [DEFAULT_THRESHOLD] (10) per counter per Moment,
 * Resonance, I've Been There and Echo counted separately; below K the number is hidden and the reader sees the non-numeric [CountDisplay.Few].
 * The value is ONE named constant, and the threshold stays injectable so tests can use their own. The same K applies to the author's own
 * view. K changes only by amending the contract; it may be raised, and never below [MINIMUM_THRESHOLD] (5).
 * [refreshInterval] is the contract's "refresh at most once a day": a policy field the (future) service uses to decide how often a shown
 * count may change; it is not a UI feature.
 *
 * OPEN: Z5b-zero (a count of 0 is shown as [CountDisplay.None], not "few": it reveals no person. The owner may prefer "few" for 0 too).
 */
class SmallCountPolicy(val threshold: Int = DEFAULT_THRESHOLD, val refreshInterval: Duration = Duration.ofDays(1)) {
    init { require(threshold >= MINIMUM_THRESHOLD) { "K may be raised and never lowered below $MINIMUM_THRESHOLD" } }

    fun display(count: Int): CountDisplay {
        require(count >= 0)
        return when {
            count == 0 -> CountDisplay.None
            count < threshold -> CountDisplay.Few
            else -> CountDisplay.Exact(count)
        }
    }

    fun view(c: MomentCounters) = MomentCounterView(display(c.resonance), display(c.beenThere), display(c.echoes))

    /** A shown count may change at most once per [refreshInterval]. */
    fun mayRefresh(lastShownAt: Instant?, now: Instant) = lastShownAt == null || !now.isBefore(lastShownAt.plus(refreshInterval))

    companion object {
        /** Signed: OWNER-ZONE-CONTRACT-R3-SIGNED-1024, Z5b threshold 10. */
        const val DEFAULT_THRESHOLD = 10
        const val MINIMUM_THRESHOLD = 5
    }
}
