package com.riyo.app.domain.behaviour

import com.riyo.app.domain.model.RiyoNotification
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/*
 * Phase 5C.
 *
 * LIFE MINUTES — the time AWAY from the phone, measured, never assumed. During waking hours
 * (7 AM–11 PM), the gaps between screen-on periods that last at least [MIN_AWAY] are "away"; a
 * glance between them is not. "Reclaimed" is defined honestly (contract §54): away minutes ABOVE the
 * user's own usual by this time on the same kind of day, only with ≥ 3 such days measured.
 *
 * ATTENTION FORECAST — tomorrow's interruption load by part of day, from the user's own history (the
 * notifications Riyo rated worth surfacing, per hour, on the same kind of day) plus what is already
 * known for tomorrow. Weather words relative to the user's own normal, never a score.
 */

data class LifeMinutes(
    val awayMs: Long,
    val longestMs: Long,
    val longestFrom: Long?,
    val longestTo: Long?,
    /** Median away by this time on the same kind of day (≥ 3 measured days), else null. */
    val usualByNowMs: Long?,
    val type: DayType,
) {
    /** Evidence-based reclaimed time: above the user's own usual by ≥ 10 minutes. */
    val reclaimedMs: Long? get() = usualByNowMs?.let { awayMs - it }?.takeIf { it >= 10 * 60_000L }
}

object LifeMinutesCalc {
    const val WAKE_START = 7
    const val WAKE_END = 23
    const val MIN_AWAY = 5 * 60_000L

    /** Total away time and the longest away stretch within [from, to). */
    fun away(screens: List<ScreenPeriod>, from: Long, to: Long): Triple<Long, Long, Pair<Long, Long>?> {
        if (to <= from) return Triple(0L, 0L, null)
        val on = screens.mapNotNull { s -> val a = maxOf(s.start, from); val b = minOf(s.end, to); if (b > a) a to b else null }.sortedBy { it.first }
        var cursor = from
        var total = 0L
        var longest: Pair<Long, Long>? = null
        fun gap(a: Long, b: Long) {
            if (b - a < MIN_AWAY) return
            total += b - a
            if (longest == null || b - a > longest!!.second - longest!!.first) longest = a to b
        }
        for ((a, b) in on) { if (a > cursor) gap(cursor, a); cursor = maxOf(cursor, b) }
        gap(cursor, to)
        return Triple(total, longest?.let { it.second - it.first } ?: 0L, longest)
    }

    private fun wake(day: LocalDate, zone: ZoneId): Pair<Long, Long> =
        day.atTime(WAKE_START, 0).atZone(zone).toInstant().toEpochMilli() to day.atTime(WAKE_END, 0).atZone(zone).toInstant().toEpochMilli()

    /**
     * @param today screen periods for today
     * @param past (day, screen periods) for earlier fully measured days
     * @param measuredFrom nothing before this counts (measurement began then)
     * @param measuredTo what has been collected so far (Android's records are read periodically)
     */
    fun of(
        today: List<ScreenPeriod>, past: List<Pair<LocalDate, List<ScreenPeriod>>>, now: Long, zone: ZoneId,
        measuredFrom: Long?, measuredTo: Long?,
    ): LifeMinutes? {
        val day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val (ws, we) = wake(day, zone)
        val from = maxOf(ws, measuredFrom ?: Long.MAX_VALUE)
        val to = minOf(now, we, measuredTo ?: now)
        if (measuredFrom == null || to - from < 30 * 60_000L) return null
        val (total, longest, span) = away(today, from, to)
        val type = DayType.of(day)
        val clock = to - day.atStartOfDay(zone).toInstant().toEpochMilli()
        val usual = past.filter { (d, s) -> DayType.of(d) == type && s.isNotEmpty() }.map { (d, s) ->
            val (ps, _) = wake(d, zone)
            away(s, ps, d.atStartOfDay(zone).toInstant().toEpochMilli() + clock).first
        }
        val median = if (usual.size >= 3) usual.sorted()[usual.size / 2] else null
        return LifeMinutes(total, longest, span?.first, span?.second, median, type)
    }
}

enum class Weather(val label: String) { CALM("calm"), BUSY("busy"), STORMY("stormy") }

data class ForecastPart(val name: String, val from: Int, val to: Int, val weather: Weather, val expected: Int, val known: List<String>)

data class Forecast(val day: LocalDate, val parts: List<ForecastPart>, val calmest: Pair<Int, Int>?, val days: Int) {
    /** "Tomorrow: a stormy morning, a calm evening." */
    val headline: String get() {
        val stormy = parts.filter { it.weather == Weather.STORMY }.map { it.name.lowercase() }
        val calm = parts.filter { it.weather == Weather.CALM }.map { it.name.lowercase() }
        return when {
            stormy.isEmpty() && calm.size == parts.size -> "Tomorrow looks calm all day."
            stormy.isNotEmpty() && calm.isNotEmpty() -> "Tomorrow: a stormy ${stormy.first()}, a calm ${calm.first()}."
            stormy.isNotEmpty() -> "Tomorrow: a stormy ${stormy.joinToString(" and ")}."
            calm.isNotEmpty() -> "Tomorrow: a calm ${calm.joinToString(" and ")}, busy otherwise."
            else -> "Tomorrow looks like a usual ${DayType.of(day).label}."
        }
    }
}

object AttentionForecast {
    private val PARTS = listOf(Triple("Morning", 6, 12), Triple("Afternoon", 12, 18), Triple("Evening", 18, 23))

    /**
     * @param items Riyo's notifications (retention window): interruptions = the ones it rated worth
     *   surfacing (not Low/Noise), per hour, per day
     * @param known tomorrow's known moments (hour, label), e.g. "3 PM meeting"
     */
    fun tomorrow(items: List<RiyoNotification>, known: List<Pair<Float, String>>, now: Long, zone: ZoneId): Forecast? {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val target = today.plusDays(1)
        val type = DayType.of(target)
        val byDay = items.filter { !it.isDemo && !it.level.isFiltered }
            .groupBy { Instant.ofEpochMilli(it.postedAt).atZone(zone).toLocalDate() }
            .filterKeys { it < today }
        val sameType = byDay.filterKeys { DayType.of(it) == type }.takeIf { it.size >= 3 } ?: byDay.takeIf { it.size >= 3 } ?: return null
        fun perHour(list: List<RiyoNotification>) = IntArray(24).also { a -> list.forEach { a[Instant.ofEpochMilli(it.postedAt).atZone(zone).hour]++ } }
        val days = sameType.values.map(::perHour)
        val expected = IntArray(24) { h -> days.map { it[h] }.sorted()[days.size / 2] }
        // The user's own normal hourly rate over waking hours (all days), to judge "calm" and "stormy".
        val all = byDay.values.map(::perHour)
        val normal = (all.sumOf { d -> (7 until 23).sumOf { d[it] } }.toDouble() / (all.size * 16)).coerceAtLeast(0.1)
        val parts = PARTS.map { (name, a, b) ->
            val sum = (a until b).sumOf { expected[it] }
            val rate = sum.toDouble() / (b - a)
            val knownHere = known.filter { it.first >= a && it.first < b }.map { it.second }
            var w = when { rate >= normal * 1.5 -> Weather.STORMY; rate <= normal * 0.6 -> Weather.CALM; else -> Weather.BUSY }
            if (w == Weather.CALM && knownHere.isNotEmpty()) w = Weather.BUSY
            ForecastPart(name, a, b, w, sum, knownHere)
        }
        val busyHours = known.map { it.first.toInt() }.toSet()
        val calmest = (8..20).filter { it !in busyHours && it + 1 !in busyHours }.minByOrNull { expected[it] + expected[it + 1] }?.let { it to it + 2 }
        return Forecast(target, parts, calmest, sameType.size)
    }
}
