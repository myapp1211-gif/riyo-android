package com.riyo.app.domain.location

/** Why an observation made no change. Rejected readings are discarded without a trace (nothing is written for them). */
enum class RejectReason { INVALID_POSITION, PRECISE_NOT_ENABLED, OUT_OF_ORDER, EXCLUDED_AREA }

/** Why the reducer was told there is a hole in what was observed. */
enum class GapReason { PERMISSION_REVOKED, PROVIDER_OFF, SWITCH_OFF, PAUSED, REBOOT, CLOCK_CHANGE, EXCLUDED_AREA, SILENCE, POWER_LIMITED, UNKNOWN }

sealed interface ReducerInput {
    /** A fix. The reducer rounds it to a cell itself; nothing finer than a cell leaves [PlaceEpisodeReducer.step]. */
    class Observation(val fix: LocationObservation) : ReducerInput

    /** A known hole: the open episode is closed at the last observed time, flagged interrupted, never extended (A23-7). */
    class Gap(val atMillis: Long, val reason: GapReason) : ReducerInput
}

/**
 * [writes] are the episodes to upsert (state changed, or the last-seen bucket moved). Only episodes that already reached the
 * minimum dwell are ever written: a brief pass-through leaves no record at all.
 */
class ReducerResult(val state: ReducerState, val writes: List<PlaceEpisode>, val rejected: RejectReason?)

/**
 * In-memory working state. It may hold exact times (to apply the 10-minute rule) and is never persisted; what persists is
 * the [PlaceEpisode] record at bucket resolution. After a restart, [restore] rebuilds from that record, conservatively
 * (the last-seen time becomes the start of its bucket).
 */
class ReducerState private constructor(
    internal val candidate: Candidate?,
    internal val open: OpenEpisode?,
    internal val lastAtMillis: Long?,
) {
    /** The episode in progress, if any (may not yet have reached the minimum dwell, in which case it was not written). */
    val openEpisode: PlaceEpisode? get() = open?.episode
    val isIdle: Boolean get() = candidate == null && open == null

    internal class Candidate(val cell: PlaceCell, val firstAt: Long, val lastAt: Long, val source: LocationSourceKind)
    internal class OpenEpisode(
        val episode: PlaceEpisode,
        val arrivedAt: Long,
        val lastSeenAt: Long,
        /** Consecutive observations outside the episode's cell, newest last; reset by any in-cell observation. */
        val pendingOut: List<CellObservation>,
        /** The last-seen bucket already handed out as a write, or null if none yet. */
        val writtenLastSeen: TimeBucket?,
    )

    internal fun copy(candidate: Candidate? = this.candidate, open: OpenEpisode? = this.open, lastAtMillis: Long? = this.lastAtMillis) =
        ReducerState(candidate, open, lastAtMillis)

    companion object {
        val EMPTY = ReducerState(null, null, null)

        /** Rebuild after process death from the one persisted record. Anything not OPEN is finished history. */
        fun restore(persistedOpen: PlaceEpisode?): ReducerState =
            if (persistedOpen == null || persistedOpen.state != EpisodeState.OPEN) EMPTY
            else {
                val at = persistedOpen.lastSeenBucket.startMillis
                ReducerState(null, OpenEpisode(persistedOpen, persistedOpen.arrivedBucket.startMillis, at, emptyList(), persistedOpen.lastSeenBucket), at)
            }
    }
}

/**
 * A23-10, A23-11, A23-7, A23-21: arrival -> presence/dwell -> departure, from synthetic or real observations, as a pure
 * function. Deterministic: identical inputs give identical outputs; time comes only from the inputs.
 *
 * - Arrival: two observations in the same cell at least [EpisodeRules.arrivalMinSpanMinutes] apart with none elsewhere
 *   between. A run through many cells (commuting) or a single pass never arrives.
 * - Dwell: an episode is written only from [EpisodeRules.minDwellMinutes]; shorter stays vanish without a record.
 * - Flicker: for an open episode only, the cell's one-step neighbours count as the same place.
 * - Departure: [EpisodeRules.departureObservations] consecutive observations outside; the episode ends at its last
 *   observation inside, not at the first one outside.
 * - Gaps (silence, revoke, provider off, switch off, pause, reboot, clock change, excluded area): closed there, flagged
 *   [EpisodeState.INTERRUPTED]; never extended, never interpolated.
 * - Output is OBSERVED presence only. Nothing here says anything happened.
 */
class PlaceEpisodeReducer(private val rules: EpisodeRules = EpisodeRules(), private val ids: EpisodeIdSource) {

    fun step(state: ReducerState, input: ReducerInput, exclusions: Set<PlaceCell> = emptySet()): ReducerResult {
        // "Don't record here" (the cell and its ring) wins over everything: work in progress in the area is dropped without a write, and
        // nothing is ever written for an excluded cell.
        val clean = if (exclusions.isEmpty()) state else dropExcluded(state, exclusions)
        val r = when (input) {
            is ReducerInput.Gap -> gap(clean)
            is ReducerInput.Observation -> observe(clean, input.fix, exclusions)
        }
        return if (exclusions.isEmpty()) r else ReducerResult(r.state, r.writes.filter { !ExclusionRing.covers(exclusions, it.cell) }, r.rejected)
    }

    private fun dropExcluded(state: ReducerState, exclusions: Set<PlaceCell>): ReducerState {
        val open = state.open?.takeUnless { ExclusionRing.covers(exclusions, it.episode.cell) }
        val cand = state.candidate?.takeUnless { ExclusionRing.covers(exclusions, it.cell) }
        return if (open === state.open && cand === state.candidate) state else state.copy(candidate = cand, open = open)
    }

    private fun observe(state: ReducerState, fix: LocationObservation, exclusions: Set<PlaceCell>): ReducerResult {
        val obs = fix.toCellObservation() ?: return rejected(state, RejectReason.INVALID_POSITION)
        if (obs.source == LocationSourceKind.LOCATION_FINE && !rules.allowPrecise) return rejected(state, RejectReason.PRECISE_NOT_ENABLED)
        if (ExclusionRing.covers(exclusions, obs.cell)) {
            // "Don't record here": discarded without writing; whatever was open is closed where it was last seen.
            val closed = gap(state)
            return ReducerResult(closed.state, closed.writes, RejectReason.EXCLUDED_AREA)
        }
        val last = state.lastAtMillis
        if (last != null && obs.atMillis <= last) {
            if (obs.atMillis == last) return rejected(state, RejectReason.OUT_OF_ORDER)
            // The clock went backwards: nothing after this can be trusted to order. Close, start fresh, drop the reading.
            val closed = gap(state)
            return ReducerResult(closed.state, closed.writes, RejectReason.OUT_OF_ORDER)
        }
        var working = state
        val writes = mutableListOf<PlaceEpisode>()
        if (last != null && obs.atMillis - last > rules.maxSilenceMillis) {
            val closed = gap(working)
            working = closed.state
            writes += closed.writes
        }
        val moved = apply(working, obs)
        return ReducerResult(moved.state, writes + moved.writes, null)
    }

    private fun apply(state: ReducerState, obs: CellObservation): ReducerResult {
        val open = state.open
        return if (open == null) idle(state, obs) else withOpen(state, open, obs)
    }

    private fun idle(state: ReducerState, obs: CellObservation): ReducerResult {
        val cand = state.candidate
        if (cand == null || cand.cell != obs.cell) {
            return ReducerResult(state.copy(candidate = ReducerState.Candidate(obs.cell, obs.atMillis, obs.atMillis, obs.source), lastAtMillis = obs.atMillis), emptyList(), null)
        }
        if (obs.atMillis - cand.firstAt < rules.arrivalSpanMillis) {
            return ReducerResult(state.copy(candidate = ReducerState.Candidate(cand.cell, cand.firstAt, obs.atMillis, cand.source), lastAtMillis = obs.atMillis), emptyList(), null)
        }
        val episode = PlaceEpisode(
            id = ids.next(), cell = cand.cell,
            arrivedBucket = TimeBucket.of(cand.firstAt), lastSeenBucket = TimeBucket.of(obs.atMillis), departedBucket = null,
            state = EpisodeState.OPEN, accuracyClass = PlaceEpisode.accuracyOf(cand.source), sourceKind = cand.source,
        )
        return emitIfDue(ReducerState.OpenEpisode(episode, cand.firstAt, obs.atMillis, emptyList(), null), state.copy(candidate = null, lastAtMillis = obs.atMillis))
    }

    private fun withOpen(state: ReducerState, open: ReducerState.OpenEpisode, obs: CellObservation): ReducerResult {
        val ep = open.episode
        if (obs.cell == ep.cell || obs.cell.isWithinOneStep(ep.cell)) {
            val updated = ep.copy(lastSeenBucket = maxOf(ep.lastSeenBucket, TimeBucket.of(obs.atMillis)))
            return emitIfDue(ReducerState.OpenEpisode(updated, open.arrivedAt, obs.atMillis, emptyList(), open.writtenLastSeen), state.copy(lastAtMillis = obs.atMillis))
        }
        val pending = open.pendingOut + obs
        if (pending.size < rules.departureObservations) {
            return ReducerResult(state.copy(open = ReducerState.OpenEpisode(ep, open.arrivedAt, open.lastSeenAt, pending, open.writtenLastSeen), lastAtMillis = obs.atMillis), emptyList(), null)
        }
        // Departed. The episode ends at its last observation inside; the observations outside begin whatever comes next.
        val closed = close(open, EpisodeState.CLOSED)
        var result = ReducerResult(ReducerState.EMPTY.copy(lastAtMillis = open.lastSeenAt), closed, null)
        pending.forEach { p ->
            val next = apply(result.state, p)
            result = ReducerResult(next.state, result.writes + next.writes, null)
        }
        return result
    }

    private fun gap(state: ReducerState): ReducerResult {
        val open = state.open
        val writes = if (open != null) close(open, EpisodeState.INTERRUPTED) else emptyList()
        return ReducerResult(ReducerState.EMPTY, writes, null)
    }

    /** Closes at the last observed bucket. A stay that never reached the minimum dwell leaves no record. */
    private fun close(open: ReducerState.OpenEpisode, how: EpisodeState): List<PlaceEpisode> {
        val ep = open.episode
        val done = ep.copy(departedBucket = ep.lastSeenBucket, state = how)
        return if (reachedMinDwell(open)) listOf(done) else emptyList()
    }

    /** Applied to the exact in-memory times, so a real 20-minute stay is never lost to bucket rounding. An episode already written (also after a restore) always gets its closing write. */
    private fun reachedMinDwell(open: ReducerState.OpenEpisode) =
        open.writtenLastSeen != null || open.lastSeenAt - open.arrivedAt >= rules.minDwellMillis

    private fun emitIfDue(open: ReducerState.OpenEpisode, base: ReducerState): ReducerResult {
        val ep = open.episode
        val due = reachedMinDwell(open) && open.writtenLastSeen != ep.lastSeenBucket
        val kept = if (due) ReducerState.OpenEpisode(ep, open.arrivedAt, open.lastSeenAt, open.pendingOut, ep.lastSeenBucket) else open
        return ReducerResult(base.copy(open = kept), if (due) listOf(ep) else emptyList(), null)
    }

    private fun rejected(state: ReducerState, why: RejectReason) = ReducerResult(state, emptyList(), why)
}
