package com.riyo.app.domain.behaviour

import java.time.LocalDate
import java.time.ZoneId

/*
 * What Srio shows, built from measurements only. These models hold app labels, categories, numbers
 * and times: never notification content (Srio doesn't receive any) and never a judgement.
 */

data class AppLine(
    val packageName: String,
    val label: String,
    val foregroundMs: Long,
    val sessions: Int,
    /** Meets the "short, repeated sessions" definition that day. */
    val shortRepeated: Boolean,
    val category: AttentionCategory,
    val source: CategorySource,
    /** Sessions that began within 2 min of one of its notifications (null = not measured). */
    val afterNotification: Int?,
)

data class CategoryLine(val category: AttentionCategory, val foregroundMs: Long, val apps: List<AppLine>)

data class SrioDayModel(
    val day: LocalDate,
    val isToday: Boolean,
    val screenMs: Long,
    val sessions: Int,
    val unlocks: Int,
    /** Set when the day was only partly measured (measurement began after midnight). */
    val measuredFrom: Long?,
    val checks: Checks?,
    /** "36m above your usual weekday by this time" (only with a baseline). */
    val comparison: String?,
    /** "Your picture is still forming…" (until there is a baseline). */
    val forming: String?,
    /** Time available compared with your usual (only with a baseline, only when clearly under it). */
    val availableMs: Long?,
    val rhythm: List<HourSlot>,
    val parts: List<PartUsage>,
    /** Empty when per-app detail is off. Riyo itself is never in here. */
    val categories: List<CategoryLine>,
    val apps: List<AppLine>,
    val switching: Switching?,
    /** Total opens within 2 min of that app's notification; null = analysis off or nothing to relate. */
    val afterNotifications: Int?,
    /** Riyo's own use, kept apart from "where your time went". */
    val riyo: AppLine?,
) {
    /** Every string this model would put on screen (for privacy/wording tests). */
    val strings: List<String> get() = (apps + listOfNotNull(riyo)).map { it.label } +
        categories.map { it.category.label } + listOfNotNull(comparison, forming)
}

/** One day in Progress. Null = not measurable for that day (then it is left blank, never zero). */
data class ProgressDay(
    val day: LocalDate,
    val screenMs: Long,
    val sessions: Int,
    val unlocks: Int,
    val complete: Boolean,
    val quickChecks: Int?,
    val longestMs: Long?,
    val availableMs: Long?,
)

object SrioBuilder {
    /**
     * @param sessions stored app sessions overlapping the day (for rhythm, switching and patterns)
     * @param notifications (package, posted at) for the day, or null when notification analysis is off
     */
    fun day(
        usage: DayUsage,
        apps: List<AppUsage>,
        sessions: List<UsageSession>,
        unlocks: List<Long>,
        screens: List<ScreenPeriod>,
        notifications: List<Pair<String, Long>>?,
        isToday: Boolean,
        zone: ZoneId,
        label: (String) -> String,
        declaredCategory: (String) -> Int?,
        userCategories: Map<String, String>,
        evidence: Map<String, AppEvidence>,
        ownPackage: String,
        perApp: Boolean,
        comparison: String?,
        forming: String?,
        availableMs: Long?,
    ): SrioDayModel {
        val from = DailyAggregator.dayStart(usage.day, zone)
        val to = DailyAggregator.dayStart(usage.day.plusDays(1), zone)
        val after = notifications?.let { BehaviourMetrics.afterNotification(sessions, it, from, to) }
        val byApp = sessions.filter { it.start in from until to }.groupBy { it.packageName }
        val lines = if (!perApp) emptyList() else apps.map { a ->
            val (cat, src) = AppCategories.resolve(AttentionCategory.fromName(userCategories[a.packageName]), evidence[a.packageName], declaredCategory(a.packageName))
            AppLine(a.packageName, label(a.packageName), a.foregroundMs, a.sessions,
                BehaviourMetrics.shortRepeated(byApp[a.packageName].orEmpty()), cat, src,
                after?.let { it[a.packageName] ?: 0 })
        }
        val (own, others) = lines.partition { it.packageName == ownPackage }
        val categories = others.groupBy { it.category }.map { (c, l) -> CategoryLine(c, l.sumOf { it.foregroundMs }, l.sortedByDescending { it.foregroundMs }) }
            // Known categories by time; "Not categorised" last, whatever its size (it isn't a finding).
            .sortedWith(compareBy<CategoryLine> { it.category == AttentionCategory.UNCATEGORISED }.thenByDescending { it.foregroundMs })
        val rhythm = BehaviourMetrics.rhythm(sessions, unlocks, usage.day, zone)
        return SrioDayModel(
            day = usage.day,
            isToday = isToday,
            screenMs = usage.screenTimeMs,
            sessions = usage.sessions,
            unlocks = usage.unlocks,
            measuredFrom = usage.measuredFrom.takeIf { it > from },
            checks = BehaviourMetrics.checks(unlocks, screens, from, to),
            comparison = comparison,
            forming = forming,
            availableMs = availableMs,
            rhythm = rhythm,
            parts = BehaviourMetrics.parts(rhythm),
            categories = categories,
            apps = others.sortedByDescending { it.foregroundMs },
            switching = BehaviourMetrics.switching(sessions, screens, from, to),
            afterNotifications = after?.filterKeys { it != ownPackage }?.values?.sum()?.takeIf { notifications.isNotEmpty() },
            riyo = own.firstOrNull(),
        )
    }

    /** Past days for Progress: what's measurable for each (quick checks etc. only while sessions are kept). */
    fun progress(
        days: List<DayUsage>,
        sessions: List<UsageSession>,
        unlocks: List<Long>,
        screens: List<ScreenPeriod>,
        sessionsKeptFrom: LocalDate,
        zone: ZoneId,
        /** Every stored day (for each day's own baseline). */
        allDays: List<DayUsage> = days,
    ): List<ProgressDay> = days.map { d ->
        val from = DailyAggregator.dayStart(d.day, zone)
        val to = DailyAggregator.dayStart(d.day.plusDays(1), zone)
        val kept = d.day >= sessionsKeptFrom
        val usual = (Baseline.status(allDays, d.day) as? BaselineStatus.Ready)?.usualMs
        ProgressDay(
            day = d.day, screenMs = d.screenTimeMs, sessions = d.sessions, unlocks = d.unlocks, complete = d.complete,
            quickChecks = if (kept) BehaviourMetrics.checks(unlocks, screens, from, to)?.quick else null,
            longestMs = if (kept) sessions.filter { it.start in from until to }.maxOfOrNull { it.durationMs } else null,
            availableMs = if (d.complete && usual != null)
                BehaviourMetrics.available(TodayVsUsual(d.screenTimeMs, usual, 0, DayType.of(d.day))) else null,
        )
    }

    /** Riyo's own evidence about each app, from notification counts. */
    fun evidence(items: List<Triple<String, Boolean, String?>>): Map<String, AppEvidence> =
        items.groupBy { it.first }.mapValues { (_, l) ->
            AppEvidence(
                conversations = l.count { it.second },
                money = l.count { it.third == "MONEY" },
                deliveries = l.count { it.third == "DELIVERY" },
            )
        }
}

enum class LaneKind { CATEGORY, REPEATED, SWITCHING, FOCUS }

/** One row of the attention rhythm: a value per clock hour (minutes, or a count). */
data class RhythmLane(val label: String, val kind: LaneKind, val values: List<Int>) {
    val total: Int get() = values.sum()
}

/** The day as lanes: where attention went (by category), repeated checking, switching and focus-mode time. */
object RhythmLanes {
    fun build(
        day: LocalDate,
        zone: ZoneId,
        sessions: List<UsageSession>,
        category: (String) -> AttentionCategory,
        ownPackage: String,
        rollup: DayRollup?,
        modes: List<ModePeriod>?,
        t: BehaviourThresholds = BehaviourThresholds(),
        maxCategories: Int = 3,
    ): List<RhythmLane> {
        val start = day.atStartOfDay(zone)
        val bounds = (0..24).map { start.plusHours(it.toLong()).toInstant().toEpochMilli() }
        fun minutes(intervals: List<Pair<Long, Long>>): List<Int> = (0 until 24).map { h ->
            (DailyAggregator.unionMs(intervals.mapNotNull { (a, b) -> val x = maxOf(a, bounds[h]); val y = minOf(b, bounds[h + 1]); if (y > x) x to y else null }) / 60_000L).toInt()
        }
        val used = sessions.filter { it.packageName != ownPackage && it.end > bounds[0] && it.start < bounds[24] }
        val byCat = used.groupBy { category(it.packageName) }.mapValues { (_, l) -> minutes(l.map { it.start to it.end }) }
        val ranked = byCat.entries.filter { it.key != AttentionCategory.UNCATEGORISED }.sortedByDescending { it.value.sum() }
        val shown = ranked.take(maxCategories)
        val rest = byCat.entries.filter { it !in shown }
        val lanes = shown.map { RhythmLane(it.key.label, LaneKind.CATEGORY, it.value) }.toMutableList()
        if (rest.isNotEmpty()) lanes += RhythmLane("Everything else", LaneKind.CATEGORY, (0 until 24).map { h -> rest.sumOf { it.value[h] }.coerceAtMost(60) })
        val daySessions = sessions.filter { it.start in bounds[0] until bounds[24] }
        val runStarts = Rollups.repeatedRuns(daySessions, t).flatten().map { s -> (0 until 24).first { s.start < bounds[it + 1] } }
        lanes += RhythmLane("Repeated checking", LaneKind.REPEATED, (0 until 24).map { h -> runStarts.count { it == h } })
        rollup?.let { lanes += RhythmLane("App switching", LaneKind.SWITCHING, it.hourSwitches) }
        modes?.filter { it.mode in t.focusModes }?.takeIf { it.isNotEmpty() }?.let { f ->
            lanes += RhythmLane("Focus or Work mode", LaneKind.FOCUS, minutes(f.map { it.start to it.end }))
        }
        return lanes.filter { it.total > 0 || it.kind == LaneKind.SWITCHING }
    }
}
