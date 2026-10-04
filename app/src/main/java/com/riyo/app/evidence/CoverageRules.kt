package com.riyo.app.evidence

/**
 * Coverage intervals from Phase 1's own records (Freeze §10). Pure.
 *
 * - COVERED: source permitted and liveness confirmed throughout.
 * - NOT_OBSERVED: positive evidence of a gap while permitted (Phase 1 blind periods: listener lost, process frozen).
 * - NOT_PERMITTED: permission or consent absent or revoked, Riyo paused by the user, capture locked.
 * - SOURCE_UNAVAILABLE: permitted, but the source failed to supply data.
 * - DELAYED: data arrived late (provisional). Not emitted by a 2A producer yet; reserved for late-arriving sources.
 * - UNKNOWN: no record. Never stored as an interval: absence of a record *is* UNKNOWN.
 *
 * Overlaps resolve by [CoverageState.PRECEDENCE]; adjacent equal pieces merge.
 */
object CoverageRules {
    /** A permission/consent state change, recorded by Riyo Core (the only record of it). */
    data class Transition(val at: Long, val permitted: Boolean, val reason: String)
    data class Gap(val start: Long, val end: Long?, val reason: String)

    const val SOURCE_NOTIFICATIONS = "notifications"
    const val SOURCE_USAGE = "usage_stats"

    /**
     * Dio: from the first moment Riyo saw its listener alive until [now]: COVERED, overlaid by Phase 1 blind periods
     * (NOT_OBSERVED) and by not-permitted spans (NOT_PERMITTED).
     */
    fun dio(firstAliveAt: Long?, blind: List<Gap>, transitions: List<Transition>, now: Long): List<CoverageInterval> {
        if (firstAliveAt == null || firstAliveAt >= now) return emptyList()
        val pieces = ArrayList<Piece>()
        pieces += Piece(firstAliveAt, now, CoverageState.COVERED, "listener_alive")
        blind.forEach { g -> pieces += Piece(g.start, g.end ?: now, CoverageState.NOT_OBSERVED, g.reason) }
        pieces += notPermitted(transitions, now)
        return resolve(pieces, Domain.DIO, SOURCE_NOTIFICATIONS, RetentionClass.NOTIFICATION_CONTENT, floor = firstAliveAt, now = now)
    }

    /**
     * Fio: COVERED where Usage data was actually measured (per day, from Phase 1's `measuredFrom` to what was collected),
     * NOT_PERMITTED while Usage access was off, SOURCE_UNAVAILABLE where collection failed.
     */
    fun fio(measured: List<LongRange>, failures: List<LongRange>, transitions: List<Transition>, now: Long): List<CoverageInterval> {
        if (measured.isEmpty() && transitions.isEmpty()) return emptyList()
        val pieces = ArrayList<Piece>()
        measured.forEach { pieces += Piece(it.first, minOf(it.last, now), CoverageState.COVERED, "usage_measured") }
        failures.forEach { pieces += Piece(it.first, minOf(it.last, now), CoverageState.SOURCE_UNAVAILABLE, "usage_collect_failed") }
        pieces += notPermitted(transitions, now)
        val floor = pieces.minOfOrNull { it.start } ?: return emptyList()
        return resolve(pieces, Domain.FIO, SOURCE_USAGE, RetentionClass.USAGE_SESSIONS, floor = floor, now = now)
    }

    /** The state reported over [start, end): any part without a record counts as UNKNOWN; COVERED only if all of it is. */
    fun stateOver(intervals: List<CoverageInterval>, start: Long, end: Long): CoverageState {
        val inside = intervals.filter { it.end > start && it.start < end }.sortedBy { it.start }
        val states = inside.map { it.state }.toMutableSet()
        var cursor = start
        for (i in inside) { if (i.start > cursor) states += CoverageState.UNKNOWN; cursor = maxOf(cursor, i.end) }
        if (cursor < end) states += CoverageState.UNKNOWN
        return CoverageState.reported(states)
    }

    // ------------------------------------------------------------------ internals

    private data class Piece(val start: Long, val end: Long, val state: CoverageState, val reason: String)

    private fun notPermitted(transitions: List<Transition>, now: Long): List<Piece> {
        val out = ArrayList<Piece>()
        var offSince: Transition? = null
        for (t in transitions.sortedBy { it.at }) {
            if (!t.permitted && offSince == null) offSince = t
            else if (t.permitted && offSince != null) { out += Piece(offSince.at, t.at, CoverageState.NOT_PERMITTED, offSince.reason); offSince = null }
        }
        offSince?.let { out += Piece(it.at, now, CoverageState.NOT_PERMITTED, it.reason) }
        return out
    }

    private fun resolve(pieces: List<Piece>, domain: Domain, source: String, retention: RetentionClass, floor: Long, now: Long): List<CoverageInterval> {
        val bounds = (pieces.flatMap { listOf(it.start, it.end) } + floor + now).filter { it in floor..now }.distinct().sorted()
        val out = ArrayList<CoverageInterval>()
        for (i in 0 until bounds.size - 1) {
            val s = bounds[i]; val e = bounds[i + 1]
            val here = pieces.filter { it.start <= s && it.end >= e && it.end > it.start }
            if (here.isEmpty()) continue                                          // no record: UNKNOWN, not stored
            val state = CoverageState.reported(here.map { it.state })
            val reason = here.first { it.state == state }.reason
            val last = out.lastOrNull()
            if (last != null && last.end == s && last.state == state && last.reason == reason) out[out.size - 1] = last.copy(end = e)
            else out += CoverageInterval(domain, source, s, e, state, reason, retention)
        }
        return out
    }
}
