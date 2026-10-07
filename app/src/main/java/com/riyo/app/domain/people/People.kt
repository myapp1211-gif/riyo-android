package com.riyo.app.domain.people

import java.time.LocalDate
import java.time.MonthDay
import java.time.Year
import java.time.temporal.ChronoUnit

/**
 * Life 4A: the people in the user's life and the moments that matter to them. Pure Kotlin.
 *
 * Every memory carries its provenance (source, confidence, when it was confirmed). Nothing here is
 * inferred silently: a person or a moment exists only because the user said so or tapped Remember.
 */

/** Where a memory came from. */
enum class MemorySource { USER, CONTACTS, SEEN }

/** How sure Riyo is. USER = the user said it; MEDIUM = from a source the user then confirmed. */
enum class MemoryConfidence { HIGH, MEDIUM }

/** Which orbit a relationship sits on. A circle of life, never a ranking. */
enum class Circle(val label: String) { FAMILY("Family"), FRIENDS("Friends"), WORK("Work"), OTHERS("Others") }

enum class Relationship(val label: String, val circle: Circle) {
    PARTNER("Partner", Circle.FAMILY),
    FAMILY("Family", Circle.FAMILY),
    CLOSE_FRIEND("Close friend", Circle.FRIENDS),
    FRIEND("Friend", Circle.FRIENDS),
    COLLEAGUE("Colleague", Circle.WORK),
    MANAGER("Manager", Circle.WORK),
    MENTOR("Mentor", Circle.WORK),
    ACQUAINTANCE("Acquaintance", Circle.OTHERS),
    NEIGHBOUR("Neighbour", Circle.OTHERS),
    SERVICE("Service", Circle.OTHERS),
    OTHER("Someone else", Circle.OTHERS);

    companion object {
        /** The chips offered in "Who is X to you?" (one tap each). */
        val choices = listOf(FAMILY, PARTNER, CLOSE_FRIEND, FRIEND, COLLEAGUE, MANAGER, MENTOR, NEIGHBOUR, OTHER)
    }
}

/** NORMAL: Home may show the name. DISCREET: Home shows only the relationship ("Family · Birthday"). */
enum class PersonPrivacy { NORMAL, DISCREET }

data class Person(
    val id: Long = 0,
    val name: String,
    val relationship: Relationship,
    val label: String? = null,
    val important: Boolean = false,
    val note: String? = null,
    val source: MemorySource = MemorySource.USER,
    val confidence: MemoryConfidence = MemoryConfidence.HIGH,
    val privacy: PersonPrivacy = PersonPrivacy.NORMAL,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    /** Core People Directory (Gate 3): the portable Person ID RIO keys relationship context by. Blank until stored. */
    val uid: String = "",
    /** Core visibility: hidden people leave the People list and pickers; their remembered dates stay your own reminders. */
    val hidden: Boolean = false,
) {
    val initial: String get() = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "•"
    /** How this person may appear on a shoulder-visible surface. */
    val homeName: String get() = if (privacy == PersonPrivacy.DISCREET) (label ?: relationship.label) else name
}

enum class MomentKind(val label: String, val counts: Boolean) {
    BIRTHDAY("Birthday", false),
    ANNIVERSARY("Anniversary", true),
    WORK_ANNIVERSARY("Work anniversary", true),
    GRADUATION("Graduation", false),
    HOUSEWARMING("Housewarming", false),
    MILESTONE("Milestone", false),
    REMEMBRANCE("Remembrance", false),
    OCCASION("Occasion", false),
    CUSTOM("Moment", false),
}

data class LifeMoment(
    val id: Long = 0,
    val personId: Long? = null,
    val kind: MomentKind,
    val title: String? = null,
    val month: Int,
    val day: Int,
    /** Only when actually known. Durations ("12 years") are shown only then. */
    val year: Int? = null,
    val recurring: Boolean = true,
    val source: MemorySource = MemorySource.USER,
    val confidence: MemoryConfidence = MemoryConfidence.HIGH,
    val confirmedAt: Long = 0,
    val remind: Boolean = true,
    /** The occurrence (ISO date) the user already acted on: it leaves Home until the next one. */
    val handledFor: String? = null,
    val snoozedUntil: Long? = null,
    val expiresAt: Long? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    /** M1 identity of this remembered date (Lio); Rituals may reference it (never copy it). Blank until stored. */
    val uid: String = "",
) {
    fun name(person: Person?): String = when {
        kind == MomentKind.CUSTOM || kind == MomentKind.OCCASION -> title ?: kind.label
        person != null -> "${person.name}'s ${kind.label.lowercase()}"
        else -> title ?: kind.label
    }
}

/** Dates that recur, done carefully: leap days, one-offs, and the user's own calendar day. */
object MomentCalendar {
    /**
     * The date this moment next falls on, today included; null when a one-off has passed.
     * A 29 February moment falls on 28 February in years without one (it is still remembered).
     */
    fun next(m: LifeMoment, today: LocalDate): LocalDate? {
        if (!valid(m.month, m.day)) return null
        if (!m.recurring) {
            val y = m.year ?: return null
            val d = dateIn(y, m.month, m.day)
            return d.takeIf { !it.isBefore(today) }
        }
        val thisYear = dateIn(today.year, m.month, m.day)
        return if (!thisYear.isBefore(today)) thisYear else dateIn(today.year + 1, m.month, m.day)
    }

    fun daysUntil(m: LifeMoment, today: LocalDate): Long? = next(m, today)?.let { ChronoUnit.DAYS.between(today, it) }

    /** "12 years" on an anniversary: only when the year is known and the kind counts years. */
    fun yearsOn(m: LifeMoment, on: LocalDate): Int? {
        val y = m.year ?: return null
        if (!m.recurring) return null
        val n = on.year - y
        return n.takeIf { it > 0 }
    }

    /** Age on a birthday, for the person's own sheet only (never Home). */
    fun ageOn(m: LifeMoment, on: LocalDate): Int? =
        if (m.kind == MomentKind.BIRTHDAY) m.year?.let { on.year - it }?.takeIf { it in 1..129 } else null

    fun valid(month: Int, day: Int): Boolean = month in 1..12 && day in 1..MonthDay.of(month, 1).month.maxLength()

    private fun dateIn(year: Int, month: Int, day: Int): LocalDate =
        if (month == 2 && day == 29 && !Year.isLeap(year.toLong())) LocalDate.of(year, 2, 28) else LocalDate.of(year, month, day)
}

/** Riyo Core People Directory (RIO contract v2.0 #40, Gate 3): deleting a person. */
object PersonDeletion {
    /** Sealed at once; the cleanup finishes this long after (retention, not recovery: there is no undo). */
    const val PURGE_DAYS = 7L
    const val PURGE_MS = PURGE_DAYS * 24 * 60 * 60 * 1000
    /** Purge attempts per person per process start; after that the person stays sealed and Settings offers Retry. */
    const val MAX_ATTEMPTS_PER_START = 5
}

/** What the People Directory lists: alphabetical by name only (never activity, recency, Season or anything else). */
object PeopleList {
    fun visible(people: List<Person>): List<Person> = people.filter { !it.hidden }.sortedBy { it.name.lowercase() }
    fun hidden(people: List<Person>): List<Person> = people.filter { it.hidden }.sortedBy { it.name.lowercase() }
}
