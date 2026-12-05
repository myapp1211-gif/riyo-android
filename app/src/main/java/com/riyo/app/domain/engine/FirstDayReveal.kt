package com.riyo.app.domain.engine

import com.riyo.app.domain.model.RiyoNotification
import java.time.Instant
import java.time.ZoneId

/**
 * The first-day reveal (ideas plan, pick 15; Master Contract v2.3 #54: no new source, permission, retention or inference):
 * on the user's first evening with Riyo, one card on Home says how many notifications Riyo saw that day and how many of them
 * needed the user. Pure: the install time, the clock, the zone and what Riyo stored go in; the same card comes out.
 *
 * Rules:
 * - Evening only: from [EVENING_HOUR] local, on the day Riyo was installed or the day after, and only once at least
 *   [MIN_HOURS] hours have passed since install (an install at 10 PM waits for the next evening).
 * - Real notifications only: sample data never counts. Only what was posted today, after install.
 * - Nothing seen, nothing said: with no real notification today there is no card.
 * - Honest about coverage (V4 Decision 9; silence is never evidence): when Riyo is not observing right now, the card says it
 *   may not have seen the whole day instead of presenting the count as complete.
 * - Once: the card's [KEY] goes into the same "Not now" list as the other Home moments when the user closes it.
 *
 * DRAFT wording, not yet approved by name: it awaits the owner's approval by name.
 */
object FirstDayReveal {
    const val KEY = "reveal:first-day"
    const val EVENING_HOUR = 18
    const val MIN_HOURS = 6L
    const val TITLE = "Your first day with Riyo"
    const val CLOSE = "Got it"

    data class Card(val title: String, val line: String, val seen: Int, val neededYou: Int, val partial: Boolean)

    fun of(all: List<RiyoNotification>, installedAt: Long, now: Long, zone: ZoneId, observing: Boolean, dismissed: Set<String>): Card? {
        if (KEY in dismissed || installedAt <= 0L || now < installedAt) return null
        if (now - installedAt < MIN_HOURS * 3_600_000L) return null
        val local = Instant.ofEpochMilli(now).atZone(zone)
        val installDay = Instant.ofEpochMilli(installedAt).atZone(zone).toLocalDate()
        val today = local.toLocalDate()
        if (today != installDay && today != installDay.plusDays(1)) return null
        if (local.hour < EVENING_HOUR) return null
        val from = maxOf(today.atStartOfDay(zone).toInstant().toEpochMilli(), installedAt)
        val todays = all.filter { !it.isDemo && it.postedAt in from..now }
        if (todays.isEmpty()) return null
        val needed = todays.count { it.needsAttention }
        return Card(TITLE, line(todays.size, needed, partial = !observing), todays.size, needed, partial = !observing)
    }

    /** The same card with Home's live coverage applied: when Riyo isn't observing now, the line says the day may be incomplete. */
    fun withCoverage(card: Card, observing: Boolean): Card =
        if (card.partial == !observing) card else card.copy(line = line(card.seen, card.neededYou, !observing), partial = !observing)

    fun line(seen: Int, needed: Int, partial: Boolean): String {
        val saw = "Riyo saw $seen notification${if (seen == 1) "" else "s"} today"
        val need = when (needed) {
            0 -> "None of them needed you right away."
            1 -> "1 of them needed you."
            else -> "$needed of them needed you."
        }
        return if (partial) "$saw, but it may not have seen the whole day. $need" else "$saw. $need"
    }
}
