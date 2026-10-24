package com.riyo.app.domain.location

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * A23-14 (owner answer 3): episodes are kept 30 days, never more than a hard cap of 90 even if the owner raises it. Pure
 * functions over an injected clock; the physical delete is the caller's, and this is exactly what it must remove.
 * Labels, exclusions and hidden flags (class U) are never removed by retention.
 */
object LocationRetention {
    const val DEFAULT_DAYS = 30
    const val HARD_CAP_DAYS = 90
    const val COVERAGE_DAYS = 90
    const val STALE_OPEN_HOURS = 24
    private const val DAY_MILLIS = 86_400_000L
    private const val HOUR_MILLIS = 3_600_000L

    /** A request below 1 falls back to the default (never "keep nothing silently", never "keep forever"); above the cap it is the cap. */
    fun effectiveDays(requested: Int): Int = if (requested < 1) DEFAULT_DAYS else minOf(requested, HARD_CAP_DAYS)

    /** An episode lives until the end of its last observed bucket has aged past the window. */
    fun isExpired(episode: PlaceEpisode, nowMillis: Long, requestedDays: Int = DEFAULT_DAYS): Boolean =
        nowMillis - episode.lastSeenBucket.endMillis > effectiveDays(requestedDays) * DAY_MILLIS

    /** An episode still OPEN after 24 hours without a new observation is closed INTERRUPTED at its last observation. */
    fun closeStaleOpen(episodes: List<PlaceEpisode>, nowMillis: Long): List<PlaceEpisode> = episodes.map { e ->
        if (e.state == EpisodeState.OPEN && nowMillis - e.lastSeenBucket.endMillis > STALE_OPEN_HOURS * HOUR_MILLIS)
            e.copy(departedBucket = e.lastSeenBucket, state = EpisodeState.INTERRUPTED)
        else e
    }

    class Outcome(val snapshot: LocationSnapshot, val removedEpisodes: Int, val removedCoverageDays: Int)

    /** The whole daily pass: close stale open episodes, then remove everything past the window. */
    fun run(s: LocationSnapshot, nowMillis: Long, zone: ZoneId, requestedDays: Int = DEFAULT_DAYS): Outcome {
        val closed = closeStaleOpen(s.episodes, nowMillis)
        val keptEpisodes = closed.filterNot { isExpired(it, nowMillis, requestedDays) }
        val today: LocalDate = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val oldestCoverage = today.minusDays(COVERAGE_DAYS.toLong())
        val keptDays = s.coverageDays.filterNot { it.date.isBefore(oldestCoverage) }
        return Outcome(
            s.copy(episodes = keptEpisodes, coverageDays = keptDays),
            removedEpisodes = s.episodes.size - keptEpisodes.size,
            removedCoverageDays = s.coverageDays.size - keptDays.size,
        )
    }
}
