package com.riyo.app.domain.behaviour

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

enum class DayType(val label: String, val plural: String) {
    WEEKDAY("weekday", "weekdays"), WEEKEND("weekend day", "weekend days");

    companion object {
        fun of(day: LocalDate): DayType = if (day.dayOfWeek == DayOfWeek.SATURDAY || day.dayOfWeek == DayOfWeek.SUNDAY) WEEKEND else WEEKDAY
    }
}

/** "Your usual" is only claimed once there is enough of *your own* complete data. */
sealed interface BaselineStatus {
    val type: DayType

    /** Not enough complete days of this type yet. */
    data class Forming(override val type: DayType, val have: Int, val need: Int) : BaselineStatus

    /** The median of [days] complete days of this type in the last [Baseline.WINDOW_DAYS] days. */
    data class Ready(override val type: DayType, val usualMs: Long, val days: Int) : BaselineStatus
}

/**
 * Today so far against your usual *by the same time of day*, never a half day against a whole
 * one. [diffMs] > 0 = above your usual.
 */
data class TodayVsUsual(val todayMs: Long, val usualByNowMs: Long, val days: Int, val type: DayType) {
    val diffMs: Long get() = todayMs - usualByNowMs
}

/**
 * Personal baselines: you against you (never other people), weekdays and weekend days separately,
 * from complete days only, as a median so one unusual day doesn't move it.
 */
object Baseline {
    const val WINDOW_DAYS = 28L
    const val NEED_WEEKDAYS = 5
    const val NEED_WEEKEND = 3

    fun need(type: DayType) = if (type == DayType.WEEKDAY) NEED_WEEKDAYS else NEED_WEEKEND

    fun median(values: List<Long>): Long {
        val s = values.sorted()
        if (s.isEmpty()) return 0
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }

    /** Complete days of [today]'s type, before today, within the window. */
    fun eligible(days: List<DayUsage>, today: LocalDate): List<DayUsage> {
        val type = DayType.of(today)
        return days.filter { it.complete && it.day < today && it.day >= today.minusDays(WINDOW_DAYS) && DayType.of(it.day) == type }
    }

    fun status(days: List<DayUsage>, today: LocalDate): BaselineStatus {
        val type = DayType.of(today)
        val usable = eligible(days, today)
        return if (usable.size < need(type)) BaselineStatus.Forming(type, usable.size, need(type))
        else BaselineStatus.Ready(type, median(usable.map { it.screenTimeMs }), usable.size)
    }

    /**
     * Compares today so far with the median of the same time of day on eligible days whose
     * sessions are still kept. Null when there aren't enough such days (then say "still forming").
     */
    fun todayVsUsual(
        days: List<DayUsage>,
        sessions: List<UsageSession>,
        today: LocalDate,
        now: Long,
        zone: ZoneId,
        todayMs: Long,
        sessionsKeptFrom: LocalDate,
    ): TodayVsUsual? {
        val type = DayType.of(today)
        val usable = eligible(days, today).filter { it.day >= sessionsKeptFrom }
        if (usable.size < need(type)) return null
        val offset = now - DailyAggregator.dayStart(today, zone)
        val byNow = usable.map { d -> DailyAggregator.usageUntil(sessions, d.day, zone, offset) }
        return TodayVsUsual(todayMs, median(byNow), usable.size, type)
    }
}

/** Srio's words: facts, never judgement. Every user-facing Behaviour string is built here or checked against [JUDGING]. */
object SrioText {
    /** Words Srio must never use about the user's behaviour. */
    val JUDGING = listOf(
        "waste", "wasted", "addict", "addicted", "addiction", "bad habit", "failed", "fail", "too much", "too long",
        "should", "guilty", "shame", "lazy", "distracted", "unproductive", "worse", "better than", "problem",
    )

    fun duration(ms: Long): String {
        val minutes = ms / 60_000
        return when {
            ms <= 0 -> "0m"
            minutes < 1 -> "under 1m"
            minutes < 60 -> "${minutes}m"
            else -> "${minutes / 60}h ${minutes % 60}m"
        }
    }

    /** "36m above your usual by this time" / "About the same as your usual by this time". Neutral either way. */
    fun comparison(c: TodayVsUsual): String {
        val diff = c.diffMs
        // Within 5 minutes or 10 %, it's "about the same": small differences aren't news.
        val threshold = maxOf(5 * 60_000L, c.usualByNowMs / 10)
        return when {
            kotlin.math.abs(diff) < threshold -> "About the same as your usual ${c.type.label} by this time"
            diff > 0 -> "${duration(diff)} above your usual ${c.type.label} by this time"
            else -> "${duration(-diff)} below your usual ${c.type.label} by this time"
        }
    }

    fun forming(f: BaselineStatus.Forming): String =
        "Your picture is still forming: ${f.have} of ${f.need} complete ${f.type.plural} so far. Riyo compares you only with you, once it has enough."

    fun sessions(n: Int): String = if (n == 1) "1 app session" else "$n app sessions"

    const val NOT_MEASURED_YET = "Phone checks, focus time and reclaimed time: not measured yet."
    const val UNAVAILABLE = "Usage data unavailable. Turn on Usage access to see how you use your phone."
}
