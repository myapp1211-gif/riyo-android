package com.riyo.app.domain.behaviour

import java.time.LocalDate

/*
 * SRIO AT A GLANCE — the numbers the redesigned Srio shows first, derived only from what Srio already
 * measured (the day's rollup, its hourly rhythm and your own comparable days). Pure and deterministic:
 * nothing here invents a value. When something can't be said, it returns null and the screen says
 * "Not enough data yet". Observes, never judges.
 */

enum class SignalKind(val label: String) { CHECKING("Checking"), SWITCHING("Switching"), QUIET("Quiet") }

/** One compact behaviour signal: a value, your usual (when known), where in the day it peaked, and its hours. */
data class Signal(
    val kind: SignalKind,
    /** "12", "20", "2h": what the tile shows. */
    val value: String,
    /** "checks", "switches", "longest quiet stretch". */
    val unit: String,
    val today: Long,
    /** Median of your comparable days; null until there are at least [SrioGlance.MIN_USUAL_DAYS]. */
    val usual: Long?,
    /** Most active (or, for quiet, the quiet) window [start, end) in clock hours. */
    val window: Pair<Int, Int>?,
    val hourly: List<Int>,
)

/** One hour of the day, opened from the orbit. Null counts were not measured (never shown as zero). */
data class HourView(
    val hour: Int,
    val screenMin: Int,
    val checks: Int,
    val switches: Int,
    val shortSessions: Int,
    val pulledIn: Int?,
    /** "Most of your checking happened here." when it did. */
    val note: String?,
)

/** A small visual tile in Patterns: a part of the day and one word for what recurs there. */
data class PatternTile(
    val title: String,
    val word: String,
    val hours: Pair<Int, Int>?,
    val confidence: Confidence,
    val items: List<Pair<BehaviourPattern, Insight>>,
) {
    /** Per-app patterns behind this tile (shown only on "See apps"). */
    val apps: List<String> get() = items.mapNotNull { it.first.evidence.packageName }.distinct()
}

object SrioGlance {
    const val MIN_USUAL_DAYS = 3
    private const val WAKING_FROM = 7
    private const val WAKING_TO = 23

    /** Per-hour series for the day: from the rollup when there is one, else what the rhythm has (screen time, unlocks). */
    fun screen(r: DayRollup?, d: SrioDayModel): List<Int> = r?.hourScreenMin?.takeIf { it.size == 24 } ?: (0 until 24).map { h -> ((d.rhythm.getOrNull(h)?.screenMs ?: 0L) / 60_000L).toInt() }
    fun checks(r: DayRollup?, d: SrioDayModel): List<Int> = r?.hourChecks?.takeIf { it.size == 24 } ?: (0 until 24).map { h -> d.rhythm.getOrNull(h)?.unlocks ?: 0 }
    fun switches(r: DayRollup?): List<Int> = r?.hourSwitches?.takeIf { it.size == 24 } ?: List(24) { 0 }

    /** The three signals under the orbit: checking, switching, quiet. Only measured values. */
    fun signals(r: DayRollup?, d: SrioDayModel, comparable: List<DayRollup>, nowHour: Int?): List<Signal> {
        val checks = checks(r, d)
        val checkTotal = r?.checks ?: d.unlocks
        val out = ArrayList<Signal>()
        out += Signal(SignalKind.CHECKING, "$checkTotal", if (r?.checks != null) (if (checkTotal == 1) "check" else "checks") else (if (checkTotal == 1) "unlock" else "unlocks"), checkTotal.toLong(),
            usual(comparable) { (it.checks ?: it.unlocks).toLong() }, peak(checks), checks)
        if (r != null) out += Signal(SignalKind.SWITCHING, "${r.switches}", if (r.switches == 1) "switch" else "switches", r.switches.toLong(),
            usual(comparable) { it.switches.toLong() }, peak(switches(r)), switches(r))
        val screen = screen(r, d)
        quiet(screen, nowHour)?.let { (a, b) ->
            out += Signal(SignalKind.QUIET, hours(b - a), "longest quiet stretch", (b - a).toLong(),
                usual(comparable) { day -> quiet(day.hourScreenMin, null)?.let { (x, y) -> (y - x).toLong() } ?: 0L }, a to b,
                screen.map { if (it <= 1) 1 else 0 })
        }
        return out
    }

    /** Median of a measure over your comparable days, once there are enough of them. */
    fun usual(days: List<DayRollup>, of: (DayRollup) -> Long): Long? {
        if (days.size < MIN_USUAL_DAYS) return null
        val v = days.take(14).map(of).sorted()
        return if (v.size % 2 == 1) v[v.size / 2] else (v[v.size / 2 - 1] + v[v.size / 2]) / 2
    }

    /** The busiest [width]-hour window, or null when nothing happened. */
    fun peak(values: List<Int>, width: Int = 2): Pair<Int, Int>? {
        if (values.size < 24 || values.sum() <= 0) return null
        val start = (0..24 - width).maxByOrNull { s -> (s until s + width).sumOf { values[it] } } ?: return null
        return start to start + width
    }

    /**
     * The longest run of waking hours (7 AM – 11 PM) with at most a minute of screen time, at least two
     * hours long. For today only the hours already past count. "Your phone was quiet between 2–4 PM."
     */
    fun quiet(screenMin: List<Int>, nowHour: Int?): Pair<Int, Int>? {
        // No screen time measured at all is missing data, not a quiet day.
        if (screenMin.size < 24 || screenMin.sum() <= 0) return null
        val last = minOf(WAKING_TO, nowHour ?: WAKING_TO)
        var best: Pair<Int, Int>? = null
        var start = -1
        for (h in WAKING_FROM..last) {
            val quietHour = h < last && screenMin[h] <= 1
            if (quietHour && start < 0) start = h
            if (!quietHour && start >= 0) {
                if (h - start >= 2 && (best == null || h - start > best.second - best.first)) best = start to h
                start = -1
            }
        }
        return best
    }

    fun hours(n: Int): String = if (n == 1) "1h" else "${n}h"

    /** One hour, as the orbit opens it. */
    fun hour(h: Int, r: DayRollup?, d: SrioDayModel): HourView {
        val checks = checks(r, d)
        val peak = peak(checks)
        val note = when {
            peak != null && h in peak.first until peak.second && checks.sum() >= 5 -> "Most of your checking happened around here."
            r != null && peak(switches(r))?.let { h in it.first until it.second } == true && r.switches >= 5 -> "Most of your switching happened around here."
            else -> null
        }
        return HourView(h, screen(r, d)[h], checks[h], switches(r)[h], r?.hourShort?.getOrNull(h) ?: 0, r?.hourLinked?.getOrNull(h), note)
    }

    /** "8m above your usual" — the short form under the orbit. Neutral either way. */
    fun compareLine(vs: TodayVsUsual?): String? {
        vs ?: return null
        val threshold = maxOf(5 * 60_000L, vs.usualByNowMs / 10)
        return when {
            kotlin.math.abs(vs.diffMs) < threshold -> "Close to your usual"
            vs.diffMs > 0 -> "${SrioText.duration(vs.diffMs)} above your usual"
            else -> "${SrioText.duration(-vs.diffMs)} below your usual"
        }
    }

    /**
     * The day's one revealed fact, evidence-based: where most checking happened (when one window holds at
     * least 40 % of it), else the longest quiet stretch. Never a quote, never advice.
     */
    fun reveal(r: DayRollup?, d: SrioDayModel, nowHour: Int?): String? {
        val checks = checks(r, d)
        val total = checks.sum()
        peak(checks)?.let { (a, b) ->
            val inWindow = (a until b).sumOf { checks[it] }
            if (total >= 8 && inWindow * 10 >= total * 4) return "Most of ${if (d.isToday) "today's" else "the day's"} checking happened between ${SrioText.window(a, b)}."
        }
        quiet(screen(r, d), nowHour)?.let { (a, b) -> return "Your phone was quiet between ${SrioText.window(a, b)}." }
        return null
    }

    // ------------------------------------------------------------------ patterns

    /** Patterns as 2–4 tiles by part of the day; per-app patterns gather into one tile (apps behind "See apps"). */
    fun tiles(patterns: List<Pair<BehaviourPattern, Insight>>): List<PatternTile> {
        val (perApp, rest) = patterns.partition { it.first.evidence.packageName != null && it.first.type == PatternType.REPEATED_SHORT_SESSIONS }
        val out = ArrayList<PatternTile>()
        rest.groupBy { titleOf(it.first) }.forEach { (title, items) ->
            val p = items.maxByOrNull { it.first.confidence.ordinal }!!.first
            out += PatternTile(title, wordOf(p.type), p.startHour?.let { s -> s to (p.endHour ?: (s + 1)) }, p.confidence, items)
        }
        if (perApp.isNotEmpty()) out += PatternTile("Through the day", "Short repeated sessions", null,
            perApp.maxOf { it.first.confidence }, perApp)
        return out.sortedByDescending { it.confidence.ordinal }
    }

    private fun titleOf(p: BehaviourPattern): String = when {
        p.type == PatternType.LATE_NIGHT_USE -> "Late night"
        p.type == PatternType.WEEKDAY_WEEKEND_DIFFERENCE -> "Your week"
        p.startHour != null -> SrioText.partOf(p.startHour).label
        p.type == PatternType.LONG_STRETCH -> "Long stretches"
        else -> "Through the day"
    }

    fun wordOf(t: PatternType): String = when (t) {
        PatternType.TIME_WINDOW_CHECKING -> "Consistent checking"
        PatternType.REPEATED_SHORT_SESSIONS -> "Short repeated sessions"
        PatternType.NOTIFICATION_LINKED -> "Quick opens after notifications"
        PatternType.LATE_NIGHT_USE -> "Screen time stands out"
        PatternType.HIGH_CONTEXT_SWITCHING -> "More switching"
        PatternType.LONG_STRETCH -> "Longer stretches"
        PatternType.WEEKDAY_WEEKEND_DIFFERENCE -> "Weekdays and weekends differ"
    }

    /**
     * "See why", as numbers per day: the pattern's own measure on your recent comparable days (oldest
     * first, up to 7). Empty when those days don't carry it.
     */
    fun series(p: BehaviourPattern, days: List<DayRollup>): Pair<String, List<Pair<LocalDate, Long>>> {
        fun inWindow(values: List<Int>): Long {
            val s = p.startHour ?: return values.sum().toLong()
            val e = p.endHour ?: (s + 1)
            val hours = if (s < e) (s until e).toList() else (s until 24).toList() + (0 until e).toList()
            return hours.sumOf { values.getOrElse(it) { 0 } }.toLong()
        }
        val (unit, of) = when (p.type) {
            PatternType.TIME_WINDOW_CHECKING -> "checks" to { r: DayRollup -> inWindow(r.hourChecks) }
            PatternType.HIGH_CONTEXT_SWITCHING -> "switches" to { r: DayRollup -> inWindow(r.hourSwitches) }
            PatternType.LATE_NIGHT_USE -> "min" to { r: DayRollup -> r.lateNightMs / 60_000L }
            PatternType.LONG_STRETCH -> "min" to { r: DayRollup -> r.longestMs / 60_000L }
            PatternType.REPEATED_SHORT_SESSIONS -> "runs" to { r: DayRollup -> p.evidence.packageName?.let { (r.repeatedApps[it] ?: 0).toLong() } ?: r.repeatedRuns.toLong() }
            PatternType.NOTIFICATION_LINKED -> "opens" to { r: DayRollup -> (r.linked ?: 0).toLong() }
            PatternType.WEEKDAY_WEEKEND_DIFFERENCE -> "min" to { r: DayRollup -> r.screenMin.toLong() }
        }
        val pick = days.filter { p.type == PatternType.WEEKDAY_WEEKEND_DIFFERENCE || DayType.of(it.day) == p.dayType }
            .sortedByDescending { it.day }.take(7).sortedBy { it.day }
        return unit to pick.map { it.day to of(it) }
    }
}
