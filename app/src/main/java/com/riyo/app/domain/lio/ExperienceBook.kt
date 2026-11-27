package com.riyo.app.domain.lio

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Signed Lio Stage 1A R7 (IN-1, IN-2): the Experience Book, a live view of your confirmed Moments by period. Pure rules: the
 * clock ("today") and the fallback time zone are always passed in, so everything here is tested without a phone.
 *
 * - Periods (EB-Q6): Monthly is calendar months. 3 months, 6 months and Yearly are calendar-aligned from January unless you
 *   choose another Start month; 9 months runs back to back from the 1st of the Start month (January until you choose one) in
 *   the stored anchor year (rule (C) of the signed nine-month amendment R2), or 2026 when none is stored. Boundaries are start
 *   inclusive, end exclusive (EB-Q6b); a period's key is "the concrete interval as ISO local dates" (R02).
 * - A Moment's day (EB-Q6a, EB-Q6e): its own stored UTC offset first; only a Moment saved without one uses the captured
 *   fallback zone. A stored Moment is never changed.
 * - Entries (EB-Q7): every confirmed Moment in the period, oldest first; a star never changes the order; nothing is ranked,
 *   counted or picked by Riyo. This file reads a Moment's time and uid only: never its words, labels or place (T13).
 */
enum class Cadence(val months: Int) {
    MONTHLY(1), THREE_MONTHS(3), SIX_MONTHS(6), NINE_MONTHS(9), YEARLY(12);

    /** OD-05 "Only when it matters": the Start month is offered for 3, 6, 9 months and Yearly only. */
    val usesStartMonth: Boolean get() = this != MONTHLY

    companion object {
        /** The stored name, or Monthly for anything else (the default). */
        fun of(stored: String?): Cadence = entries.firstOrNull { it.name == stored } ?: MONTHLY
    }
}

/** A concrete interval of local dates: [start] inclusive, [endExclusive] exclusive (EB-Q6b). */
data class BookPeriod(val start: LocalDate, val endExclusive: LocalDate) {
    init { require(endExclusive.isAfter(start)) { "an empty period" } }
    /** R02: "the concrete interval as ISO local dates, start inclusive, end exclusive". */
    val bookKey: String get() = "$start/$endExclusive"
    val lastDay: LocalDate get() = endExclusive.minusDays(1)
    operator fun contains(d: LocalDate): Boolean = !d.isBefore(start) && d.isBefore(endExclusive)
}

/** The marks Undo brings back with a forgotten Moment (DEL-Q1a): its star, its left-out marks (book keys) and its collections. */
data class MomentMarks(val starred: Boolean = false, val leftOut: Set<String> = emptySet(), val collections: Set<Long> = emptySet()) {
    companion object { val NONE = MomentMarks() }
}

object ExperienceBook {
    /** Signed nine-month amendment R2, section 6: with 9 months chosen and no year stored, 2026 is used and nothing is written. */
    const val DEFAULT_NINE_MONTH_ANCHOR_YEAR = 2026

    /** The stored anchor year, or 2026 when none is stored; a value that is not a plausible year counts as none (section 6). */
    fun anchorYearOrDefault(y: Int?): Int = y?.takeIf { it in 1900..2999 } ?: DEFAULT_NINE_MONTH_ANCHOR_YEAR

    /**
     * Rule (C), current or next (signed nine-month amendment R2, section 3): the year of [startMonth] that begins the first 9-month
     * period, worked out on [today]. The most recent 1st of the Start month on or before [today], if the 9-month period it begins
     * still holds [today] (it began 0 to 8 months earlier); otherwise the next one. So it is last year, this year or next year,
     * and the first period is never already over.
     */
    fun anchorYearFor(startMonth: Int, today: LocalDate): Int {
        val recent = if (startMonth <= today.monthValue) today.year else today.year - 1
        val monthsSince = (today.year - recent) * 12 + (today.monthValue - startMonth)
        return if (monthsSince <= 8) recent else recent + 1
    }

    /** The Start month the period maths uses: January unless you chose one; Monthly has none. */
    fun startMonth(cadence: Cadence, stored: Int?): Int = if (!cadence.usesStartMonth) 1 else stored?.takeIf { it in 1..12 } ?: 1

    /**
     * The pure rule of the signed nine-month amendment R2, section 4: the anchor year to keep after a period choice goes from
     * ([before], [beforeStart]) to ([after], [afterStart]), on [today]. Null means no year is kept (the period is not 9 months).
     * Choosing 9 months, or changing the Start month shown while on 9 months, gives the (C) year; anything else on 9 months
     * keeps [stored] as it is (nothing changed, so nothing is written).
     */
    fun anchorYearAfter(before: Cadence, beforeStart: Int?, after: Cadence, afterStart: Int?, stored: Int?, today: LocalDate): Int? = when {
        after != Cadence.NINE_MONTHS -> null
        before != Cadence.NINE_MONTHS -> anchorYearFor(startMonth(after, afterStart), today)
        startMonth(after, afterStart) != startMonth(before, beforeStart) -> anchorYearFor(startMonth(after, afterStart), today)
        else -> stored
    }

    /**
     * The period of [cadence] that holds [date]. Periods run back to back; a period starts in a month whose distance from
     * the Start month (counted on one continuous month line) is a whole number of periods. For 3, 6 and 12 months that is the
     * same every year; for 9 months the line is anchored at the Start month of the anchor year (the signed nine-month amendment
     * R2, rule (C)): [anchorYear], or 2026 when none is stored. Other cadences ignore [anchorYear].
     */
    fun periodOf(date: LocalDate, cadence: Cadence, storedStartMonth: Int?, anchorYear: Int?): BookPeriod {
        val n = cadence.months
        val index = date.year * 12L + (date.monthValue - 1)
        val month = (startMonth(cadence, storedStartMonth) - 1).toLong()
        val anchor = if (cadence == Cadence.NINE_MONTHS) anchorYearOrDefault(anchorYear) * 12L + month else month
        val first = index - Math.floorMod(index - anchor, n.toLong())
        val start = LocalDate.of(Math.floorDiv(first, 12L).toInt(), Math.floorMod(first, 12L).toInt() + 1, 1)
        return BookPeriod(start, start.plusMonths(n.toLong()))
    }

    /** The current period: the one that holds [today]. */
    fun current(today: LocalDate, cadence: Cadence, storedStartMonth: Int?, anchorYear: Int?): BookPeriod = periodOf(today, cadence, storedStartMonth, anchorYear)

    /** The last period that has finished by [today]: the one just before the current one. */
    fun lastFinished(today: LocalDate, cadence: Cadence, storedStartMonth: Int?, anchorYear: Int?): BookPeriod =
        periodOf(current(today, cadence, storedStartMonth, anchorYear).start.minusDays(1), cadence, storedStartMonth, anchorYear)

    /** A key read back; null if it is not a well-formed interval. */
    fun parseKey(key: String): BookPeriod? = runCatching {
        val (a, b) = key.split('/').also { require(it.size == 2) }
        BookPeriod(LocalDate.parse(a), LocalDate.parse(b))
    }.getOrNull()

    /** A chosen range ("Choose dates"): both days included, so the period ends the day after [last]. */
    fun chosen(first: LocalDate, last: LocalDate): BookPeriod =
        if (last.isBefore(first)) BookPeriod(last, first.plusDays(1)) else BookPeriod(first, last.plusDays(1))

    /** EB-Q6a / EB-Q6e: the Moment's own offset first, else the captured fallback zone. Reads [LioMemory.start] and its offset only. */
    fun localDateTime(m: LioMemory, fallback: ZoneId): java.time.LocalDateTime {
        val at = Instant.ofEpochMilli(m.start)
        return m.occurredOffsetMinutes?.let { at.atOffset(ZoneOffset.ofTotalSeconds(it * 60)).toLocalDateTime() } ?: at.atZone(fallback).toLocalDateTime()
    }
    fun localDate(m: LioMemory, fallback: ZoneId): LocalDate = localDateTime(m, fallback).toLocalDate()

    /** EB-Q7a/b: the period's Moments, oldest first (then by id); a star never changes the order. [starredOnly] filters, it does not sort. */
    fun entries(memories: List<LioMemory>, period: BookPeriod, fallback: ZoneId, starred: Set<String> = emptySet(), starredOnly: Boolean = false): List<LioMemory> =
        memories.filter { localDate(it, fallback) in period && (!starredOnly || it.uid in starred) }
            .sortedWith(compareBy<LioMemory> { it.start }.thenBy { it.id })

    /** EB-Q7d: fixed month headings, in order, for the months that hold an entry (an empty period shows nothing, EB-Q5d). No counts. */
    fun byMonth(entries: List<LioMemory>, fallback: ZoneId): List<Pair<YearMonth, List<LioMemory>>> =
        entries.groupBy { YearMonth.from(localDate(it, fallback)) }.toList().sortedBy { it.first }

    /** Left-out marks of books other than [current]'s: kept hidden, delete only (K-2, C-10). */
    fun dormant(marks: List<Pair<String, String>>, current: BookPeriod): List<Pair<String, String>> = marks.filter { it.first != current.bookKey }

    /**
     * Whether the finished-period line shows (W-N03, OD-07 as replaced by the owner's 27 Nov answer "Until the next one"): only
     * while "Show finished periods" is on, for the last finished period, until the next one finishes. Nothing is stored about
     * it. An empty period shows nothing (EB-Q5d), so a finished period with no entry left in it has no line either.
     */
    fun readyPeriod(on: Boolean, today: LocalDate, cadence: Cadence, storedStartMonth: Int?, anchorYear: Int?, memories: List<LioMemory>, leftOut: Set<String>, fallback: ZoneId): BookPeriod? {
        if (!on) return null
        val p = lastFinished(today, cadence, storedStartMonth, anchorYear)
        val inIt = entries(memories, p, fallback).filter { it.uid !in leftOut }
        return p.takeIf { inIt.isNotEmpty() }
    }

    // ---------------------------------------------------------------- formats (G3, approved with the designs; LINE1 for longer periods)

    private val dayMonth = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
    private val dayMonthYear = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
    private val monthYear = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
    private val monthOnly = DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)

    /** G3 "1 Sep – 30 Nov 2026"; across years, the owner's LINE1 form "1 Nov 2026 – 31 Jan 2027". The last day is shown (inclusive). */
    fun dates(p: BookPeriod): String =
        if (p.start.year == p.lastDay.year) "${p.start.format(dayMonth)} – ${p.lastDay.format(dayMonthYear)}"
        else "${p.start.format(dayMonthYear)} – ${p.lastDay.format(dayMonthYear)}"

    /** G3 month heading "September 2026". */
    fun monthHeading(m: YearMonth): String = m.format(monthYear)

    /** G3 Start month value "September". */
    fun monthName(month: Int): String = YearMonth.of(2000, month).format(monthOnly)

    /**
     * The <period> fill of W-N06 (OD-04 "The period's name"): one month is "October 2026" (G3); a longer period is joined with
     * "to" (the owner's LINE1): "September to November 2026", across years "November 2026 to January 2027".
     */
    fun periodName(p: BookPeriod): String {
        val a = YearMonth.from(p.start); val b = YearMonth.from(p.lastDay)
        return when {
            a == b -> a.format(monthYear)
            a.year == b.year -> "${a.format(monthOnly)} to ${b.format(monthYear)}"
            else -> "${a.format(monthYear)} to ${b.format(monthYear)}"
        }
    }

    /** G3 "City and offset": "Kolkata (GMT+5:30)"; a zero offset reads "GMT+0:00", a negative one "GMT−3:00". */
    fun zoneName(id: String, at: Instant): String {
        val zone = runCatching { ZoneId.of(id) }.getOrNull() ?: return id
        val city = id.substringAfterLast('/').replace('_', ' ')
        val s = zone.rules.getOffset(at).totalSeconds
        val sign = if (s < 0) "−" else "+"
        val abs = Math.abs(s)
        return "$city (GMT$sign${abs / 3600}:${"%02d".format((abs % 3600) / 60)})"
    }

    /** The phone's zone ids offered for the fallback zone (regions only), ordered by offset then name. */
    fun zoneChoices(at: Instant): List<String> = ZoneId.getAvailableZoneIds()
        .filter { '/' in it && !it.startsWith("Etc/") && !it.startsWith("SystemV/") && it.first().isUpperCase() }
        .sortedWith(compareBy<String> { ZoneId.of(it).rules.getOffset(at).totalSeconds }.thenBy { it })
}

/**
 * C-10 a (OD-08 "Yes, for that visit"): the chosen range and what you left out of it live only here, in memory, for this
 * visit. Nothing is ever written: no table, no settings key. A new screen starts with neither.
 */
class AdHocBook {
    var range: BookPeriod? = null
        private set
    var leftOut: Set<String> = emptySet()
        private set

    /** A new range starts with nothing left out: the marks of the last range are gone with it. */
    fun choose(p: BookPeriod?) { if (p != range) leftOut = emptySet(); range = p }
    fun leaveOut(uid: String) { if (range != null && uid.isNotBlank()) leftOut = leftOut + uid }
    fun bringBack(uid: String) { leftOut = leftOut - uid }
}
