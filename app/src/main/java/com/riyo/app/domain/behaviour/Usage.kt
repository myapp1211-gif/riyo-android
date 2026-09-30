package com.riyo.app.domain.behaviour

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/*
 * Phase 3A — MEASURE THE PHONE.
 *
 * Pure, Android-free measurement: raw usage events → app sessions → day summaries. No
 * interpretation happens here: a session is a period an app was in the foreground, nothing more
 * (not "a distraction", not "intentional"). Package names and timestamps only; no content.
 */

/** The Android usage events Phase 3A uses (mapped from UsageEvents.Event by the Android layer). */
enum class UsageKind { RESUMED, PAUSED, STOPPED, SCREEN_ON, SCREEN_OFF, UNLOCK, SHUTDOWN, STARTUP }

data class RawUsageEvent(val ts: Long, val packageName: String, val kind: UsageKind, val className: String? = null)

/** One app in the foreground, start → end. [open] = still in the foreground at the end of the window. */
data class UsageSession(val packageName: String, val start: Long, val end: Long, val open: Boolean = false) {
    val durationMs: Long get() = end - start
}

data class BuildResult(
    /** Sessions that ended inside the window (final). */
    val closed: List<UsageSession>,
    /** Sessions still in the foreground at the window end, counted up to it (provisional). */
    val open: List<UsageSession>,
    /** Unlock timestamps (keyguard dismissed). */
    val unlocks: List<Long>,
    /** Screen-on periods that ended inside the window (screen interactive → non-interactive). */
    val screens: List<ScreenPeriod> = emptyList(),
    /** When the screen came on, if it is still on at the window end (read again next time). */
    val screenOnSince: Long? = null,
    /** The earliest event Android returned (measurement can't be claimed before it). */
    val firstEventAt: Long?,
)

object SessionBuilder {
    /** Switching screens inside one app (≤ 2 s gap) is one session. */
    const val MERGE_GAP_MS = 2_000L
    /** Shorter than this is a transition, not use. */
    const val MIN_SESSION_MS = 1_000L

    /** Not app use: the home screen, the status bar and Android itself (as Digital Wellbeing does). */
    val SYSTEM_EXCLUDED = setOf("android", "com.android.systemui")

    fun build(events: List<RawUsageEvent>, windowEnd: Long, excluded: Set<String> = SYSTEM_EXCLUDED): BuildResult {
        val start = mutableMapOf<String, Long>()              // package → when it came to the foreground
        val resumed = mutableMapOf<String, MutableSet<String>>() // package → activities currently resumed
        val raw = mutableListOf<UsageSession>()
        val unlocks = mutableListOf<Long>()
        val screens = mutableListOf<ScreenPeriod>()
        var screenOn: Long? = null
        fun screenOff(at: Long) { screenOn?.let { if (at > it) screens += ScreenPeriod(it, at) }; screenOn = null }
        var lastTs: Long? = null

        fun close(pkg: String, at: Long) {
            val s = start.remove(pkg) ?: return
            resumed.remove(pkg)
            if (at > s) raw += UsageSession(pkg, s, at)
        }
        fun closeAll(at: Long) = start.keys.toList().forEach { close(it, at) }

        for (e in events.sortedWith(compareBy<RawUsageEvent> { it.ts }.thenBy { it.kind.ordinal })) {
            when (e.kind) {
                UsageKind.RESUMED -> if (e.packageName !in excluded) {
                    resumed.getOrPut(e.packageName) { mutableSetOf() }.add(e.className.orEmpty())
                    start.putIfAbsent(e.packageName, e.ts)
                }
                UsageKind.PAUSED, UsageKind.STOPPED -> {
                    // Only the activity that paused/stopped leaves. Moving between screens of one app,
                    // Android reports "A stopped" *after* "B resumed": that must not end B's session
                    // (measured on a real phone: a fallback that did so undercounted WhatsApp by 59 %).
                    val set = resumed[e.packageName]
                    if (set != null && set.remove(e.className.orEmpty()) && set.isEmpty()) close(e.packageName, e.ts)
                }
                UsageKind.SCREEN_OFF, UsageKind.SHUTDOWN -> { closeAll(e.ts); screenOff(e.ts) }
                // A restart without a shutdown event: nothing was in use while the phone was off.
                UsageKind.STARTUP -> { closeAll(lastTs ?: e.ts); screenOff(lastTs ?: e.ts) }
                UsageKind.UNLOCK -> unlocks += e.ts
                UsageKind.SCREEN_ON -> if (screenOn == null) screenOn = e.ts
            }
            lastTs = e.ts
        }
        val open = start.map { (pkg, s) -> UsageSession(pkg, s, maxOf(s, windowEnd), open = true) }
        val merged = merge(raw + open)
        return BuildResult(
            closed = merged.filter { !it.open && it.durationMs >= MIN_SESSION_MS },
            open = merged.filter { it.open },
            unlocks = unlocks,
            screens = screens,
            screenOnSince = screenOn,
            firstEventAt = events.minOfOrNull { it.ts },
        )
    }

    /** Joins back-to-back sessions of the same app (≤ [MERGE_GAP_MS] apart). */
    fun merge(sessions: List<UsageSession>): List<UsageSession> =
        sessions.groupBy { it.packageName }.flatMap { (_, list) ->
            list.sortedBy { it.start }.fold(mutableListOf<UsageSession>()) { acc, s ->
                val last = acc.lastOrNull()
                if (last != null && s.start - last.end <= MERGE_GAP_MS) {
                    acc[acc.size - 1] = last.copy(end = maxOf(last.end, s.end), open = last.open || s.open)
                } else acc += s
                acc
            }
        }.sortedBy { it.start }
}

/** The screen on (interactive), start → end. A "check" of the phone is one of these. */
data class ScreenPeriod(val start: Long, val end: Long) {
    val durationMs: Long get() = end - start
}

/** Per app, per day. */
data class AppUsage(val packageName: String, val foregroundMs: Long, val sessions: Int)

/**
 * One measured day. [complete] = measured from its start to its end, so it can be compared and used
 * in a baseline; a partial day is shown with [measuredFrom] and never used as "your usual".
 */
data class DayUsage(
    val day: LocalDate,
    val screenTimeMs: Long,
    val sessions: Int,
    val unlocks: Int,
    val apps: List<AppUsage>,
    val measuredFrom: Long,
    val complete: Boolean,
)

object DailyAggregator {
    fun dayStart(day: LocalDate, zone: ZoneId): Long = day.atStartOfDay(zone).toInstant().toEpochMilli()
    fun dayOf(ts: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ts).atZone(zone).toLocalDate()

    /** Total length of the union of intervals (overlapping apps in split screen count once). */
    fun unionMs(intervals: List<Pair<Long, Long>>): Long {
        var total = 0L
        var curStart = Long.MIN_VALUE
        var curEnd = Long.MIN_VALUE
        for ((s, e) in intervals.filter { it.second > it.first }.sortedBy { it.first }) {
            if (s > curEnd) {
                if (curEnd > curStart) total += curEnd - curStart
                curStart = s; curEnd = e
            } else if (e > curEnd) curEnd = e
        }
        if (curEnd > curStart) total += curEnd - curStart
        return total
    }

    /**
     * @param firstMeasuredAt when measurement actually began (earliest event Android returned)
     * @param measuredUntil how far measurement has run (the last collection time)
     */
    fun aggregate(
        sessions: List<UsageSession>,
        unlocks: List<Long>,
        day: LocalDate,
        zone: ZoneId,
        firstMeasuredAt: Long,
        measuredUntil: Long,
    ): DayUsage {
        val from = dayStart(day, zone)
        val to = dayStart(day.plusDays(1), zone)
        // Split exactly at midnight: each day gets only its own part of a session.
        val clipped = sessions.mapNotNull { s ->
            val a = maxOf(s.start, from); val b = minOf(s.end, to)
            if (b > a) s to (a to b) else null
        }
        val apps = clipped.groupBy { it.first.packageName }.map { (pkg, list) ->
            AppUsage(pkg, unionMs(list.map { it.second }), list.count { it.first.start in from until to })
        }.filter { it.foregroundMs > 0 }.sortedByDescending { it.foregroundMs }
        return DayUsage(
            day = day,
            screenTimeMs = unionMs(clipped.map { it.second }),
            sessions = sessions.count { it.start in from until to },   // counted on the day it started
            unlocks = unlocks.count { it in from until to },
            apps = apps,
            measuredFrom = maxOf(from, firstMeasuredAt),
            complete = firstMeasuredAt <= from && measuredUntil >= to,
        )
    }

    /** Screen time on [day] from its midnight up to [untilOffsetMs] later (for "by this time of day"). */
    fun usageUntil(sessions: List<UsageSession>, day: LocalDate, zone: ZoneId, untilOffsetMs: Long): Long {
        val from = dayStart(day, zone)
        val to = minOf(from + untilOffsetMs, dayStart(day.plusDays(1), zone))
        return unionMs(sessions.mapNotNull { s -> val a = maxOf(s.start, from); val b = minOf(s.end, to); if (b > a) a to b else null })
    }
}
