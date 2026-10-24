package com.riyo.app.domain.location

import com.riyo.app.evidence.Provenance

enum class EpisodeState { OPEN, CLOSED, INTERRUPTED }

/** A23-9: no metres are ever stored; only which kind of source produced the observation. */
enum class AccuracyClass { COARSE, PRECISE_SOURCE }

/**
 * A23-9: exactly this and nothing else per episode. A place episode is OBSERVED presence in a cell. It is never proof that
 * something happened (A23-10): no event, meal, meeting, visit to a named business or Moment follows from it.
 *
 * INTENDED ENTITY SHAPE (design note only; no Room, no schema change in this slice): table `place_episodes`, columns
 * id TEXT PK (UUID), cellLat INT, cellLon INT, arrivedBucket INT (15-minute index, UTC) + arrivedLocalDate TEXT (for grouping),
 * lastSeenBucket INT, departedBucket INT NULL, state TEXT, accuracyClass TEXT, provenance TEXT ('OBSERVED'),
 * sourceKind TEXT ('LOCATION_COARSE' | 'LOCATION_FINE'), labelId TEXT NULL. No latitude/longitude column, no timestamp finer
 * than a bucket, no accuracy in metres. Dwell duration is derived ([dwellMinutes]), never stored.
 *
 * A closed or interrupted episode ends at the last time it was actually observed in the cell ([lastSeenBucket]); it is never
 * extended to a guessed departure (A23-7).
 */
data class PlaceEpisode(
    val id: String,
    val cell: PlaceCell,
    val arrivedBucket: TimeBucket,
    val lastSeenBucket: TimeBucket,
    val departedBucket: TimeBucket?,
    val state: EpisodeState,
    val accuracyClass: AccuracyClass,
    val sourceKind: LocationSourceKind,
    val labelId: String? = null,
) {
    init {
        require(id.isNotBlank()) { "episode id" }
        require(lastSeenBucket >= arrivedBucket) { "last seen cannot precede arrival" }
        when (state) {
            EpisodeState.OPEN -> require(departedBucket == null) { "an open episode has no departure" }
            EpisodeState.CLOSED, EpisodeState.INTERRUPTED ->
                require(departedBucket == lastSeenBucket) { "an episode ends at its last observation, never later" }
        }
        require(accuracyClass == accuracyOf(sourceKind)) { "accuracy class follows the source" }
    }

    /** Always OBSERVED: presence in a cell was seen, nothing was inferred (Freeze section 9). UNKNOWN is never provenance. */
    val provenance: Provenance get() = Provenance.OBSERVED

    /** Derived, bucket resolution (15 minutes). Open episodes count to the last observation, never to now. */
    val dwellMinutes: Long get() = arrivedBucket.minutesUntil(departedBucket ?: lastSeenBucket)

    companion object {
        fun accuracyOf(source: LocationSourceKind): AccuracyClass =
            if (source == LocationSourceKind.LOCATION_FINE) AccuracyClass.PRECISE_SOURCE else AccuracyClass.COARSE
    }
}

/** Injected so tests (and later the app) control identifiers. The app supplies random UUIDs. */
fun interface EpisodeIdSource { fun next(): String }

/**
 * A23-11 tolerances: engineering configuration, not rules. Changing a figure here does not change what Riyo claims,
 * collects or retains. [allowPrecise] stays false until the owner says yes to a precise permission (answer 2).
 */
data class EpisodeRules(
    /** Arrival: a second in-cell observation at least this long after the first. */
    val arrivalMinSpanMinutes: Int = 10,
    /** An episode exists for the rest of the app (is written, shown) only from this dwell. Shorter stays are never stored. */
    val minDwellMinutes: Int = 20,
    /** Departure: this many consecutive observations outside the cell (and its one-step neighbours). */
    val departureObservations: Int = 2,
    /** Silence longer than this between observations is a gap: an open episode is closed at the last observation. */
    val maxSilenceMinutes: Int = 45,
    val allowPrecise: Boolean = false,
) {
    init {
        require(arrivalMinSpanMinutes > 0 && minDwellMinutes > 0 && departureObservations >= 1 && maxSilenceMinutes > 0)
    }
    internal val arrivalSpanMillis get() = arrivalMinSpanMinutes * 60_000L
    internal val minDwellMillis get() = minDwellMinutes * 60_000L
    internal val maxSilenceMillis get() = maxSilenceMinutes * 60_000L
}
