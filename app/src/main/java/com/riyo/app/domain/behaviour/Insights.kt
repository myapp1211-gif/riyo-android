package com.riyo.app.domain.behaviour

import java.time.LocalDate
import java.time.ZoneId

/*
 * Phase 3A V2 — what the measurements mean, as DEFINED CALCULATIONS.
 *
 * Every metric here has a written definition (docs/PHASE_3A_V2_AUDIT.md §5) and returns null (or
 * a "not enough data" result) when it can't be measured reliably. Nothing here guesses intent or
 * causation: a session after a notification is "after", never "because of".
 */

/** Unlocks and what happened around them, for one day. */
data class Checks(
    /** Times the phone was unlocked. */
    val unlocks: Int,
    /** Unlocked screen-on periods shorter than [BehaviourMetrics.QUICK_CHECK_MS]. */
    val quick: Int,
    /** Unlocks within [BehaviourMetrics.RETURN_MS] of the screen last going off. */
    val returnedSoon: Int,
)

/** One clock hour of a day. */
data class HourSlot(val hour: Int, val screenMs: Long, val unlocks: Int, val topApps: List<Pair<String, Long>>)

enum class DayPart(val label: String, val hours: List<Int>) {
    MORNING("Morning", (5..11).toList()),
    AFTERNOON("Afternoon", (12..16).toList()),
    EVENING("Evening", (17..20).toList()),
    LATE_NIGHT("Late night", (21..23).toList() + (0..4).toList()),
}

data class PartUsage(val part: DayPart, val screenMs: Long, val unlocks: Int)

data class Switching(
    /** Moves from one app straight to another (≤ [BehaviourMetrics.SWITCH_GAP_MS], screen stayed on). */
    val switches: Int,
    /** The longest single stretch in one app (not "focus": Android can't see intent). */
    val longest: UsageSession?,
)

object BehaviourMetrics {
    const val QUICK_CHECK_MS = 60_000L
    const val RETURN_MS = 5 * 60_000L
    const val SWITCH_GAP_MS = 60_000L
    const val MIN_SESSIONS_FOR_SWITCHING = 10
    const val AFTER_NOTIFICATION_MS = 2 * 60_000L
    const val SHORT_SESSION_MS = 60_000L
    const val SHORT_REPEATED_MIN_SESSIONS = 10

    /**
     * Null when no screen-on periods were measured in [from, to) (older data, before V2): then only
     * the unlock count is known, and quick checks aren't claimed.
     */
    fun checks(unlocks: List<Long>, screens: List<ScreenPeriod>, from: Long, to: Long): Checks? {
        val dayUnlocks = unlocks.filter { it in from until to }.sorted()
        val periods = screens.sortedBy { it.start }
        if (periods.none { it.start in from until to }) return null
        val unlockedPeriods = periods.filter { p -> p.start in from until to && dayUnlocks.any { it in p.start..p.end } }
        val quick = unlockedPeriods.count { it.durationMs < QUICK_CHECK_MS }
        val returned = dayUnlocks.count { u ->
            val lastOff = periods.lastOrNull { it.end <= u }?.end
            // The screen went off, and the phone was unlocked again soon after.
            lastOff != null && u - lastOff in 0..RETURN_MS
        }
        return Checks(dayUnlocks.size, quick, returned)
    }

    /** Screen attention and unlocks in each clock hour of [day] (sessions split at hour edges). */
    fun rhythm(sessions: List<UsageSession>, unlocks: List<Long>, day: LocalDate, zone: ZoneId): List<HourSlot> {
        val start = day.atStartOfDay(zone)
        return (0 until 24).map { h ->
            val a = start.plusHours(h.toLong()).toInstant().toEpochMilli()
            val b = start.plusHours(h + 1L).toInstant().toEpochMilli()
            val clipped = sessions.mapNotNull { s -> val x = maxOf(s.start, a); val y = minOf(s.end, b); if (y > x) s.packageName to (x to y) else null }
            val perApp = clipped.groupBy({ it.first }, { it.second }).mapValues { DailyAggregator.unionMs(it.value) }
            HourSlot(h, DailyAggregator.unionMs(clipped.map { it.second }), unlocks.count { it in a until b },
                perApp.entries.sortedByDescending { it.value }.take(3).map { it.key to it.value })
        }
    }

    fun parts(rhythm: List<HourSlot>): List<PartUsage> = DayPart.entries.map { p ->
        val slots = rhythm.filter { it.hour in p.hours }
        PartUsage(p, slots.sumOf { it.screenMs }, slots.sumOf { it.unlocks })
    }

    /**
     * App-to-app moves among sessions that started in [from, to). With screen periods known, a move
     * counts only if the screen stayed on between the two apps; null below [MIN_SESSIONS_FOR_SWITCHING].
     */
    fun switching(sessions: List<UsageSession>, screens: List<ScreenPeriod>, from: Long, to: Long): Switching? {
        val day = sessions.filter { it.start in from until to }.sortedBy { it.start }
        if (day.size < MIN_SESSIONS_FOR_SWITCHING) return null
        val switches = day.zipWithNext().count { (a, b) ->
            val gap = b.start - a.end
            a.packageName != b.packageName && gap in -SWITCH_GAP_MS..SWITCH_GAP_MS &&
                (screens.isEmpty() || screens.any { it.start <= minOf(a.end, b.start) && it.end >= maxOf(a.end, b.start) })
        }
        return Switching(switches, day.maxByOrNull { it.durationMs })
    }

    /**
     * Sessions of an app that began within [AFTER_NOTIFICATION_MS] after a notification from that same app
     * (each session counted once). Correlation in time only.
     */
    fun afterNotification(sessions: List<UsageSession>, notifications: List<Pair<String, Long>>, from: Long, to: Long): Map<String, Int> {
        val byApp = notifications.groupBy({ it.first }, { it.second }).mapValues { it.value.sorted() }
        return sessions.filter { it.start in from until to }.mapNotNull { s ->
            val posted = byApp[s.packageName] ?: return@mapNotNull null
            if (posted.any { s.start - it in 0..AFTER_NOTIFICATION_MS }) s.packageName else null
        }.groupingBy { it }.eachCount()
    }

    /** "Short, repeated sessions": at least [SHORT_REPEATED_MIN_SESSIONS] sessions and a median under a minute. */
    fun shortRepeated(appSessions: List<UsageSession>): Boolean =
        appSessions.size >= SHORT_REPEATED_MIN_SESSIONS && Baseline.median(appSessions.map { it.durationMs }) < SHORT_SESSION_MS

    /**
     * Time available compared with your usual: only when there IS a usual, and today is clearly
     * under it (past the same "about the same" threshold Srio uses for comparisons).
     */
    fun available(vs: TodayVsUsual): Long? {
        val threshold = maxOf(5 * 60_000L, vs.usualByNowMs / 10)
        return (-vs.diffMs).takeIf { it >= threshold }
    }
}

/** A recurring window of phone checks, with the evidence for it. */
data class CheckingPattern(
    val startHour: Int,
    val endHour: Int,
    val type: DayType,
    /** Days (of [daysConsidered]) on which the window had at least [Patterns.MIN_UNLOCKS] unlocks. */
    val daysSeen: Int,
    val daysConsidered: Int,
    val typicalUnlocks: Int,
    val typicalShortSessions: Int,
) {
    val key: String get() = "${type.name}:$startHour"
}

sealed interface PatternResult {
    data class NotEnoughData(val type: DayType, val have: Int, val need: Int) : PatternResult
    data class Found(val patterns: List<CheckingPattern>, val daysConsidered: Int) : PatternResult
}

/** One complete measured day, with what patterns look at. */
data class DayDetail(val day: LocalDate, val sessions: List<UsageSession>, val unlocks: List<Long>)

/**
 * A pattern is a 2-hour window that, on the most recent complete days of today's type (up to 7), had
 * ≥ [MIN_UNLOCKS] unlocks on ≥ [MIN_DAYS_SEEN] of them and is one of your 3 busiest windows. Needs
 * as many days as the baseline does; below that it says so.
 */
object Patterns {
    const val WINDOW_HOURS = 2
    const val MIN_UNLOCKS = 5
    const val MIN_DAYS_SEEN = 4
    const val LOOKBACK_DAYS = 7
    const val TOP_WINDOWS = 3

    fun detect(days: List<DayDetail>, type: DayType, zone: ZoneId): PatternResult {
        val considered = days.filter { DayType.of(it.day) == type }.sortedByDescending { it.day }.take(LOOKBACK_DAYS)
        val need = Baseline.need(type)
        if (considered.size < need) return PatternResult.NotEnoughData(type, considered.size, need)
        val windows = (0 until 24 step WINDOW_HOURS).map { h ->
            val perDay = considered.map { d ->
                val start = d.day.atStartOfDay(zone)
                val a = start.plusHours(h.toLong()).toInstant().toEpochMilli()
                val b = start.plusHours((h + WINDOW_HOURS).toLong()).toInstant().toEpochMilli()
                d.unlocks.count { it in a until b } to d.sessions.count { it.start in a until b && it.durationMs < BehaviourMetrics.SHORT_SESSION_MS }
            }
            Triple(h, perDay, Baseline.median(perDay.map { it.first.toLong() }))
        }
        val busiest = windows.filter { it.third > 0 }.sortedByDescending { it.third }.take(TOP_WINDOWS).map { it.first }.toSet()
        val found = windows.filter { it.first in busiest }.mapNotNull { (h, perDay, _) ->
            val seen = perDay.filter { it.first >= MIN_UNLOCKS }
            if (seen.size < MIN_DAYS_SEEN) return@mapNotNull null
            CheckingPattern(h, h + WINDOW_HOURS, type, seen.size, considered.size,
                Baseline.median(seen.map { it.first.toLong() }).toInt(), Baseline.median(seen.map { it.second.toLong() }).toInt())
        }.sortedBy { it.startHour }
        return PatternResult.Found(found, considered.size)
    }
}

/** What an app is for, only when that is actually known. */
enum class AttentionCategory(val label: String) {
    COMMUNICATION("Communication"),
    SOCIAL("Social"),
    WORK("Work & productivity"),
    LEARNING("Learning"),
    ENTERTAINMENT("Entertainment"),
    NEWS("News & reading"),
    MONEY("Money"),
    SHOPPING("Shopping"),
    MAPS("Maps & travel"),
    PHOTOS("Photos"),
    OTHER("Other"),
    UNCATEGORISED("Not categorised");

    companion object { fun fromName(s: String?) = entries.firstOrNull { it.name == s } }
}

enum class CategorySource(val explanation: String) {
    YOU("You set this"),
    RIYO("From what Riyo has seen this app's notifications do"),
    APP("How the app describes itself"),
    NONE("Not known"),
}

/** Riyo's own evidence about an app, from its notifications (counts only). */
data class AppEvidence(val conversations: Int = 0, val money: Int = 0, val deliveries: Int = 0)

object AppCategories {
    /** Seen at least this many times before it counts as evidence. */
    const val MIN_EVIDENCE = 3

    // android.content.pm.ApplicationInfo.CATEGORY_* (by value, so this stays Android-free).
    private fun declared(category: Int?): AttentionCategory? = when (category) {
        0, 1, 2 -> AttentionCategory.ENTERTAINMENT      // game, audio, video
        3 -> AttentionCategory.PHOTOS                    // image
        4 -> AttentionCategory.SOCIAL
        5 -> AttentionCategory.NEWS
        6 -> AttentionCategory.MAPS
        7 -> AttentionCategory.WORK                      // productivity
        else -> null                                     // undefined, accessibility
    }

    /** You first; then what Riyo has seen; then what the app declares; otherwise it is not known. */
    fun resolve(userSet: AttentionCategory?, evidence: AppEvidence?, declaredCategory: Int?): Pair<AttentionCategory, CategorySource> {
        userSet?.let { return it to CategorySource.YOU }
        val e = evidence ?: AppEvidence()
        val seen = listOf(
            AttentionCategory.COMMUNICATION to e.conversations,
            AttentionCategory.MONEY to e.money,
            AttentionCategory.SHOPPING to e.deliveries,
        ).filter { it.second >= MIN_EVIDENCE }.maxByOrNull { it.second }?.first
        seen?.let { return it to CategorySource.RIYO }
        declared(declaredCategory)?.let { return it to CategorySource.APP }
        return AttentionCategory.UNCATEGORISED to CategorySource.NONE
    }
}
