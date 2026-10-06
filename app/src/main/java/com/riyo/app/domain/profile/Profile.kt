package com.riyo.app.domain.profile

import java.time.Instant
import java.time.LocalDate
import java.time.Year
import java.time.ZoneId

/*
 * YOUR PROFILE (contract v1.9, docs/PROFILE_SPEC.md). Name, full date of birth and email, required to register, kept only
 * on this phone. Email is never verified, used or sent. Riyo never shows an age.
 */
data class UserProfile(val name: String, val birth: LocalDate, val email: String)

enum class ProfileField { NAME, BIRTH, EMAIL }

object ProfileRules {
    const val NAME_MAX = 60
    const val EMAIL_MAX = 254
    /** Sanity bounds for a real date of birth (never shown, never used as an age). */
    const val MIN_AGE = 13
    const val MAX_AGE = 120
    private val EMAIL = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@.]{2,}$")

    /** Plain hints, no error styling. Empty map = valid. */
    fun problems(name: String, birth: LocalDate?, email: String, today: LocalDate): Map<ProfileField, String> = buildMap {
        val n = name.trim()
        if (n.isEmpty()) put(ProfileField.NAME, "Enter your name")
        else if (n.length > NAME_MAX) put(ProfileField.NAME, "Up to $NAME_MAX characters")
        when {
            birth == null -> put(ProfileField.BIRTH, "Choose your date of birth")
            !birth.isBefore(today) -> put(ProfileField.BIRTH, "Choose a date in the past")
            birth.isAfter(today.minusYears(MIN_AGE.toLong())) || birth.isBefore(today.minusYears(MAX_AGE.toLong())) ->
                put(ProfileField.BIRTH, "Choose your real date of birth")
        }
        val e = email.trim()
        if (e.isEmpty()) put(ProfileField.EMAIL, "Enter your email address")
        else if (e.length > EMAIL_MAX || !EMAIL.matches(e)) put(ProfileField.EMAIL, "Enter a real email address")
    }

    fun clean(name: String, birth: LocalDate, email: String) = UserProfile(name.trim(), birth, email.trim())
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
        Kind.DAY -> Words("Happy birthday, ${name.trim()}.", "A day to remember")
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
