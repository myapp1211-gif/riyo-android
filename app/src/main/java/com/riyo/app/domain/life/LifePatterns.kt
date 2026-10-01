package com.riyo.app.domain.life

import com.riyo.app.domain.behaviour.Confidence
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/*
 * Phases D–E — PERSONAL BASELINE → DEVIATION → PERSISTENCE → TREND → ASSOCIATION → CONFIDENCE.
 *
 * The user is compared with the user: robust median and MAD per signal over their own recent days,
 * weekday and weekend apart once each has enough days. A pattern needs PERSISTENCE (k of n recent
 * days beyond one robust deviation), so one unusual day never becomes a pattern. Two patterns that
 * move together are an ASSOCIATION, worded as such; never a cause.
 */

/** What Life Tree measures per day. [floor] keeps tiny baselines from exaggerating deviations. */
enum class Signal(val label: String, val unit: String, val floor: Double) {
    SCREEN("Screen time", "min", 20.0),
    CHECKS("Checks", "", 4.0),
    SWITCHES("App switches", "", 8.0),
    REPEATED("Repeated short sessions", "", 2.0),
    LATE_NIGHT("Late-night phone time", "min", 10.0),
    FOCUS("Longest uninterrupted stretch", "min", 10.0),
    REST("Rest window (estimated)", "min", 30.0),
    REST_START("Rest window start (estimated)", "min", 30.0),
    AWAY("Time away from the phone", "min", 20.0),
    STEPS("Steps", "", 800.0),
    WORK("Work apps", "min", 10.0),
    RELATIONSHIPS("Messaging and social apps", "min", 10.0),
    LEARNING("Learning and reading apps", "min", 10.0),
    CREATION("Photo apps", "min", 5.0),
    DIGITAL("Video, music and games", "min", 10.0),
    PERSONAL("Money, shopping and maps", "min", 5.0);

    fun of(d: LifeDay, zone: ZoneId): Double? = when (this) {
        SCREEN -> d.screenMs?.let { it / 60_000.0 }
        CHECKS -> d.checks?.toDouble()
        SWITCHES -> d.switches?.toDouble()
        REPEATED -> d.repeatedRuns?.toDouble()
        LATE_NIGHT -> d.lateNightMs?.let { it / 60_000.0 }
        FOCUS -> d.longestFocusMs?.let { it / 60_000.0 }
        REST -> d.restMs?.let { it / 60_000.0 }
        REST_START -> LifeDayAggregator.restStartMinutes(d, zone)
        AWAY -> d.awayMs?.let { it / 60_000.0 }
        STEPS -> d.steps?.toDouble()
        WORK -> domain(d, Domain.WORK)
        RELATIONSHIPS -> domain(d, Domain.RELATIONSHIPS)
        LEARNING -> domain(d, Domain.LEARNING)
        CREATION -> domain(d, Domain.CREATION)
        DIGITAL -> domain(d, Domain.DIGITAL)
        PERSONAL -> domain(d, Domain.PERSONAL)
    }

    private fun domain(d: LifeDay, dom: Domain): Double? = if (d.domainMinutes.isEmpty()) null else (d.domainMinutes[dom] ?: 0).toDouble()

    companion object {
        fun forDomain(d: Domain): Signal? = when (d) {
            Domain.WORK -> WORK; Domain.RELATIONSHIPS -> RELATIONSHIPS; Domain.LEARNING -> LEARNING; Domain.CREATION -> CREATION
            Domain.DIGITAL -> DIGITAL; Domain.PERSONAL -> PERSONAL; Domain.BODY -> STEPS; Domain.REST -> REST
        }
    }
}

data class SignalStats(val median: Double, val mad: Double, val n: Int) {
    /** Baseline is steady enough to judge against. */
    val stable: Boolean get() = n >= 7 && (median == 0.0 || mad / abs(median) < 1.0)
}

/** Thresholds, configurable and tested (plan §7.2–7.3). */
data class LifeConfig(
    val baselineDays: Int = 30,
    val minBaseline: Int = 5,
    val window: Int = 7,
    val minWindow: Int = 5,
    val persistent: Int = 4,
    val zThreshold: Double = 1.0,
    val sameTypeMin: Int = 5,
)

object LifeBaseline {
    fun stats(values: List<Double>): SignalStats? {
        if (values.size < 3) return null
        val s = values.sorted()
        val med = s[s.size / 2]
        val mad = values.map { abs(it - med) }.sorted()[values.size / 2]
        return SignalStats(med, mad, values.size)
    }

    /**
     * The user's own usual for [signal] before [before] (exclusive): the last [LifeConfig.baselineDays]
     * measured days, same day type when there are enough of them.
     */
    fun of(days: List<LifeDay>, signal: Signal, before: LocalDate, zone: ZoneId, cfg: LifeConfig = LifeConfig(), type: com.riyo.app.domain.behaviour.DayType? = null): SignalStats? {
        val pool = days.filter { it.day < before && it.day >= before.minusDays(cfg.baselineDays.toLong()) && it.measured }
        val sameType = type?.let { t -> pool.filter { it.type == t }.takeIf { it.size >= cfg.sameTypeMin } } ?: pool
        val values = sameType.mapNotNull { signal.of(it, zone) }
        return if (values.size < cfg.minBaseline) null else stats(values)
    }

    /** Robust deviation: (value − median) / max(1.4826·MAD, floor). */
    fun z(value: Double, s: SignalStats, floor: Double): Double = (value - s.median) / maxOf(1.4826 * s.mad, floor)

    /** Rolling mean over the last [n] measured days up to [upTo] (inclusive), for the 3/7/14/30/90 windows. */
    fun rolling(days: List<LifeDay>, signal: Signal, upTo: LocalDate, n: Int, zone: ZoneId): Double? =
        days.filter { it.day <= upTo && it.day > upTo.minusDays(n.toLong()) && it.measured }.mapNotNull { signal.of(it, zone) }
            .takeIf { it.isNotEmpty() }?.average()
}

enum class LifePatternType(val title: String) {
    LATE_RHYTHM("Later nights"),
    EARLIER_NIGHTS("Earlier nights"),
    RHYTHM_STABLE("A steadier rhythm"),
    RHYTHM_UNSTABLE("A changing rhythm"),
    FRAGMENTED("More fragmented periods"),
    CALMER("Fewer fragmented periods"),
    SWITCHING("More app switching"),
    DEEP_FOCUS("Longer uninterrupted stretches"),
    MORE_ACTIVE("More steps"),
    LESS_ACTIVE("Fewer steps"),
    REST_SHORTER("Shorter rest windows"),
    REST_LONGER("Longer rest windows"),
    TIME_RETURNED("More time away from the phone"),
    LESS_AWAY("Less time away from the phone"),
    DOMAIN_UP("A branch more active"),
    DOMAIN_DOWN("A branch quieter"),
    USUAL_QUIET_LOST("A usual quiet hour filled"),
    RECOVERY("Back to your usual"),
}

/** A persistent deviation from the user's own baseline. */
data class LifePattern(
    val type: LifePatternType,
    val signal: Signal?,
    val direction: Int,
    /** Days beyond the threshold, of days considered. */
    val persistence: Int,
    val of: Int,
    val baseline: Double?,
    val recent: Double?,
    val confidence: Confidence,
    val days: List<LocalDate>,
    /** For USUAL_QUIET_LOST: the hour. For DOMAIN_*: the domain. */
    val hour: Int? = null,
    val domain: Domain? = null,
)

/** Two patterns that appeared together: an ASSOCIATION, never a cause. */
data class LifeAssociation(val a: LifePatternType, val b: LifePatternType, val sharedDays: Int)

object ConfidenceEngine {
    /**
     * dataQuality × persistence × signal agreement × baseline stability × evidence strength → level.
     * At most LOW below 3 days, at most MEDIUM below 14, HIGH needs a stable baseline (plan §7.3).
     */
    fun of(considered: Int, persistent: Int, baselineN: Int, baselineStable: Boolean, agreeing: Int = 0, contradicting: Int = 0, evidence: Double = 1.0): Confidence {
        if (considered < 3 || baselineN < 3) return Confidence.INSUFFICIENT_DATA
        val quality = (considered / 7.0).coerceAtMost(1.0)
        val persistence = persistent.toDouble() / considered
        val agreement = (1.0 + 0.15 * agreeing - 0.25 * contradicting).coerceIn(0.3, 1.3)
        val stability = if (baselineStable) 1.0 else 0.75
        val score = quality * persistence * agreement * stability * evidence
        val cap = when { considered < 7 || baselineN < 7 -> Confidence.LOW; baselineN < 14 -> Confidence.MEDIUM; else -> Confidence.HIGH }
        val level = when { score >= 0.75 -> Confidence.HIGH; score >= 0.5 -> Confidence.MEDIUM; else -> Confidence.LOW }
        return if (level.ordinal > cap.ordinal) cap else level
    }
}

object LifePatternEngine {
    private data class Rule(val signal: Signal, val up: LifePatternType, val down: LifePatternType)
    private val RULES = listOf(
        Rule(Signal.LATE_NIGHT, LifePatternType.LATE_RHYTHM, LifePatternType.EARLIER_NIGHTS),
        Rule(Signal.REST_START, LifePatternType.LATE_RHYTHM, LifePatternType.EARLIER_NIGHTS),
        Rule(Signal.CHECKS, LifePatternType.FRAGMENTED, LifePatternType.CALMER),
        Rule(Signal.REPEATED, LifePatternType.FRAGMENTED, LifePatternType.CALMER),
        Rule(Signal.SWITCHES, LifePatternType.SWITCHING, LifePatternType.CALMER),
        Rule(Signal.FOCUS, LifePatternType.DEEP_FOCUS, LifePatternType.FRAGMENTED),
        Rule(Signal.STEPS, LifePatternType.MORE_ACTIVE, LifePatternType.LESS_ACTIVE),
        Rule(Signal.REST, LifePatternType.REST_LONGER, LifePatternType.REST_SHORTER),
        Rule(Signal.AWAY, LifePatternType.TIME_RETURNED, LifePatternType.LESS_AWAY),
    )
    private val DOMAIN_SIGNALS = listOf(Signal.WORK, Signal.RELATIONSHIPS, Signal.LEARNING, Signal.CREATION, Signal.DIGITAL, Signal.PERSONAL)

    /** One signal over the window ending at [upTo]: per-day robust z against the baseline before the window. */
    fun deviations(days: List<LifeDay>, signal: Signal, upTo: LocalDate, zone: ZoneId, cfg: LifeConfig = LifeConfig()): Triple<SignalStats, List<Pair<LocalDate, Double>>, Double>? {
        val windowStart = upTo.minusDays(cfg.window.toLong() - 1)
        val recent = days.filter { it.day in windowStart..upTo && it.measured }.mapNotNull { d -> signal.of(d, zone)?.let { d.day to it } }
        if (recent.size < cfg.minWindow) return null
        val base = LifeBaseline.of(days, signal, windowStart, zone, cfg) ?: return null
        val zs = recent.map { (d, v) -> d to LifeBaseline.z(v, base, signal.floor) }
        return Triple(base, zs, recent.map { it.second }.average())
    }

    fun detect(days: List<LifeDay>, upTo: LocalDate, zone: ZoneId, cfg: LifeConfig = LifeConfig(), withRecovery: Boolean = true): List<LifePattern> {
        val out = ArrayList<LifePattern>()
        fun consider(signal: Signal, up: LifePatternType, down: LifePatternType, domain: Domain? = null) {
            val (base, zs, recent) = deviations(days, signal, upTo, zone, cfg) ?: return
            val ups = zs.filter { it.second >= cfg.zThreshold }
            val downs = zs.filter { it.second <= -cfg.zThreshold }
            val (dir, hits) = when { ups.size >= cfg.persistent -> 1 to ups; downs.size >= cfg.persistent -> -1 to downs; else -> return }
            out += LifePattern(if (dir > 0) up else down, signal, dir, hits.size, zs.size, base.median, recent,
                ConfidenceEngine.of(zs.size, hits.size, base.n, base.stable), hits.map { it.first }, domain = domain)
        }
        RULES.forEach { consider(it.signal, it.up, it.down) }
        DOMAIN_SIGNALS.forEach { s ->
            val dom = Domain.entries.first { Signal.forDomain(it) == s }
            consider(s, LifePatternType.DOMAIN_UP, LifePatternType.DOMAIN_DOWN, dom)
        }
        rhythm(days, upTo, zone, cfg)?.let { out += it }
        quietHourLost(days, upTo, cfg)?.let { out += it }
        if (withRecovery) recovery(days, upTo, zone, cfg, out)?.let { out += it }
        // Agreement lifts confidence a little; the same type from two signals is kept once (the stronger).
        return out.groupBy { it.type to it.domain }.map { (_, list) -> list.maxBy { it.persistence } }
    }

    /** Steady vs changing rhythm: how much the estimated rest start moved over the window vs before. */
    private fun rhythm(days: List<LifeDay>, upTo: LocalDate, zone: ZoneId, cfg: LifeConfig): LifePattern? {
        val start = upTo.minusDays(cfg.window.toLong() - 1)
        val recent = days.filter { it.day in start..upTo }.mapNotNull { d -> LifeDayAggregator.restStartMinutes(d, zone)?.let { d.day to it } }
        if (recent.size < cfg.minWindow) return null
        val mad = LifeBaseline.stats(recent.map { it.second })?.mad ?: return null
        val before = days.filter { it.day < start && it.day >= start.minusDays(cfg.baselineDays.toLong()) }.mapNotNull { LifeDayAggregator.restStartMinutes(it, zone) }
        val baseMad = LifeBaseline.stats(before)?.mad
        val conf = ConfidenceEngine.of(recent.size, recent.size, before.size, baseMad != null)
        return when {
            mad <= 40 -> LifePattern(LifePatternType.RHYTHM_STABLE, Signal.REST_START, 0, recent.size, recent.size, baseMad, mad, conf, recent.map { it.first })
            mad >= 100 -> LifePattern(LifePatternType.RHYTHM_UNSTABLE, Signal.REST_START, 0, recent.size, recent.size, baseMad, mad, conf, recent.map { it.first })
            else -> null
        }
    }

    /**
     * "What did your phone replace?" An hour the user is usually off the phone (no screen time on ≥ 70%
     * of baseline days, waking hours) that was filled (≥ 10 min) on ≥ 4 of the last 7 days.
     */
    fun quietHourLost(days: List<LifeDay>, upTo: LocalDate, cfg: LifeConfig = LifeConfig()): LifePattern? {
        val start = upTo.minusDays(cfg.window.toLong() - 1)
        val base = days.filter { it.day < start && it.day >= start.minusDays(cfg.baselineDays.toLong()) }.mapNotNull { it.hourScreenMin }
        val recent = days.filter { it.day in start..upTo }.mapNotNull { d -> d.hourScreenMin?.let { d.day to it } }
        if (base.size < 7 || recent.size < cfg.minWindow) return null
        val hour = (7..22).filter { h -> base.count { it[h] == 0 } >= base.size * 0.7 }
            .maxByOrNull { h -> recent.count { it.second[h] >= 10 } } ?: return null
        val filled = recent.filter { it.second[hour] >= 10 }
        if (filled.size < cfg.persistent) return null
        return LifePattern(LifePatternType.USUAL_QUIET_LOST, Signal.SCREEN, 1, filled.size, recent.size, 0.0, filled.map { it.second[hour] }.average(),
            ConfidenceEngine.of(recent.size, filled.size, base.size, base.size >= 7), filled.map { it.first }, hour = hour)
    }

    /** A pattern that held in the previous window and has gone back to usual in this one. */
    private fun recovery(days: List<LifeDay>, upTo: LocalDate, zone: ZoneId, cfg: LifeConfig, now: List<LifePattern>): LifePattern? {
        val prev = upTo.minusDays(cfg.window.toLong())
        val before = detect(days.filter { it.day <= prev }, prev, zone, cfg, withRecovery = false).filter { it.type in SETTLING }
        val back = before.firstOrNull { p -> now.none { it.type == p.type } && p.signal != null } ?: return null
        val (_, zs, recent) = deviations(days, back.signal!!, upTo, zone, cfg) ?: return null
        // Back to usual = no longer beyond the threshold in the direction it had gone (better than usual counts).
        val usual = zs.count { it.second * back.direction < cfg.zThreshold }
        if (usual < cfg.persistent) return null
        return LifePattern(LifePatternType.RECOVERY, back.signal, -back.direction, usual, zs.size, back.baseline, recent,
            ConfidenceEngine.of(zs.size, usual, back.of, true), zs.map { it.first })
    }

    /** Patterns the tree treats as unsettling (used for recovery, season and atmosphere; never shown as "bad"). */
    val SETTLING = setOf(LifePatternType.LATE_RHYTHM, LifePatternType.FRAGMENTED, LifePatternType.SWITCHING, LifePatternType.REST_SHORTER,
        LifePatternType.RHYTHM_UNSTABLE, LifePatternType.LESS_AWAY, LifePatternType.USUAL_QUIET_LOST)
    val GROWING = setOf(LifePatternType.EARLIER_NIGHTS, LifePatternType.RHYTHM_STABLE, LifePatternType.CALMER, LifePatternType.DEEP_FOCUS,
        LifePatternType.MORE_ACTIVE, LifePatternType.REST_LONGER, LifePatternType.TIME_RETURNED, LifePatternType.RECOVERY)

    /** Two unsettling patterns that share ≥ 5 days: an association. */
    fun associations(patterns: List<LifePattern>): List<LifeAssociation> {
        val s = patterns.filter { it.type in SETTLING }
        return s.flatMapIndexed { i, a -> s.drop(i + 1).mapNotNull { b ->
            val shared = a.days.toSet().intersect(b.days.toSet()).size
            if (shared >= 5 && a.type != b.type) LifeAssociation(a.type, b.type, shared) else null
        } }
    }
}
