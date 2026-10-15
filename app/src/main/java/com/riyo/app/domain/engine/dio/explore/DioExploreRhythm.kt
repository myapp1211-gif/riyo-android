package com.riyo.app.domain.engine.dio.explore

import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/*
 * DIO PROTOTYPE (dashboard stream, OWNER-DIO-PROTOTYPE-1015) — the rhythm of what Riyo kept: a soft 24-hour strip
 * (Today) or 7-day strip (7 Days), from real posting times only. Pure and read-only: counts, never content; no
 * comparison with "usual", no judgement, no score. A cell with nothing is a recorded zero, never "quiet".
 */

/** One cell of the strip: the hour (or day) starting at [start], and how many notifications Riyo kept in it. */
data class DioRhythmCell(val start: Long, val count: Int)

data class DioRhythm(
    /** Oldest first; the last cell is the current hour (Today) or today (7 Days). */
    val cells: List<DioRhythmCell>,
    val hourly: Boolean,
) {
    val total: Int get() = cells.sumOf { it.count }
    val max: Int get() = cells.maxOfOrNull { it.count } ?: 0

    /** 0 = nothing kept (drawn as an outline), 1..3 = tone steps relative to the fullest cell. */
    fun level(cell: DioRhythmCell): Int = if (cell.count <= 0 || max <= 0) 0 else ((cell.count * 3 + max - 1) / max).coerceIn(1, 3)
}

object DioExploreRhythm {
    private const val HOUR = 3_600_000L

    /** The last 24 clock hours, ending with the current one. Items older than the first hour fall outside the strip. */
    fun hours(postedAt: List<Long>, now: Long, zone: ZoneId): DioRhythm {
        val current = Instant.ofEpochMilli(now).atZone(zone).truncatedTo(ChronoUnit.HOURS)
        val starts = (23 downTo 0).map { current.minusHours(it.toLong()).toInstant().toEpochMilli() }
        val counts = IntArray(24)
        postedAt.forEach { t ->
            if (t > now) return@forEach
            val i = starts.indexOfLast { it <= t }
            if (i >= 0 && t < starts[i] + HOUR) counts[i]++
        }
        return DioRhythm(starts.mapIndexed { i, s -> DioRhythmCell(s, counts[i]) }, hourly = true)
    }

    /** The last 7 calendar days, today last. */
    fun days(postedAt: List<Long>, now: Long, zone: ZoneId): DioRhythm {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val byDay = postedAt.filter { it <= now }.groupingBy { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }.eachCount()
        val cells = (6 downTo 0).map { k ->
            val d = today.minusDays(k.toLong())
            DioRhythmCell(d.atStartOfDay(zone).toInstant().toEpochMilli(), byDay[d] ?: 0)
        }
        return DioRhythm(cells, hourly = false)
    }

    /**
     * One plain line about when Riyo kept the most, only when it clearly leads; else null (no claim).
     * Hourly: a two-hour window holding at least 40 % of at least 4 items (the rule SpioMap.peak uses).
     * Daily: one day strictly above every other, with at least 4 items.
     * [time] formats an hour start ("09:00"); the day name comes from the zone's calendar.
     */
    fun peakLine(r: DioRhythm, zone: ZoneId, time: (Long) -> String): String? {
        if (r.total < 4) return null
        return if (r.hourly) {
            val c = r.cells
            if (c.size < 2) return null
            val s = (0 until c.size - 1).maxByOrNull { c[it].count + c[it + 1].count } ?: return null
            if ((c[s].count + c[s + 1].count) * 10 < r.total * 4) return null
            "Riyo kept the most between ${time(c[s].start)} and ${time(c[s + 1].start + HOUR)}."
        } else {
            val top = r.cells.maxByOrNull { it.count } ?: return null
            if (r.cells.count { it.count == top.count } > 1) return null
            val today = r.cells.last() == top
            val name = if (today) "today" else "on " + dayName(top.start, zone)
            "Of the last 7 days, Riyo kept the most $name."
        }
    }

    fun dayName(start: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(start).atZone(zone).dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)

    fun shortDay(start: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(start).atZone(zone).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)

    /** Spoken description of the strip: every non-empty cell with its real count. */
    fun describe(r: DioRhythm, zone: ZoneId, time: (Long) -> String): String {
        if (r.total == 0) return if (r.hourly) "No notifications kept in the last 24 hours." else "No notifications kept in the last 7 days."
        val parts = r.cells.filter { it.count > 0 }.joinToString("; ") { c ->
            val at = if (r.hourly) time(c.start) else (if (c == r.cells.last()) "Today" else dayName(c.start, zone))
            "$at, ${c.count}"
        }
        return (if (r.hourly) "Notifications Riyo kept, hour by hour: " else "Notifications Riyo kept, day by day: ") + parts + "."
    }

}
