package com.riyo.app.domain.engine

import com.riyo.app.domain.behaviour.Habit
import com.riyo.app.domain.behaviour.HabitKind
import com.riyo.app.domain.behaviour.Habits
import com.riyo.app.domain.model.RiyoNotification
import java.time.Instant
import java.time.ZoneId

/*
 * HOME GLIMPSES — Home's quiet edge: one look into each world, built only from real data, never a score.
 *
 *   SIGNAL      what entered today, and how much of it Riyo surfaced          → Spio · Your signal
 *   RHYTHM      time on the phone today, and unlocks (only when measured)       → Srio
 *   LIFE        today's life state (only when Trio has one)                    → Trio
 *   YOUR WORLD  how many areas were active today, and the busiest               → Spio
 *
 * Plus at most ONE observation, a mirror: a habit that fits this moment ("On Fridays, you often open Swiggy
 * around 8 PM"), else nothing. A glimpse with no data is left out, never shown as zero.
 */
enum class GlimpseKind(val label: String) { SIGNAL("Signal"), RHYTHM("Rhythm"), LIFE("Life today"), WORLD("Your world") }

data class Glimpse(val kind: GlimpseKind, val value: String, val line: String)

data class HomeGlimpsesView(val glimpses: List<Glimpse>, val observation: String?)

object HomeGlimpses {
    private const val DAY = 86_400_000L

    fun of(
        items: List<RiyoNotification>, now: Long, zone: ZoneId,
        spaceOf: (RiyoNotification) -> String,
        screenTimeMs: Long? = null, unlocks: Int? = null,
        lifeMood: String? = null,
        habits: List<Pair<Habit, String>> = emptyList(),
    ): HomeGlimpsesView {
        val out = ArrayList<Glimpse>()
        // The same window as Spio and Your signal (the last 24 hours), so the numbers agree everywhere.
        val signal = NotificationSignal.of(items, now - DAY, now, spaceOf)
        if (signal.received > 0) out += Glimpse(GlimpseKind.SIGNAL, NotificationSignal.compact(signal.received),
            "notifications · ${signal.surfaced} surfaced")
        if (screenTimeMs != null && screenTimeMs > 0) out += Glimpse(GlimpseKind.RHYTHM, duration(screenTimeMs),
            "on your phone" + (unlocks?.takeIf { it > 0 }?.let { " · $it unlocks" } ?: ""))
        lifeMood?.let { out += Glimpse(GlimpseKind.LIFE, it, "how today is shaping") }
        if (signal.bySpace.isNotEmpty()) out += Glimpse(GlimpseKind.WORLD, "${signal.bySpace.size} ${if (signal.bySpace.size == 1) "area" else "areas"}",
            "busiest: ${signal.bySpace.first().first}")
        return HomeGlimpsesView(out, observation(habits, now, zone))
    }

    /** A habit that fits this moment: today's weekday (weekly), within the next 3 hours or the last hour of its usual time. */
    fun observation(habits: List<Pair<Habit, String>>, now: Long, zone: ZoneId): String? {
        val t = Instant.ofEpochMilli(now).atZone(zone)
        fun near(h: Int?) = h != null && (h - t.hour) in -1..3
        val weekly = habits.firstOrNull { (h, _) -> h.kind == HabitKind.WEEKLY && h.weekday == t.dayOfWeek && near(h.hour) }
        val daily = habits.firstOrNull { (h, _) -> h.kind == HabitKind.DAILY && near(h.hour) }
        return (weekly ?: daily)?.let { (h, name) -> Habits.line(h, name) + "." }
    }

    fun duration(ms: Long): String {
        val m = ms / 60_000L
        return if (m < 60) "${m}m" else "${m / 60}h ${m % 60}m"
    }
}
