package com.riyo.app.domain.engine

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/**
 * Contract v2.3 #51 (a) SUNDAY RESET: one opt-in notification a week, at the day and time you pick, inviting you to look at your
 * own open life admin. It opens Home, where "Coming up" already lists your dues and appointments for the next 7 days and your
 * deliveries in progress; nothing new is worked out for it. Silent, no content on the lock screen, switchable off. Nothing is
 * stored about it beyond your three settings: no streak, no count of weeks, nothing about whether you opened it.
 *
 * Words: approved by name by the owner on 5 Dec 2026.
 */
object SundayReset {
    /** Off until you turn it on; Sunday at 6 PM until you change it. */
    val DEFAULT_DAY: DayOfWeek = DayOfWeek.SUNDAY
    const val DEFAULT_MINUTE = 18 * 60

    const val TITLE = "Your Sunday Reset"
    const val TEXT = "A few quiet minutes for what's coming up this week."
    /** All the lock screen shows. */
    const val PUBLIC_TITLE = "Riyo"

    /** The next time strictly after [now], on [day] at [minuteOfDay] local time (a skipped local time moves forward with the clock). */
    fun nextAt(now: Long, zone: ZoneId, day: DayOfWeek, minuteOfDay: Int): Long {
        val m = minuteOfDay.coerceIn(0, 24 * 60 - 1)
        val time = LocalTime.of(m / 60, m % 60)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        var date = today.with(TemporalAdjusters.nextOrSame(day))
        while (true) {
            val at = date.atTime(time).atZone(zone).toInstant().toEpochMilli()
            if (at > now) return at
            date = date.plusWeeks(1)
        }
    }

    /** "Sunday at 6:00 PM", for the setting's own line. */
    fun whenLine(day: DayOfWeek, minuteOfDay: Int): String {
        val m = minuteOfDay.coerceIn(0, 24 * 60 - 1)
        val t = LocalTime.of(m / 60, m % 60).format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH))
        return day.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH) + " at " + t
    }
}
