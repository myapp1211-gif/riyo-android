package com.riyo.app.domain.profile

import java.time.Instant
import java.time.LocalDate
import java.time.Year
import java.time.ZoneId

/*
 * YOUR PROFILE (docs/PROFILE_SPEC.md; registration rules changed by the owner's public-release hardening decisions D-1 and
 * D-3, 2026-10-22). Nothing is required: a name and a date of birth are both OPTIONAL and kept only on this phone. There is
 * no email field at all. Without a date of birth there is no birthday reminder. Riyo never shows an age, and checks no age.
 */
data class UserProfile(val name: String, val birth: LocalDate?)

enum class ProfileField { NAME, BIRTH }

object ProfileRules {
    const val NAME_MAX = 60
    /** Sanity bound for a typed date of birth (never shown, never used as an age). There is no minimum age (D-3). */
    const val MAX_AGE = 120

    /** Plain hints, no error styling. Empty map = valid. Empty name and no date are both valid. */
    fun problems(name: String, birth: LocalDate?, today: LocalDate): Map<ProfileField, String> = buildMap {
        if (name.trim().length > NAME_MAX) put(ProfileField.NAME, "Up to $NAME_MAX characters")
        if (birth != null) when {
            !birth.isBefore(today) -> put(ProfileField.BIRTH, "Choose a date in the past")
            birth.isBefore(today.minusYears(MAX_AGE.toLong())) -> put(ProfileField.BIRTH, "Choose your real date of birth")
        }
    }

    fun clean(name: String, birth: LocalDate?) = UserProfile(name.trim(), birth)
}

/**
 * Your birthday, twice: the night before at 21:00 and on the day at 09:00 (owner, 2026-10-06), in the phone's time zone.
 * A 29 February birthday is marked on 28 February in other years.
 */
object BirthdayReminders {
    const val EVE_HOUR = 21
    const val DAY_HOUR = 9
    /** A reminder that fired late (phone off, Doze) still shows within this window, then is skipped. */
    const val LATE_MS = 6 * 3_600_000L

    enum class Kind { EVE, DAY }

    data class Reminder(val kind: Kind, val birthday: LocalDate, val at: Long) {
        val key: String get() = "own_birthday:${kind.name}:$birthday"
    }

    data class Words(val title: String, val publicTitle: String)

    fun birthdayIn(year: Int, birth: LocalDate): LocalDate =
        if (birth.monthValue == 2 && birth.dayOfMonth == 29 && !Year.isLeap(year.toLong())) LocalDate.of(year, 2, 28)
        else LocalDate.of(year, birth.monthValue, birth.dayOfMonth)

    private fun candidates(birth: LocalDate, now: Long, zone: ZoneId): List<Reminder> {
        val year = Instant.ofEpochMilli(now).atZone(zone).year
        return (year - 1..year + 1).flatMap { y ->
            val b = birthdayIn(y, birth)
            listOf(
                Reminder(Kind.EVE, b, b.minusDays(1).atTime(EVE_HOUR, 0).atZone(zone).toInstant().toEpochMilli()),
                Reminder(Kind.DAY, b, b.atTime(DAY_HOUR, 0).atZone(zone).toInstant().toEpochMilli()),
            )
        }
    }

    /** The next reminder not yet shown. */
    fun next(birth: LocalDate, now: Long, zone: ZoneId, shown: Set<String>): Reminder? =
        candidates(birth, now, zone).filter { it.key !in shown && it.at + LATE_MS > now }.minByOrNull { it.at }

    /** Reminders whose time has come (and not too late), not yet shown. */
    fun due(birth: LocalDate, now: Long, zone: ZoneId, shown: Set<String>): List<Reminder> =
        candidates(birth, now, zone).filter { it.key !in shown && it.at <= now && now - it.at < LATE_MS }

    /** Plain words; the lock screen never carries the name. Never an age. */
    fun words(kind: Kind, name: String): Words = when (kind) {
        Kind.EVE -> Words("Your birthday is tomorrow.", "A day to remember tomorrow")
        Kind.DAY -> Words(name.trim().let { if (it.isEmpty()) "Happy birthday." else "Happy birthday, $it." }, "A day to remember")
    }

    /**
     * The evening summary's line: remembered birthdays tomorrow (yours and the ones you asked Riyo to remember), as a
     * count only, never names. [others] are (month, day) pairs.
     */
    fun countTomorrow(own: LocalDate?, others: List<Pair<Int, Int>>, today: LocalDate): Int {
        val t = today.plusDays(1)
        fun isTomorrow(month: Int, day: Int): Boolean =
            runCatching { birthdayIn(t.year, LocalDate.of(2000, month, day)) == t }.getOrDefault(false)
        return others.count { (m, d) -> isTomorrow(m, d) } + (if (own != null && birthdayIn(t.year, own) == t) 1 else 0)
    }

    fun countLine(n: Int): String? = when (n) { 0 -> null; 1 -> "1 birthday tomorrow"; else -> "$n birthdays tomorrow" }
}
