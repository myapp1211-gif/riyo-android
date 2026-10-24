package com.riyo.app.domain.zone

import java.time.Instant

/**
 * What the feed may know about a Moment when choosing it: its id, who wrote it (only so a reader never gets their own), when, and its
 * moderation state. Deliberately NO counters, reactions, alias or author history: the draw cannot be ordered by popularity or by person
 * because the data it would need is not in the type (draft 9, ZT10).
 */
data class FeedCandidate(val id: MomentId, val author: ZoneKeyHash, val postedAt: Instant, val state: ModerationState)

/**
 * The finite daily draw (draft 9): at most [ZoneLimits.feedPerDay] Moments a day, a fair random draw from Moments that are visible,
 * past the go-live delay, inside the expiry age, not the reader's own and never shown to this reader before. No ranking, no trending,
 * no "for you", no next page: the result is the whole day.
 *
 * Z11 signed as starting figures (12 a day). OPEN: Z-go-live-delay, OPEN: Z-expiry (30 days) - PROPOSED placeholders from [ZoneLimits].
 * OPEN: Z-feed-theme (a theme filter is a later question and is not offered).
 */
class FeedPolicy(private val limits: ZoneLimits) {

    /**
     * @param seenEver Moments this reader was shown on any earlier day.
     * @param shownToday Moments already drawn for this reader today (kept as drawn; they count against the cap).
     */
    fun select(
        candidates: List<FeedCandidate>,
        seenEver: Set<MomentId>,
        shownToday: List<MomentId>,
        viewer: ZoneKeyHash,
        now: Instant,
        random: ZoneRandom,
    ): List<MomentId> {
        val already = shownToday.take(limits.feedPerDay)
        val room = limits.feedPerDay - already.size
        if (room <= 0) return already
        val liveFrom = now.minus(limits.goLiveDelay)
        val oldest = now.minus(limits.expiry)
        val pool = candidates.filter {
            it.state == ModerationState.VISIBLE && it.author != viewer &&
                !it.postedAt.isAfter(liveFrom) && it.postedAt.isAfter(oldest) &&
                it.id !in seenEver && it.id !in already
        }.map { it.id }.distinct().toMutableList()
        // Fisher-Yates over the injected source; nothing about the Moments influences the order.
        val drawn = ArrayList<MomentId>()
        while (drawn.size < room && pool.isNotEmpty()) {
            val i = random.nextInt(pool.size)
            drawn += pool[i]
            pool[i] = pool[pool.size - 1]
            pool.removeAt(pool.size - 1)
        }
        return already + drawn
    }
}
