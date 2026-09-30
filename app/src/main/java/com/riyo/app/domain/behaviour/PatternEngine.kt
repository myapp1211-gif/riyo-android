package com.riyo.app.domain.behaviour

import java.time.LocalDate

/*
 * Phase 3B — patterns from evidence. Each detector turns daily rollups into a structured pattern
 * (never a sentence); confidence comes from how consistently it was observed, over how many
 * comparable days. The UI words it (InsightEngine) and always shows the evidence.
 */

enum class Confidence(val label: String) {
    INSUFFICIENT_DATA("Not enough data yet"), LOW("Low confidence"), MEDIUM("Medium confidence"), HIGH("High confidence");

    companion object {
        /**
         * @param observed days on which the pattern was observed
         * @param considered comparable days looked at
         * @param minDays days needed before anything can be said
         * Null = not a pattern (too inconsistent to mention).
         */
        fun of(observed: Int, considered: Int, minDays: Int): Confidence? {
            if (considered < minDays) return INSUFFICIENT_DATA
            val r = observed.toDouble() / considered
            return when {
                considered >= 10 && r >= 0.8 -> HIGH
                r >= 0.6 -> MEDIUM
                r >= 0.4 && observed >= 2 -> LOW
                else -> null
            }
        }
    }
}

enum class PatternType(val label: String) {
    TIME_WINDOW_CHECKING("Checking at a regular time"),
    REPEATED_SHORT_SESSIONS("Repeated short sessions"),
    NOTIFICATION_LINKED("Opening apps soon after notifications"),
    LATE_NIGHT_USE("Late-night use"),
    HIGH_CONTEXT_SWITCHING("A lot of app switching"),
    LONG_STRETCH("Long uninterrupted stretches"),
    WEEKDAY_WEEKEND_DIFFERENCE("Weekdays and weekends differ"),
}

/** The evidence behind a pattern. Everything the detail screen shows comes from here. */
data class PatternEvidence(
    val observedDays: Int,
    val consideredDays: Int,
    /** The typical value on observed days (median). */
    val typical: Long,
    /** The user's usual range for this measure over considered days (25th–75th percentile). */
    val usualLow: Long? = null,
    val usualHigh: Long? = null,
    /** What was measured, in plain words ("estimated checks between 8 and 10 PM"). */
    val measure: String,
    /** How it's calculated (the rule). */
    val rule: String,
    /** For per-app patterns: the app. For weekday/weekend: extra numbers. */
    val packageName: String? = null,
    val extra: Map<String, Long> = emptyMap(),
)

data class BehaviourPattern(
    val type: PatternType,
    val dayType: DayType,
    /** Hours [startHour, endHour) when the pattern is tied to a time of day. */
    val startHour: Int? = null,
    val endHour: Int? = null,
    val evidence: PatternEvidence,
    val confidence: Confidence,
    val lastObserved: LocalDate?,
) {
    val key: String get() = "${type.name}:${dayType.name}:${startHour ?: ""}:${evidence.packageName ?: ""}"
}

/** Complete measured days of one type, newest first (what patterns are allowed to look at). */
data class BehaviourHistory(val type: DayType, val days: List<DayRollup>, val all: List<DayRollup>) {
    companion object {
        const val LOOKBACK = 10
        const val WINDOW_DAYS = 28L

        /** @param complete days that were measured midnight to midnight (from usage_days) */
        fun of(rollups: List<DayRollup>, complete: Set<LocalDate>, today: LocalDate): BehaviourHistory {
            val type = DayType.of(today)
            val usable = rollups.filter { it.day in complete && it.day < today && it.day >= today.minusDays(WINDOW_DAYS) }
            return BehaviourHistory(type, usable.filter { DayType.of(it.day) == type }.sortedByDescending { it.day }.take(LOOKBACK), usable)
        }
    }
    val need: Int get() = Baseline.need(type)
    val enough: Boolean get() = days.size >= need
}

fun interface PatternDetector {
    fun detect(h: BehaviourHistory, t: BehaviourThresholds): List<BehaviourPattern>
}

object Stats {
    fun percentile(values: List<Long>, p: Double): Long {
        if (values.isEmpty()) return 0
        val s = values.sorted()
        val idx = (p * (s.size - 1))
        val lo = s[idx.toInt()]; val hi = s[kotlin.math.ceil(idx).toInt()]
        return lo + ((hi - lo) * (idx - idx.toInt())).toLong()
    }
    fun usual(values: List<Long>): Pair<Long, Long> = percentile(values, 0.25) to percentile(values, 0.75)
}

object PatternEngine {
    /** Not observed on any of the last this many comparable days → no longer an active pattern. */
    const val EXPIRE_AFTER_DAYS = 3

    /**
     * Builds a pattern from per-day observations (newest first), or null when it isn't one.
     * Expired when none of the most recent [EXPIRE_AFTER_DAYS] days observed it.
     */
    private fun pattern(
        h: BehaviourHistory, type: PatternType, observed: List<Boolean>, values: List<Long>, measure: String, rule: String,
        startHour: Int? = null, endHour: Int? = null, pkg: String? = null,
    ): BehaviourPattern? {
        if (!h.enough) return null
        val seen = observed.count { it }
        val conf = Confidence.of(seen, h.days.size, h.need) ?: return null
        if (observed.take(EXPIRE_AFTER_DAYS).none { it }) return null
        val onSeen = values.filterIndexed { i, _ -> observed[i] }
        val (lo, hi) = Stats.usual(values)
        return BehaviourPattern(type, h.type, startHour, endHour,
            PatternEvidence(seen, h.days.size, Baseline.median(onSeen), lo, hi, measure, rule, pkg),
            conf, h.days.firstOrNull { observed[h.days.indexOf(it)] }?.day)
    }

    private fun sum(v: List<Int>, from: Int, to: Int) = (from until to).sumOf { v[it % 24] }.toLong()

    /** 2-hour windows of estimated checks: ≥ 5 on a day counts; only the 3 busiest windows. */
    val timeWindowChecking = PatternDetector { h, _ ->
        val days = h.days.filter { it.checks != null }
        if (days.size < h.need) return@PatternDetector emptyList()
        val hh = h.copy(days = days)
        val windows = (0 until 24 step 2).map { s -> s to days.map { sum(it.hourChecks, s, s + 2) } }
        val busiest = windows.sortedByDescending { Baseline.median(it.second) }.filter { Baseline.median(it.second) > 0 }.take(3)
        busiest.mapNotNull { (s, v) ->
            pattern(hh, PatternType.TIME_WINDOW_CHECKING, v.map { it >= 5 }, v,
                "estimated phone checks, ${SrioText.window(s, s + 2)}",
                "A day counts when there were at least 5 screen-on periods (2 s or longer) in this 2-hour window; only your 3 busiest windows are considered.",
                s, s + 2)
        }.sortedBy { it.startHour }
    }

    /** Runs of short sessions in one app (≥ 3 sessions ≤ 1 min, ≤ 5 min apart) on a day. */
    val repeatedShortSessions = PatternDetector { h, t ->
        val apps = h.days.flatMap { it.repeatedApps.keys }.toSet()
        apps.mapNotNull { pkg ->
            val v = h.days.map { (it.repeatedApps[pkg] ?: 0).toLong() }
            pattern(h, PatternType.REPEATED_SHORT_SESSIONS, v.map { it >= 1 }, v, "runs of short, repeated sessions",
                "A run is at least ${t.repeatedMinSessions} sessions of one app, each ${t.repeatedMaxSessionMs / 1000} s or shorter, " +
                    "no more than ${t.repeatedMaxGapMs / 60_000} min apart. A day counts when there was at least one run.",
                pkg = pkg)
        }.sortedByDescending { it.evidence.observedDays }.take(3)
    }

    /** Response rate to notification bursts (only days measured with notification analysis on). */
    val notificationLinked = PatternDetector { h, t ->
        val days = h.days.filter { it.bursts != null && it.bursts >= 5 }
        if (days.size < h.need) return@PatternDetector emptyList()
        val v = days.map { ((it.responseRate ?: 0.0) * 100).toLong() }
        listOfNotNull(pattern(h.copy(days = days), PatternType.NOTIFICATION_LINKED, v.map { it >= 50 }, v,
            "% of notification bursts followed by opening that app within ${t.linkWindowMs / 60_000} min",
            "Notifications from one conversation close together count once (a burst). A day counts when at least half the bursts " +
                "were followed by opening that app within ${t.linkWindowMs / 60_000} minutes. Timing only: it doesn't show why."))
    }

    val lateNightUse = PatternDetector { h, _ ->
        val v = h.days.map { it.lateNightMs / 60_000 }
        listOfNotNull(pattern(h, PatternType.LATE_NIGHT_USE, v.map { it >= 20 }, v, "minutes on screen between 11 PM and 5 AM",
            "A day counts when there were at least 20 minutes of screen attention between 11 PM and 5 AM.", 23, 5))
    }

    val highContextSwitching = PatternDetector { h, t ->
        val windows = (0 until 24 step 2).map { s -> s to h.days.map { sum(it.hourSwitches, s, s + 2) } }
        val top = windows.maxByOrNull { Baseline.median(it.second) } ?: return@PatternDetector emptyList()
        val (s, v) = top
        listOfNotNull(pattern(h, PatternType.HIGH_CONTEXT_SWITCHING, v.map { it >= 2L * t.highSwitchMin }, v,
            "app switches, ${SrioText.window(s, s + 2)}",
            "A switch is opening another app within ${t.switchGapMs / 1000} s with the screen on. A day counts when this, your busiest " +
                "switching window, had at least ${2 * t.highSwitchMin} switches.", s, s + 2))
    }

    val longStretch = PatternDetector { h, t ->
        val v = h.days.map { it.longestMs / 60_000 }
        val observed = h.days.map { it.longestMs >= t.longStretchMs }
        val p = pattern(h, PatternType.LONG_STRETCH, observed, v, "longest time in one app without switching",
            "A day counts when one app stayed on screen for at least ${t.longStretchMs / 60_000} minutes without a switch.")
            ?: return@PatternDetector emptyList()
        // Where in the day those stretches usually are.
        val part = h.days.filterIndexed { i, _ -> observed[i] }.mapNotNull { it.longestHour }
            .groupingBy { SrioText.partOf(it) }.eachCount().maxByOrNull { it.value }?.key
        listOf(if (part != null) p.copy(startHour = part.hours.first(), endHour = (part.hours.last() + 1) % 24) else p)
    }

    /** Descriptive only: both baselines must be ready; differences under 20 % aren't mentioned. */
    val weekdayWeekend = PatternDetector { h, _ ->
        val wd = h.all.filter { DayType.of(it.day) == DayType.WEEKDAY }.map { it.screenMin.toLong() }
        val we = h.all.filter { DayType.of(it.day) == DayType.WEEKEND }.map { it.screenMin.toLong() }
        if (wd.size < Baseline.NEED_WEEKDAYS || we.size < Baseline.NEED_WEEKEND) return@PatternDetector emptyList()
        val a = Baseline.median(wd); val b = Baseline.median(we)
        if (a == 0L || kotlin.math.abs(b - a) * 5 < a) return@PatternDetector emptyList()
        val conf = if (wd.size >= 10 && we.size >= 4) Confidence.HIGH else Confidence.MEDIUM
        listOf(BehaviourPattern(PatternType.WEEKDAY_WEEKEND_DIFFERENCE, h.type, evidence = PatternEvidence(
            wd.size + we.size, wd.size + we.size, b - a, measure = "typical minutes of screen attention a day",
            rule = "The median of complete weekdays against the median of complete weekend days (at least ${Baseline.NEED_WEEKDAYS} and " +
                "${Baseline.NEED_WEEKEND}); mentioned only when they differ by 20 % or more.",
            extra = mapOf("weekday" to a, "weekend" to b, "weekdays" to wd.size.toLong(), "weekendDays" to we.size.toLong()),
        ), confidence = conf, lastObserved = h.all.maxOfOrNull { it.day }))
    }

    val all: List<PatternDetector> = listOf(
        timeWindowChecking, repeatedShortSessions, notificationLinked, lateNightUse, highContextSwitching, longStretch, weekdayWeekend,
    )

    fun detect(h: BehaviourHistory, t: BehaviourThresholds = BehaviourThresholds()): List<BehaviourPattern> =
        all.flatMap { it.detect(h, t) }.sortedWith(compareByDescending<BehaviourPattern> { it.confidence.ordinal }.thenByDescending { it.evidence.observedDays })
}
