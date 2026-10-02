package com.riyo.app.domain.behaviour

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/*
 * HABITS AND ROUTINES (docs/RIYO_PERSONAL_INTELLIGENCE_ARCHITECTURE.md §4). From Android's usage records only:
 * which app, when, how long. Never content. One engine for every app (no app-specific intelligence):
 *
 *   DAILY    used on most measured days (≥ 70 %, and ≥ 5 days), usually around the same hour if one stands out
 *   WEEKLY   used on the same weekday around the same hour in at least 2 different weeks, and not daily
 *
 * A mirror, not a judge: "Most days, you open Clash around 10 PM", never "too much". Nothing is learned from apps
 * outside the privacy boundary, and anything you told Riyo to forget never comes back.
 */
enum class HabitKind { DAILY, WEEKLY }

data class Habit(
    /** Stable identity, used to forget it: "daily:pkg" or "weekly:pkg:FRIDAY:20". */
    val key: String,
    val packageName: String,
    val kind: HabitKind,
    /** Typical start hour (0–23), or null when it varies. */
    val hour: Int?,
    val weekday: DayOfWeek? = null,
    /** Evidence: days it happened, out of days measured. */
    val days: Int,
    val measuredDays: Int,
)

object Habits {
    /** A use, not a glance: at least a minute in the app. */
    const val MIN_USE_MS = 60_000L
    const val MIN_MEASURED_DAYS = 7
    private const val DAILY_SHARE = 0.7
    private const val MIN_DAILY_DAYS = 5
    /** "Around the same hour": within ±1 hour of the typical one, for at least 60 % of the days. */
    private const val HOUR_SPREAD = 1
    private const val HOUR_SHARE = 0.6

    fun find(
        sessions: List<UsageSession>, zone: ZoneId, today: LocalDate,
        label: (String) -> String = { it }, forgotten: Set<String> = emptySet(), exclude: Set<String> = emptySet(),
    ): List<Habit> {
        val uses = sessions.filter { it.durationMs >= MIN_USE_MS && it.packageName !in exclude }
            .map { Triple(it.packageName, Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate(), Instant.ofEpochMilli(it.start).atZone(zone).hour) }
            .filter { it.second.isBefore(today) }                                   // whole days only
        val measured = uses.map { it.second }.distinct().size
        if (measured < MIN_MEASURED_DAYS) return emptyList()                       // not enough evidence yet
        val out = ArrayList<Habit>()
        uses.groupBy { it.first }.forEach { (pkg, list) ->
            if (!LearningBoundary.appAllowed(pkg, label(pkg))) return@forEach
            // The first use each day says when the habit starts.
            val firstByDay = list.groupBy { it.second }.mapValues { (_, l) -> l.minOf { it.third } }
            val days = firstByDay.size
            if (days >= MIN_DAILY_DAYS && days >= measured * DAILY_SHARE) {
                val h = typicalHour(firstByDay.values.toList())
                Habit("daily:$pkg", pkg, HabitKind.DAILY, h, null, days, measured).takeIf { !forgottenKey(it.key, forgotten) }?.let { out += it }
                return@forEach
            }
            // Weekly: the same weekday and hour in at least two different weeks, and not most days.
            firstByDay.entries.groupBy { it.key.dayOfWeek }.forEach { (dow, entries) ->
                val weeks = entries.map { it.key.toEpochDay() / 7 }.distinct().size
                if (weeks < 2 || days > measured / 2) return@forEach
                val h = typicalHour(entries.map { it.value }) ?: return@forEach
                val key = "weekly:$pkg:${dow.name}:$h"
                if (!forgottenKey(key, forgotten)) out += Habit(key, pkg, HabitKind.WEEKLY, h, dow, entries.size, measured)
            }
        }
        return out.sortedWith(compareBy<Habit> { it.kind }.thenByDescending { it.days })
    }

    /** Forgotten keys are stored as salted hashes (Contract v4 Decision 5); a plain key is accepted too. */
    private fun forgottenKey(key: String, forgotten: Set<String>) = key in forgotten || com.riyo.app.data.local.IdHash.of(key) in forgotten

    private fun typicalHour(hours: List<Int>): Int? {
        if (hours.isEmpty()) return null
        // The hour whose ±1 window holds the most days; on a tie, the hour itself happened most.
        val best = (0..23).maxWith(compareBy<Int>({ h -> hours.count { kotlin.math.abs(it - h) <= HOUR_SPREAD } }, { h -> hours.count { it == h } }))
        return best.takeIf { b -> hours.count { kotlin.math.abs(it - b) <= HOUR_SPREAD } >= hours.size * HOUR_SHARE }
    }

    /** In Riyo's voice: what it noticed, never a verdict. */
    fun line(h: Habit, appName: String): String {
        val at = h.hour?.let { " around ${hourLabel(it)}" }.orEmpty()
        return when (h.kind) {
            HabitKind.DAILY -> "Most days, you open $appName$at"
            HabitKind.WEEKLY -> "On ${h.weekday!!.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}s, you often open $appName$at"
        }
    }

    fun evidence(h: Habit): String = when (h.kind) {
        HabitKind.DAILY -> "${h.days} of the last ${h.measuredDays} days Riyo measured"
        HabitKind.WEEKLY -> "${h.days} ${h.weekday!!.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}s in the last ${h.measuredDays} days measured"
    }

    fun hourLabel(h: Int): String = when {
        h == 0 -> "midnight"
        h == 12 -> "noon"
        h < 12 -> "$h AM"
        else -> "${h - 12} PM"
    }
}
