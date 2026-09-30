package com.riyo.app.domain.behaviour

import java.time.LocalDate
import java.time.ZoneId

/*
 * Phase 3B — one measured day, rolled up once (docs/PHASE_3B_PLAN.md §9). Srio, patterns, insights
 * and the profile read these rollups instead of re-scanning raw sessions and notifications.
 * Numbers only: no notification content, no names; package names only where a metric is per app.
 */

/** Every behavioural threshold in one place, so the methodology is explicit and adjustable. */
data class BehaviourThresholds(
    /** A screen-on period this long counts as an (estimated) phone check. */
    val estimatedCheckMinMs: Long = 2_000L,
    val quickCheckMs: Long = BehaviourMetrics.QUICK_CHECK_MS,
    val switchGapMs: Long = BehaviourMetrics.SWITCH_GAP_MS,
    /** A session of app X this soon after a notification from X is "notification-linked". */
    val linkWindowMs: Long = BehaviourMetrics.AFTER_NOTIFICATION_MS,
    /** Notifications of one thread closer than this are one burst (5 messages ≠ 5 events). */
    val burstGapMs: Long = 5 * 60_000L,
    /** Repeated short sessions: at least this many sessions of one app… */
    val repeatedMinSessions: Int = 3,
    /** …each at most this long… */
    val repeatedMaxSessionMs: Long = 60_000L,
    /** …with at most this long between one and the next. */
    val repeatedMaxGapMs: Long = 5 * 60_000L,
    /** A high-switch hour: at least this many switches… */
    val highSwitchMin: Int = 10,
    /** …and at least this multiple of the median over the hours the phone was in use that day. */
    val highSwitchFactor: Double = 2.0,
    val lateNightHours: Set<Int> = setOf(23, 0, 1, 2, 3, 4),
    /** A single-app stretch this long counts as a long uninterrupted stretch. */
    val longStretchMs: Long = 25 * 60_000L,
    /** Modes whose periods count as focus time. */
    val focusModes: Set<String> = setOf("FOCUS", "WORK"),
)

/** A notification as Behaviour sees it: which app, which thread, when. Never its content. */
data class NotificationMark(val packageName: String, val threadId: String, val postedAt: Long, val opened: Boolean = false)

/** A period in one attention mode (from mode history). */
data class ModePeriod(val mode: String, val start: Long, val end: Long)

/** Notifications of one thread close together: one "burst", however many messages. */
data class Burst(val packageName: String, val threadId: String, val start: Long, val end: Long, val count: Int)

data class DayRollup(
    val day: LocalDate,
    val unlocks: Int,
    /** Null when no screen-on periods were measured that day (older data). */
    val checks: Int?,
    val quickChecks: Int?,
    val returnedSoon: Int?,
    val switches: Int,
    val backAndForth: Int,
    val highSwitchHours: Int,
    val longestMs: Long,
    val longestHour: Int?,
    val repeatedRuns: Int,
    val repeatedSessions: Int,
    /** Package → runs of repeated short sessions (the only per-app field). */
    val repeatedApps: Map<String, Int>,
    /** Null = notification analysis was off (not measured, not zero). */
    val bursts: Int?,
    val burstNotifications: Int?,
    val linked: Int?,
    val respondedBursts: Int?,
    val lateNightMs: Long,
    /** Null = no mode history covers this day. */
    val focusMs: Long?,
    val focusChecks: Int?,
    val focusSwitches: Int?,
    val focusLinked: Int?,
    val hourScreenMin: List<Int>,
    val hourUnlocks: List<Int>,
    val hourChecks: List<Int>,
    val hourShort: List<Int>,
    val hourSwitches: List<Int>,
    val hourLinked: List<Int>?,
    val hourBursts: List<Int>?,
    /** Notifications opened by tapping them in the shade (exact, as Android reports it); null = analysis off. */
    val tapped: Int? = null,
) {
    val responseRate: Double? get() = if (bursts != null && bursts > 0 && respondedBursts != null) respondedBursts.toDouble() / bursts else null
    val screenMin: Int get() = hourScreenMin.sum()
    /** Screen minutes and switches in the hours the phone was in use. */
    val activeHours: Int get() = hourScreenMin.count { it > 0 }
}

object Rollups {
    fun bursts(marks: List<NotificationMark>, t: BehaviourThresholds): List<Burst> =
        marks.groupBy { it.threadId }.flatMap { (tid, list) ->
            val sorted = list.sortedBy { it.postedAt }
            val out = mutableListOf<Burst>()
            var start = sorted.first().postedAt; var last = start; var n = 0
            for (m in sorted) {
                if (n > 0 && m.postedAt - last > t.burstGapMs) {
                    out += Burst(sorted.first().packageName, tid, start, last, n); start = m.postedAt; n = 0
                }
                last = m.postedAt; n++
            }
            out += Burst(sorted.first().packageName, tid, start, last, n)
            out
        }.sortedBy { it.start }

    /** Pairs (previous, next) of consecutive sessions that are an app-to-app switch with the screen on. */
    fun switchPairs(sessions: List<UsageSession>, screens: List<ScreenPeriod>, t: BehaviourThresholds): List<Pair<UsageSession, UsageSession>> =
        sessions.sortedBy { it.start }.zipWithNext().filter { (a, b) ->
            a.packageName != b.packageName && b.start - a.end in -t.switchGapMs..t.switchGapMs &&
                (screens.isEmpty() || screens.any { it.start <= minOf(a.end, b.start) && it.end >= maxOf(a.end, b.start) })
        }

    /** Runs of repeated short sessions, per app: ≥ min sessions, each ≤ max, ≤ gap apart. */
    fun repeatedRuns(sessions: List<UsageSession>, t: BehaviourThresholds): List<List<UsageSession>> =
        sessions.groupBy { it.packageName }.flatMap { (_, list) ->
            val runs = mutableListOf<List<UsageSession>>()
            var cur = mutableListOf<UsageSession>()
            for (s in list.sortedBy { it.start }) {
                val short = s.durationMs <= t.repeatedMaxSessionMs
                val close = cur.isNotEmpty() && s.start - cur.last().end <= t.repeatedMaxGapMs
                if (short && (cur.isEmpty() || close)) cur += s
                else {
                    if (cur.size >= t.repeatedMinSessions) runs += cur
                    cur = if (short) mutableListOf(s) else mutableListOf()
                }
            }
            if (cur.size >= t.repeatedMinSessions) runs += cur
            runs
        }

    fun compute(
        day: LocalDate,
        zone: ZoneId,
        sessions: List<UsageSession>,
        unlocks: List<Long>,
        screens: List<ScreenPeriod>,
        notifications: List<NotificationMark>?,
        modes: List<ModePeriod>?,
        t: BehaviourThresholds = BehaviourThresholds(),
    ): DayRollup {
        val from = DailyAggregator.dayStart(day, zone)
        val to = DailyAggregator.dayStart(day.plusDays(1), zone)
        val zStart = day.atStartOfDay(zone)
        fun hourOf(ts: Long): Int = ((ts - from) / 3_600_000L).toInt().coerceIn(0, 23).let { h ->
            // Exact on DST days: find the hour whose window contains ts.
            (0 until 24).firstOrNull { ts < zStart.plusHours(it + 1L).toInstant().toEpochMilli() } ?: h
        }
        fun perHour(times: List<Long>): List<Int> = IntArray(24).also { a -> times.forEach { a[hourOf(it)]++ } }.toList()

        val daySessions = sessions.filter { it.start in from until to }.sortedBy { it.start }
        val dayUnlocks = unlocks.filter { it in from until to }
        val dayScreens = screens.filter { it.start in from until to }
        val measuredScreens = dayScreens.isNotEmpty()
        val checkScreens = dayScreens.filter { it.durationMs >= t.estimatedCheckMinMs }
        val c = BehaviourMetrics.checks(unlocks, screens, from, to)

        val pairs = switchPairs(daySessions, screens, t)
        val switchTimes = pairs.map { it.second.start }
        val backAndForth = daySessions.windowed(3).count { (a, b, x) ->
            a.packageName == x.packageName && a.packageName != b.packageName && (a to b) in pairs && (b to x) in pairs
        }
        val hourSwitches = perHour(switchTimes)
        val rhythm = BehaviourMetrics.rhythm(sessions, unlocks, day, zone)
        // High-switch hours: against the median of every hour the phone was in use (switching or not).
        val inUse = (0 until 24).filter { rhythm[it].screenMs > 0 || hourSwitches[it] > 0 }.map { hourSwitches[it].toLong() }
        val median = if (inUse.isEmpty()) 0.0 else Baseline.median(inUse).toDouble()
        val highHours = hourSwitches.count { it >= t.highSwitchMin && it >= median * t.highSwitchFactor }

        val longest = daySessions.maxByOrNull { it.durationMs }
        val runs = repeatedRuns(daySessions, t)

        val marks = notifications?.filter { it.postedAt in from until to }
        val bursts = marks?.let { bursts(it, t) }
        val byApp = marks?.groupBy({ it.packageName }, { it.postedAt })
        val linkedSessions = byApp?.let { m -> daySessions.filter { s -> m[s.packageName]?.any { s.start - it in 0..t.linkWindowMs } == true } }
        val responded = bursts?.count { b -> daySessions.any { it.packageName == b.packageName && it.start in b.start..(b.end + t.linkWindowMs) } }

        val focus = modes?.filter { it.mode in t.focusModes }?.mapNotNull { p ->
            val a = maxOf(p.start, from); val b = minOf(p.end, to); if (b > a) a to b else null
        }
        fun inFocus(ts: Long) = focus?.any { ts >= it.first && ts < it.second } == true

        return DayRollup(
            day = day,
            unlocks = dayUnlocks.size,
            checks = if (measuredScreens) checkScreens.size else null,
            quickChecks = c?.quick,
            returnedSoon = c?.returnedSoon,
            switches = pairs.size,
            backAndForth = backAndForth,
            highSwitchHours = highHours,
            longestMs = longest?.durationMs ?: 0L,
            longestHour = longest?.let { hourOf(it.start) },
            repeatedRuns = runs.size,
            repeatedSessions = runs.sumOf { it.size },
            repeatedApps = runs.groupingBy { it.first().packageName }.eachCount(),
            bursts = bursts?.size,
            burstNotifications = marks?.size,
            linked = linkedSessions?.size,
            respondedBursts = responded,
            lateNightMs = rhythm.filter { it.hour in t.lateNightHours }.sumOf { it.screenMs },
            focusMs = focus?.sumOf { it.second - it.first },
            focusChecks = focus?.let { checkScreens.count { s -> inFocus(s.start) } },
            focusSwitches = focus?.let { switchTimes.count(::inFocus) },
            focusLinked = focus?.let { linkedSessions?.count { s -> inFocus(s.start) } },
            hourScreenMin = rhythm.map { ((it.screenMs + 30_000L) / 60_000L).toInt() },   // rounded, so sums aren't biased low
            hourUnlocks = perHour(dayUnlocks),
            hourChecks = perHour(checkScreens.map { it.start }),
            hourShort = perHour(daySessions.filter { it.durationMs < BehaviourMetrics.SHORT_SESSION_MS }.map { it.start }),
            hourSwitches = hourSwitches,
            hourLinked = linkedSessions?.let { l -> perHour(l.map { it.start }) },
            hourBursts = bursts?.let { b -> perHour(b.map { it.start }) },
            tapped = marks?.count { it.opened },
        )
    }
}

/** Mode periods known to Riyo, and from when that record is complete (earlier days: not measured). */
data class ModeHistory(val coveredFrom: Long, val periods: List<ModePeriod>)

/** Your usual by this time of day, from rollups' hourly minutes (shared by Srio and Home). Null without a Ready baseline. */
fun Baseline.byNowFromRollups(days: List<DayUsage>, rollups: Map<LocalDate, DayRollup>, today: LocalDate, now: Long, zone: ZoneId, todayMs: Long): TodayVsUsual? {
    val type = DayType.of(today)
    val usable = eligible(days, today).mapNotNull { rollups[it.day] }
    if (usable.size < need(type)) return null
    val t = java.time.Instant.ofEpochMilli(now).atZone(zone)
    val h = t.hour
    val frac = (t.minute * 60 + t.second) / 3600.0
    val byNow = usable.map { r -> ((r.hourScreenMin.take(h).sum() + r.hourScreenMin[h] * frac) * 60_000L).toLong() }
    return TodayVsUsual(todayMs, median(byNow), usable.size, type)
}
