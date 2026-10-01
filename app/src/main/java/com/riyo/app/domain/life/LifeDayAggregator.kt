package com.riyo.app.domain.life

import com.riyo.app.domain.behaviour.AttentionCategory
import com.riyo.app.domain.behaviour.DayRollup
import com.riyo.app.domain.behaviour.LifeMinutesCalc
import com.riyo.app.domain.behaviour.ScreenPeriod
import com.riyo.app.domain.behaviour.UsageSession
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/*
 * Phase B/C — one LifeDay from what Riyo already measures: the day's usage totals and behaviour rollup
 * (kept 180 days), app minutes per category, and, while they exist (14 days), the raw screen-on periods
 * and app sessions for the rest window, focus stretches and away time. Missing inputs stay null.
 */

/** The day's usage totals as stored (usage_days). */
data class UsageTotals(val screenMs: Long, val unlocks: Int, val measuredFrom: Long, val complete: Boolean)

object RestWindow {
    const val MIN_REST = 3 * 3_600_000L

    /** A screen-on period this short inside the night is a glance; it doesn't end the rest window. */
    const val GLANCE = 10 * 60_000L

    /**
     * The night that ends on the morning of [day]: inside [day-1 20:00, day 12:00), the longest span of
     * phone inactivity, where brief glances (< 10 min on) don't break it; at least 3 hours. Its length
     * excludes the glances. Null when that window wasn't measured.
     * Estimated from phone inactivity; NOT a sleep measurement.
     */
    fun estimate(day: LocalDate, screens: List<ScreenPeriod>, zone: ZoneId, measuredFrom: Long?, measuredTo: Long?): Triple<Long, Long, Long>? {
        val from = day.minusDays(1).atTime(20, 0).atZone(zone).toInstant().toEpochMilli()
        val to = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        if (measuredFrom == null || measuredTo == null || measuredFrom > from || measuredTo < to) return null
        val on = screens.mapNotNull { s -> val a = maxOf(s.start, from); val b = minOf(s.end, to); if (b > a) a to b else null }.sortedBy { it.first }
        // Gaps between screen-on periods, then join neighbours separated only by a glance.
        val gaps = ArrayList<Pair<Long, Long>>()
        var cursor = from
        for ((a, b) in on) { if (a > cursor) gaps += cursor to a; cursor = maxOf(cursor, b) }
        if (to > cursor) gaps += cursor to to
        val spans = ArrayList<Triple<Long, Long, Long>>()             // start, end, inactive ms
        for ((a, b) in gaps) {
            val last = spans.lastOrNull()
            if (last != null && a - last.second <= GLANCE) spans[spans.lastIndex] = Triple(last.first, b, last.third + (b - a))
            else spans += Triple(a, b, b - a)
        }
        return spans.filter { it.third >= MIN_REST }.maxByOrNull { it.third }
    }
}

object LifeDayAggregator {
    private const val FOCUS_STRETCH = 25 * 60_000L

    fun domainOf(c: AttentionCategory): Domain? = when (c) {
        AttentionCategory.WORK -> Domain.WORK
        AttentionCategory.COMMUNICATION, AttentionCategory.SOCIAL -> Domain.RELATIONSHIPS
        AttentionCategory.LEARNING, AttentionCategory.NEWS -> Domain.LEARNING
        AttentionCategory.PHOTOS -> Domain.CREATION
        AttentionCategory.ENTERTAINMENT -> Domain.DIGITAL
        AttentionCategory.MONEY, AttentionCategory.SHOPPING, AttentionCategory.MAPS -> Domain.PERSONAL
        AttentionCategory.OTHER, AttentionCategory.UNCATEGORISED -> null
    }

    /**
     * @param totals usage totals (null = not measured that day)
     * @param rollup the day's behaviour rollup (null = none)
     * @param appMs foreground ms per package (empty when per-app detail is off)
     * @param screens screen-on periods covering [day-1 18:00, day+1 03:00) when still kept, else empty
     * @param sessions app sessions of the day when still kept, else empty
     * @param measuredFrom / measuredTo measurement coverage (Behaviour settings)
     * @param stepsByHour steps per local hour of the day (null = steps not allowed)
     */
    fun build(
        day: LocalDate, zone: ZoneId, now: Long,
        totals: UsageTotals?, rollup: DayRollup?, appMs: Map<String, Long>, categoryOf: (String) -> AttentionCategory,
        screens: List<ScreenPeriod>, sessions: List<UsageSession>, measuredFrom: Long?, measuredTo: Long?,
        notifSurfaced: Int?, notifHeld: Int?, stepsByHour: IntArray?, focusModeMs: Long?,
    ): LifeDay {
        val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val coverage = when {
            totals == null -> 0f
            totals.complete -> 1f
            else -> ((minOf(end, now) - maxOf(start, totals.measuredFrom)).coerceAtLeast(0) / 86_400_000f).coerceIn(0f, 1f)
        }
        val haveScreens = screens.isNotEmpty() && measuredFrom != null && measuredFrom <= start
        val rest = if (screens.isNotEmpty()) RestWindow.estimate(day, screens, zone, measuredFrom, measuredTo) else null
        val away = if (haveScreens) {
            val ws = day.atTime(LifeMinutesCalc.WAKE_START, 0).atZone(zone).toInstant().toEpochMilli()
            val we = day.atTime(LifeMinutesCalc.WAKE_END, 0).atZone(zone).toInstant().toEpochMilli()
            val upTo = minOf(we, now, measuredTo ?: now)
            if (upTo - ws >= 3_600_000L) LifeMinutesCalc.away(screens, ws, upTo) else null
        } else null
        val daySessions = sessions.filter { it.start in start until end }
        val hours = rollup?.hourScreenMin?.takeIf { it.size == 24 }
        val firstUse = hours?.let { h -> (4 until 24).firstOrNull { h[it] > 0 }?.let { it * 60 } }
        val lastUse = hours?.let { h -> (23 downTo 4).firstOrNull { h[it] > 0 }?.let { it * 60 + 59 } }
        val domains = HashMap<Domain, Int>()
        appMs.forEach { (pkg, ms) -> domainOf(categoryOf(pkg))?.let { d -> domains[d] = (domains[d] ?: 0) + (ms / 60_000L).toInt() } }
        val steps = stepsByHour?.sum()
        return LifeDay(
            day = day, coverage = coverage,
            screenMs = totals?.screenMs, unlocks = totals?.unlocks,
            checks = rollup?.checks, switches = rollup?.switches, repeatedRuns = rollup?.repeatedRuns,
            longestFocusMs = daySessions.maxOfOrNull { it.durationMs } ?: rollup?.longestMs,
            focusStretches = if (daySessions.isNotEmpty()) daySessions.count { it.durationMs >= FOCUS_STRETCH } else null,
            lateNightMs = rollup?.lateNightMs,
            firstUseMin = firstUse, lastUseMin = lastUse,
            restStart = rest?.first, restEnd = rest?.second, restMs = rest?.third,
            awayMs = away?.first, longestAwayMs = away?.second,
            domainMinutes = domains,
            notifSurfaced = notifSurfaced, notifHeld = notifHeld,
            steps = steps, activeMin = steps?.let { it / 100 },
            hourScreenMin = hours,
            focusModeMs = focusModeMs,
        )
    }

    /** Minutes after the previous evening's 18:00, so rest timing doesn't wrap at midnight. */
    fun restStartMinutes(d: LifeDay, zone: ZoneId): Double? = d.restStart?.let {
        val anchor = d.day.minusDays(1).atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
        (it - anchor) / 60_000.0
    }

}
