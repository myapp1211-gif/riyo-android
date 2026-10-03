package com.riyo.app.domain.engine

import com.riyo.app.domain.behaviour.Habit
import com.riyo.app.domain.behaviour.HabitKind
import com.riyo.app.domain.behaviour.Habits
import com.riyo.app.domain.model.RiyoNotification
import java.time.Instant
import java.time.ZoneId

/*
 * HOME GLIMPSES — Home's quiet edge: one look into each of Riyo's worlds, built only from real data, never a score.
 *
 *   SPIO   your digital world today: what entered, how much Riyo surfaced, from how many areas
 *   SRIO   your attention: time on the phone today and unlocks (only when measured)
 *   LIO    your real life: a moment waiting for your yes, or the moments remembered this week
 *   TRIO   your life today: today's life state (only when Trio has one), always with its confidence (it is inferred)
 *
 * Plus at most ONE observation, a mirror: a habit that fits this moment ("On Fridays, you often open Swiggy
 * around 8 PM"), else nothing. A world with no data is left out, never shown as zero.
 */
enum class GlimpseKind(val label: String) { SPIO("Spio"), SRIO("Srio"), LIO("Lio"), TRIO("Trio") }

/** [value] and [short] are for the compact life signal on Home; [line] is the full sentence (screen readers, details). */
data class Glimpse(val kind: GlimpseKind, val value: String, val line: String, val short: String = line)

data class HomeGlimpsesView(
    val glimpses: List<Glimpse>,
    val observation: String?,
    /** The habits behind the observation (for Home LATER's "Riyo noticed" routines); never shown on their own here. */
    val habits: List<Pair<Habit, String>> = emptyList(),
)

object HomeGlimpses {
    private const val DAY = 86_400_000L

    fun of(
        items: List<RiyoNotification>, now: Long, zone: ZoneId,
        spaceOf: (RiyoNotification) -> String,
        screenTimeMs: Long? = null, unlocks: Int? = null,
        lioToConfirm: Int = 0, lioThisWeek: Int = 0,
        /** Today's Trio state and its confidence label ("Medium confidence"); INFERRED, so the confidence is always shown. */
        lifeMood: Pair<String, String>? = null,
        habits: List<Pair<Habit, String>> = emptyList(),
    ): HomeGlimpsesView {
        val out = ArrayList<Glimpse>()
        // The same window as Spio and Your signal (the last 24 hours), so the numbers agree everywhere.
        val signal = NotificationSignal.of(items, now - DAY, now, spaceOf)
        if (signal.received > 0) {
            val areas = signal.bySpace.size
            // On Home the notification count is in the signal line already: the strip shows where it came from.
            out += Glimpse(GlimpseKind.SPIO, NotificationSignal.compact(signal.received),
                "notifications · ${signal.surfaced} surfaced · $areas ${if (areas == 1) "area" else "areas"}", short = "$areas ${if (areas == 1) "area" else "areas"} active")
        }
        if (screenTimeMs != null && screenTimeMs > 0) out += Glimpse(GlimpseKind.SRIO, duration(screenTimeMs),
            "on your phone" + (unlocks?.takeIf { it > 0 }?.let { " · $it unlocks" } ?: ""), short = unlocks?.takeIf { it > 0 }?.let { "$it checks" } ?: "on your phone")
        when {
            lioToConfirm > 0 -> out += Glimpse(GlimpseKind.LIO, "$lioToConfirm", if (lioToConfirm == 1) "moment waiting for your yes" else "moments waiting for your yes", short = "to confirm")
            lioThisWeek > 0 -> out += Glimpse(GlimpseKind.LIO, "$lioThisWeek", if (lioThisWeek == 1) "moment remembered this week" else "moments remembered this week", short = if (lioThisWeek == 1) "moment this week" else "moments this week")
        }
        lifeMood?.let { (mood, confidence) -> out += Glimpse(GlimpseKind.TRIO, mood, "how today is shaping · Inferred · $confidence", short = confidence.lowercase()) }
        return HomeGlimpsesView(out, observation(habits, now, zone), habits)
    }

    /** A habit that fits this moment: today's weekday (weekly), within the next 3 hours or the last hour of its usual time. */
    fun observation(habits: List<Pair<Habit, String>>, now: Long, zone: ZoneId): String? {
        val t = Instant.ofEpochMilli(now).atZone(zone)
        fun near(h: Int?) = h != null && (h - t.hour) in -1..3
        val weekly = habits.firstOrNull { (h, _) -> h.kind == HabitKind.WEEKLY && h.weekday == t.dayOfWeek && near(h.hour) }
        val daily = habits.firstOrNull { (h, _) -> h.kind == HabitKind.DAILY && near(h.hour) }
        // Invariant 8 #4: the strength behind "often" / "most days", from the habit's own evidence.
        return (weekly ?: daily)?.let { (h, name) -> Habits.line(h, name) + " (seen on ${Habits.evidence(h)})." }
    }

    fun duration(ms: Long): String {
        val m = ms / 60_000L
        return if (m < 60) "${m}m" else "${m / 60}h ${m % 60}m"
    }
}
