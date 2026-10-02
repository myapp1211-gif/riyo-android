package com.riyo.app.domain.life

import com.riyo.app.domain.behaviour.Confidence
import com.riyo.app.domain.behaviour.SrioText
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/*
 * Phase F — LIFE STATE. A pure function of the user's own days, their patterns, completeness and
 * yesterday's state. The slow parts (roots, trunk, season) move gradually by design: one unusual day
 * barely moves them, a persistent week does, and recovery is just as gradual. Nothing is a diagnosis.
 */

data class TimeReturned(val minutesPerDay: Int, val toSteps: Int?, val toFocus: Int?, val toEarlierRest: Int?) {
    val unattributed: Int get() = (minutesPerDay - (toSteps ?: 0) - (toFocus ?: 0) - (toEarlierRest ?: 0)).coerceAtLeast(0)
}

data class LifeReading(
    val state: LifeState,
    val patterns: List<LifePattern>,
    val associations: List<LifeAssociation>,
    val returned: TimeReturned?,
    /** The one sentence under the tree. */
    val sentence: LifeSentence,
)

object LifeStateEngine {
    const val ROOT_ALPHA = 0.12f
    const val TRUNK_ALPHA = 0.08f
    const val SEASON_PERSISTENCE = 7L
    const val SEASON_LOCK = 7L

    fun completeness(days: List<LifeDay>, usageAccess: Boolean, notificationsOnly: Boolean, upTo: LocalDate): Completeness {
        val measured = days.count { it.measured && it.day <= upTo }
        return when {
            !usageAccess && notificationsOnly -> Completeness.LIMITED
            measured < 2 -> Completeness.INSUFFICIENT
            measured < 7 || days.filter { it.day > upTo.minusDays(7) && it.day <= upTo }.any { !it.measured } -> Completeness.PARTIAL
            else -> Completeness.FULL
        }
    }

    private fun clamp(v: Double) = v.coerceIn(0.0, 1.0).toFloat()
    private fun ema(prev: Float?, target: Float?, alpha: Float): Float? = when {
        target == null -> prev
        prev == null -> 0.5f + (target - 0.5f) * 0.5f              // a new tree starts near neutral
        else -> prev + alpha * (target - prev)
    }

    /** Recent (3-day) deviation of a signal, for the targets the slow parts move towards. */
    private fun recentZ(days: List<LifeDay>, s: Signal, d: LocalDate, zone: ZoneId): Double? {
        val base = LifeBaseline.of(days, s, d.minusDays(2), zone) ?: return null
        val v = LifeBaseline.rolling(days, s, d, 3, zone) ?: return null
        return LifeBaseline.z(v, base, s.floor)
    }

    fun read(
        days: List<LifeDay>, day: LocalDate, zone: ZoneId, prev: LifeState?,
        usageAccess: Boolean, notificationsOnly: Boolean, cfg: LifeConfig = LifeConfig(),
    ): LifeReading {
        val sorted = days.filter { it.day <= day }.sortedBy { it.day }
        val completeness = completeness(sorted, usageAccess, notificationsOnly, day)
        val patterns = if (completeness == Completeness.INSUFFICIENT || completeness == Completeness.LIMITED) emptyList()
            else LifePatternEngine.detect(sorted, day, zone, cfg)
        val types = patterns.map { it.type }.toSet()
        val today = sorted.lastOrNull { it.day == day }

        // ROOTS: recovery foundations (rest consistency, late nights, rest length). Slow.
        val restStarts = sorted.filter { it.day > day.minusDays(7) }.mapNotNull { LifeDayAggregator.restStartMinutes(it, zone) }
        val consistency = LifeBaseline.stats(restStarts)?.takeIf { restStarts.size >= 3 }?.let { clamp(1 - it.mad / 180.0).toDouble() }
        val late = recentZ(sorted, Signal.LATE_NIGHT, day, zone)?.let { clamp(1 - maxOf(0.0, it) / 3).toDouble() }
        val rest = recentZ(sorted, Signal.REST, day, zone)?.let { clamp(0.5 + it / 4).toDouble() }
        val rootTarget = listOfNotNull(consistency, late, rest).takeIf { it.isNotEmpty() }?.average()?.toFloat()
        val root = ema(prev?.root, rootTarget, ROOT_ALPHA)

        // TRUNK: overall rhythm (first-use steadiness, fragmentation, switching). Slower.
        val firsts = sorted.filter { it.day > day.minusDays(7) }.mapNotNull { it.firstUseMin?.toDouble() }
        val steady = LifeBaseline.stats(firsts)?.takeIf { firsts.size >= 3 }?.let { clamp(1 - it.mad / 180.0).toDouble() }
        val frag = recentZ(sorted, Signal.CHECKS, day, zone)?.let { clamp(1 - maxOf(0.0, it) / 3).toDouble() }
        val sw = recentZ(sorted, Signal.SWITCHES, day, zone)?.let { clamp(1 - maxOf(0.0, it) / 3).toDouble() }
        val trunkTarget = listOfNotNull(steady, frag, sw).takeIf { it.isNotEmpty() }?.average()?.toFloat()
        val trunk = ema(prev?.trunk, trunkTarget, TRUNK_ALPHA)

        val water = recentZ(sorted, Signal.REST, day, zone)?.let { clamp(0.5 + it / 4) }?.let { t -> prev?.water?.let { it + 0.25f * (t - it) } ?: t }

        // BRANCHES: each domain over 14 days against its own usual; no evidence → not measured.
        val branches = Domain.entries.associateWith { dom ->
            val s = Signal.forDomain(dom) ?: return@associateWith BranchState.UNKNOWN
            val base = LifeBaseline.of(sorted, s, day.minusDays(13), zone) ?: return@associateWith BranchState.UNKNOWN
            val recent = sorted.filter { it.day > day.minusDays(14) && it.measured }.mapNotNull { s.of(it, zone) }
            if (recent.size < cfg.minWindow) return@associateWith BranchState.UNKNOWN
            val z = LifeBaseline.z(recent.average(), base, s.floor)
            val wasQuiet = prev?.branches?.get(dom) == BranchState.QUIET
            when {
                z >= 1.0 && recent.count { LifeBaseline.z(it, base, s.floor) >= 1.0 } >= recent.size / 2 -> BranchState.GROWING
                z >= 0.5 -> if (wasQuiet) BranchState.RECOVERING else BranchState.MORE_ACTIVE
                z <= -1.0 -> BranchState.QUIET
                else -> if (wasQuiet) BranchState.RECOVERING else BranchState.STABLE
            }
        }

        val leaf = today?.let { leafOf(sorted, it, zone) }
        val mood = mood(completeness, types, today, sorted, zone)
        val (season, since, cand, candSince) = season(prev, patterns, branches, day)
        val (atmosphere, intensity) = atmosphere(patterns)
        val evidence = patterns.sumOf { it.persistence }
        val confidence = patterns.maxOfOrNull { it.confidence.ordinal }?.let { Confidence.entries[it] }
            ?: if (completeness == Completeness.FULL) Confidence.LOW else Confidence.INSUFFICIENT_DATA
        val measuredDays = sorted.count { it.measured }
        val growth = (measuredDays / 28f).coerceIn(0f, 1f)
        val fallen = leaf == LeafType.FRAGMENTED || leaf == LeafType.DIGITALLY_FULL
        val soil = ((prev?.soil ?: 0f) * 0.985f + if (fallen) 0.04f else 0f).coerceIn(0f, 1f)
        val returned = timeReturned(sorted, day, zone, cfg)

        val state = LifeState(day, mood, root, trunk, water, branches, leaf, season, since, cand, candSince, atmosphere, intensity,
            confidence, completeness, evidence, growth, soil, returned?.minutesPerDay)
        return LifeReading(state, patterns, LifePatternEngine.associations(patterns), returned, sentence(state, patterns, returned))
    }

    /** Each day a leaf; the type describes the day's shape, never its worth. */
    fun leafOf(days: List<LifeDay>, d: LifeDay, zone: ZoneId): LeafType? {
        if (!d.measured) return null
        fun z(s: Signal): Double? { val b = LifeBaseline.of(days, s, d.day, zone) ?: return null; val v = s.of(d, zone) ?: return null; return LifeBaseline.z(v, b, s.floor) }
        val focus = d.longestFocusMs ?: 0L
        val workShare = d.domainMinutes[Domain.WORK]?.let { w -> w.toDouble() / maxOf(1, d.domainMinutes.values.sum()) } ?: 0.0
        val checks = z(Signal.CHECKS); val switches = z(Signal.SWITCHES); val screen = z(Signal.SCREEN); val lateZ = z(Signal.LATE_NIGHT)
        return when {
            // A long, low-switching day is focused (even with a lot of screen time: work-heavy is not "digitally full").
            focus >= 45 * 60_000L && (switches ?: 0.0) <= 0.5 && (checks ?: 0.0) <= 0.5 -> LeafType.FOCUSED
            workShare >= 0.5 && (switches ?: 0.0) <= 0.5 -> LeafType.FOCUSED
            (z(Signal.STEPS) ?: 0.0) >= 1.0 -> LeafType.ACTIVE
            (checks ?: 0.0) >= 1.5 || (z(Signal.REPEATED) ?: 0.0) >= 1.5 || (switches ?: 0.0) >= 1.5 -> LeafType.FRAGMENTED
            (screen ?: 0.0) >= 1.5 && (lateZ ?: 0.0) >= 1.0 -> LeafType.DIGITALLY_FULL
            (z(Signal.REST) ?: 0.0) >= 1.0 || (z(Signal.AWAY) ?: 0.0) >= 1.0 -> LeafType.RECOVERY
            (z(Signal.RELATIONSHIPS) ?: 0.0) >= 1.0 -> LeafType.CONNECTED
            listOfNotNull(checks, switches, screen).let { it.isNotEmpty() && it.all { v -> abs(v) < 1.0 } } -> LeafType.STABLE
            else -> LeafType.MIXED
        }
    }

    private fun mood(c: Completeness, t: Set<LifePatternType>, today: LifeDay?, days: List<LifeDay>, zone: ZoneId): LifeMood = when {
        c == Completeness.INSUFFICIENT || c == Completeness.LIMITED -> LifeMood.FORMING
        LifePatternType.RECOVERY in t -> LifeMood.RECOVERING
        LifePatternType.LATE_RHYTHM in t -> LifeMood.LATE_RHYTHM
        LifePatternType.FRAGMENTED in t || LifePatternType.SWITCHING in t -> LifeMood.FRAGMENTED
        LifePatternType.RHYTHM_UNSTABLE in t -> LifeMood.UNSTABLE_RHYTHM
        LifePatternType.REST_LONGER in t || LifePatternType.EARLIER_NIGHTS in t -> LifeMood.RESTORATIVE
        LifePatternType.DEEP_FOCUS in t -> LifeMood.FOCUSED
        LifePatternType.MORE_ACTIVE in t -> LifeMood.ACTIVE
        LifePatternType.TIME_RETURNED in t -> LifeMood.RESTORATIVE
        LifePatternType.RHYTHM_STABLE in t -> LifeMood.BALANCED
        heavy(days, today, zone) -> LifeMood.DIGITALLY_HEAVY
        // Contract v4: no evidence for a mood is not "Calm". It stays unknown (forming) until a pattern says otherwise.
        else -> LifeMood.FORMING
    }

    /** Digitally full: screen and late nights both persistently above usual, and not mostly work. */
    private fun heavy(days: List<LifeDay>, today: LifeDay?, zone: ZoneId): Boolean {
        today ?: return false
        val s = LifePatternEngine.deviations(days, Signal.SCREEN, today.day, zone) ?: return false
        val workShare = days.filter { it.day > today.day.minusDays(7) }.let { w ->
            w.sumOf { it.domainMinutes[Domain.WORK] ?: 0 }.toDouble() / maxOf(1, w.sumOf { it.domainMinutes.values.sum() })
        }
        return s.second.count { it.second >= 1.5 } >= 4 && workShare < 0.5
    }

    private data class SeasonStep(val season: Season?, val since: LocalDate?, val candidate: Season?, val candidateSince: LocalDate?)

    /** Behaviour-driven seasons with hysteresis: a candidate must hold for a week, and a season lasts at least a week. */
    private fun season(prev: LifeState?, patterns: List<LifePattern>, branches: Map<Domain, BranchState>, day: LocalDate): SeasonStep {
        val persistent = patterns.filter { it.confidence.ordinal >= Confidence.LOW.ordinal }
        val growing = persistent.count { it.type in LifePatternEngine.GROWING }
        val settling = persistent.count { it.type in LifePatternEngine.SETTLING }
        val quiet = branches.values.count { it == BranchState.QUIET }
        val candidate = when {
            growing >= 2 && settling == 0 -> Season.SPRING
            (LifePatternType.RHYTHM_STABLE in persistent.map { it.type }) && settling == 0 &&
                persistent.any { it.type == LifePatternType.DEEP_FOCUS || it.type == LifePatternType.MORE_ACTIVE } -> Season.SUMMER
            quiet >= 3 && growing == 0 -> Season.WINTER
            settling >= 1 && (prev?.season == Season.SUMMER || prev?.season == Season.SPRING) -> Season.AUTUMN
            else -> prev?.season
        }
        val current = prev?.season
        if (candidate == null || candidate == current) return SeasonStep(current, prev?.seasonSince, null, null)
        val candSince = if (prev?.seasonCandidate == candidate) prev.candidateSince ?: day else day
        val locked = prev?.seasonSince?.let { day < it.plusDays(SEASON_LOCK) } ?: false
        return if (!locked && day >= candSince.plusDays(SEASON_PERSISTENCE - 1)) SeasonStep(candidate, day, null, null)
        else SeasonStep(current, prev?.seasonSince, candidate, candSince)
    }

    /** Overlay intensity = magnitude × persistence × confidence, clamped. Never storms for screen time. */
    private fun atmosphere(patterns: List<LifePattern>): Pair<Atmosphere, Float> {
        fun weight(p: LifePattern) = ((p.persistence.toFloat() / maxOf(1, p.of)) * (0.5f + 0.25f * p.confidence.ordinal)).coerceIn(0f, 1f)
        val byType = patterns.associateBy { it.type }
        return when {
            byType[LifePatternType.LATE_RHYTHM] != null -> Atmosphere.RESTLESS_NIGHT to weight(byType.getValue(LifePatternType.LATE_RHYTHM))
            byType[LifePatternType.FRAGMENTED] != null -> Atmosphere.MIST to weight(byType.getValue(LifePatternType.FRAGMENTED))
            byType[LifePatternType.SWITCHING] != null -> Atmosphere.WIND to weight(byType.getValue(LifePatternType.SWITCHING))
            byType[LifePatternType.DEEP_FOCUS] != null -> Atmosphere.STILL to weight(byType.getValue(LifePatternType.DEEP_FOCUS))
            byType[LifePatternType.RHYTHM_UNSTABLE] != null -> Atmosphere.SOFT_CLOUD to weight(byType.getValue(LifePatternType.RHYTHM_UNSTABLE))
            else -> Atmosphere.CLEAR to 0f
        }
    }

    /**
     * Time returned (plan §7.8): this week's away time above the user's own usual, only with a baseline
     * and persistence, and attributed only to measured things in that time.
     */
    fun timeReturned(days: List<LifeDay>, day: LocalDate, zone: ZoneId, cfg: LifeConfig = LifeConfig()): TimeReturned? {
        val (base, zs, recent) = LifePatternEngine.deviations(days, Signal.AWAY, day, zone, cfg) ?: return null
        if (zs.count { it.second > 0.5 } < cfg.persistent) return null
        val extra = (recent - base.median).toInt()
        if (extra < 10) return null
        fun delta(s: Signal): Double? {
            val b = LifeBaseline.of(days, s, day.minusDays(cfg.window.toLong() - 1), zone) ?: return null
            val r = LifeBaseline.rolling(days, s, day, cfg.window, zone) ?: return null
            return r - b.median
        }
        val walk = delta(Signal.STEPS)?.let { (it / 100).toInt() }?.takeIf { it > 0 }
        val focus = delta(Signal.FOCUS)?.toInt()?.takeIf { it > 0 }
        val earlier = delta(Signal.REST_START)?.let { (-it).toInt() }?.takeIf { it > 0 }
        fun cap(v: Int?, left: Int) = v?.coerceAtMost(left)
        var left = extra
        val w = cap(walk, left); left -= w ?: 0
        val f = cap(focus, left); left -= f ?: 0
        val e = cap(earlier, left)
        return TimeReturned(extra, w, f, e)
    }

    /** The one sentence under the tree: an observation first, worded by the policy. */
    fun sentence(s: LifeState, patterns: List<LifePattern>, returned: TimeReturned?): LifeSentence {
        fun obs(text: String, c: Confidence) = HealthLanguagePolicy.gate(LifeSentence(text, ClaimType.OBSERVATION, c))
        when (s.completeness) {
            Completeness.INSUFFICIENT -> return LifeSentence(Completeness.INSUFFICIENT.sentence, ClaimType.OBSERVATION, Confidence.INSUFFICIENT_DATA)
            Completeness.LIMITED -> return LifeSentence(Completeness.LIMITED.sentence, ClaimType.OBSERVATION, Confidence.INSUFFICIENT_DATA)
            else -> {}
        }
        val by = patterns.sortedByDescending { it.confidence.ordinal * 10 + it.persistence }
        for (p in by) {
            val n = "${p.persistence} of the last ${p.of}"
            val text = when (p.type) {
                LifePatternType.LATE_RHYTHM -> "Your phone was active later than usual on $n nights."
                LifePatternType.EARLIER_NIGHTS -> "Your evenings have been quieter this week."
                LifePatternType.RHYTHM_STABLE -> "Your rhythm has been steadier this week."
                LifePatternType.RHYTHM_UNSTABLE -> "Your rhythm has been shifting from night to night lately."
                LifePatternType.FRAGMENTED -> "You've had more fragmented periods than usual on $n days."
                LifePatternType.CALMER -> "You've had fewer fragmented periods lately."
                LifePatternType.SWITCHING -> "You've switched between apps more than usual on $n days."
                LifePatternType.DEEP_FOCUS -> "You've had longer uninterrupted stretches this week."
                LifePatternType.MORE_ACTIVE -> "You've been on the move more than usual this week."
                LifePatternType.LESS_ACTIVE -> "Your step count has been lower than your usual on $n days."
                LifePatternType.REST_LONGER -> "Your estimated rest window has been longer this week."
                LifePatternType.REST_SHORTER -> "Your estimated rest window has been shorter on $n nights."
                LifePatternType.TIME_RETURNED -> returned?.let { "About ${SrioText.duration(it.minutesPerDay * 60_000L)} a day returned to life this week." }
                    ?: "You've spent more time away from your phone this week."
                LifePatternType.LESS_AWAY -> "You've had less time away from your phone than usual on $n days."
                LifePatternType.USUAL_QUIET_LOST -> p.hour?.let { "Your usually quiet ${SrioText.window(it, it + 1)} hour had phone activity on $n days." }
                LifePatternType.RECOVERY -> "A pattern from last week has settled back to your usual."
                LifePatternType.DOMAIN_UP, LifePatternType.DOMAIN_DOWN -> null
            } ?: continue
            obs(text, p.confidence)?.let { return it }
        }
        return LifeSentence("Your days have been close to your usual.", ClaimType.OBSERVATION, s.confidence)
    }
}
