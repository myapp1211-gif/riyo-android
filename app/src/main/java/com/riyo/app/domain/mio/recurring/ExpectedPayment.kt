package com.riyo.app.domain.mio.recurring

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * A22-15: the expected day is a PREDICTION from the owner's kept payments, worded "Expected around {day}". Nothing is invented: with
 * an UNKNOWN interval there is no expected day. MONTHLY is anchored on the most common kept day of month (see [anchorDay]) and clamped to the
 * month's length (31 Jan -> 28/29 Feb -> 31 Mar); weekly and fortnightly add 7 or 14 days; quarterly and annual add 3 or 12 months.
 * No holiday or weekend calendar is used or invented: a bank holiday can move a debit, which is why the grace days exist.
 *
 * MB-2 (plan R5, E-6 and E-8; the owner's MR-1 and MR-2 answers of 28 Nov 2026):
 *  - MR-2: a 31st-billed series stays on the 31st (the anchor rule below is unchanged; draft amendment R3C-MR2 states it).
 *  - E-8: a MONTHLY payment belongs to the anchored cycle whose window contains it ([cycleDayOf]), so an early or late payment that
 *    crosses a month boundary no longer moves the next expected day by a month. Quarterly and annual are not changed (Q-3 a).
 *  - E-6, Q-1 (c): the open cycle moves by time. When a cycle's window closes with no cycle payment, the next anchored cycle opens
 *    ([openCycle]); only the open cycle's window attaches. Under Q-11 (a) the status reads the latest cycle whose grace has
 *    passed unseen ([statusCycle]), so a missed cycle never goes quiet when the next one opens (A22-17 (c)).
 * Nothing here is stored: every day is derived from the kept payments and the day passed in.
 */
/** An inclusive range of local days. (LocalDate is not Comparable<LocalDate>, so Kotlin's `..` does not apply.) */
data class DayWindow(val start: LocalDate, val end: LocalDate) {
    operator fun contains(d: LocalDate): Boolean = !d.isBefore(start) && !d.isAfter(end)
}

object ExpectedPayment {
    private fun advance(from: LocalDate, interval: RecurringInterval, anchorDay: Int, steps: Long = 1): LocalDate? = when (interval) {
        RecurringInterval.WEEKLY -> from.plusDays(7 * steps)
        RecurringInterval.FORTNIGHTLY -> from.plusDays(14 * steps)
        RecurringInterval.MONTHLY -> from.plusMonths(steps).let { it.withDayOfMonth(minOf(anchorDay, it.lengthOfMonth())) }
        RecurringInterval.QUARTERLY -> from.plusMonths(3 * steps).let { it.withDayOfMonth(minOf(anchorDay, it.lengthOfMonth())) }
        RecurringInterval.ANNUAL -> from.plusYears(steps).let { it.withDayOfMonth(minOf(anchorDay, it.lengthOfMonth())) }
        RecurringInterval.UNKNOWN -> null
    }

    /** The day after [from] one interval later (clamped, anchored on [anchorDay]), or null for an unknown interval. */
    fun after(from: LocalDate, interval: RecurringInterval, anchorDay: Int): LocalDate? = advance(from, interval, anchorDay)

    /**
     * The day of month a monthly series keeps (no extra field): the MOST COMMON day among the kept cycle payments, ties broken by
     * the LARGEST. A payment on the last day of a short month is a clamped one and also votes for every larger day (a 31st-billed
     * record paying on 28 Feb still votes for 31), so a series billed on the 31st stays on 31; a single late payment (23, 23, 23, 29)
     * never moves the anchor.
     */
    fun anchorDay(days: List<LocalDate>): Int? {
        if (days.isEmpty()) return null
        fun votes(a: Int) = days.count { it.dayOfMonth == a || (it.dayOfMonth == it.lengthOfMonth() && a > it.dayOfMonth) }
        return (1..31).maxWithOrNull(compareBy<Int>({ votes(it) }, { it }))!!.takeIf { votes(it) > 0 }
    }

    /** The anchor day of a record's kept cycle payments ([anchorDay]), or null with none. */
    private fun anchorOf(r: RecurringRecord): Int? = anchorDay(r.payments.filter { it.role == PaymentRole.CYCLE }.map { it.day })

    /** How far the cycle steps may go: the same bound the "Yes, still subscribed" reset has always used. */
    private const val MAX_CYCLE_STEPS = 500L

    /**
     * E-8: the cycle day a payment belongs to. MONTHLY: of the anchored days (clamped) in the payment's month and its two
     * neighbours, the one whose window contains the payment day (unique: monthly windows are disjoint), else the nearest one.
     * Every other interval: the payment's own day, as before (weekly and fortnightly add 7 or 14 days to it; quarterly and annual
     * are the later-builds item of Q-3 a, pinned as a known fault).
     */
    fun cycleDayOf(payDay: LocalDate, interval: RecurringInterval, anchorDay: Int, config: RecurringConfig): LocalDate {
        if (interval != RecurringInterval.MONTHLY) return payDay
        val candidates = (-1L..1L).map { k -> payDay.plusMonths(k).let { it.withDayOfMonth(minOf(anchorDay, it.lengthOfMonth())) } }
        return candidates.firstOrNull { payDay in window(it, interval, config) }
            ?: candidates.minWith(compareBy<LocalDate>({ kotlin.math.abs(daysBetween(it, payDay)) }, { it.toEpochDay() }))
    }

    /**
     * The expected day of the cycle after the last kept cycle payment, or null when it cannot be told. It advances from that
     * payment's cycle day ([cycleDayOf]), not from the payment's own day.
     */
    fun nextExpected(r: RecurringRecord, config: RecurringConfig = RecurringConfig.INITIAL): LocalDate? {
        val last = r.lastCyclePayment ?: return null
        val anchor = anchorOf(r) ?: return null
        val from = cycleDayOf(last.day, r.interval, anchor, config)
        var expected = advance(from, r.interval, anchor) ?: return null
        // "Yes, still subscribed" after a missed cycle resets monitoring: the next cycle opens one interval later, no payment is invented.
        if (r.lifecycle == RecurringLifecycle.USER_CONFIRMED_ACTIVE && r.lifecycleDay.isAfter(last.day)) {
            var k = 1L
            while (!expected.isAfter(r.lifecycleDay) && k < MAX_CYCLE_STEPS) { k++; expected = advance(from, r.interval, anchor, k) ?: return null }
        }
        return expected
    }

    /**
     * E-6, Q-1 (c): the cycle open on [onDay]. It starts at [nextExpected]; while that cycle's window ended before [onDay] (so it
     * closed with no cycle payment: one would have been the last), the next anchored cycle opens, stepping on the record's own
     * anchor as the reset loop above does. No look-ahead and no bound of three: one record's windows never overlap, so the open
     * cycle is the one cycle whose window can contain a payment on [onDay]. Null with no expected day.
     */
    fun openCycle(r: RecurringRecord, onDay: LocalDate, config: RecurringConfig): LocalDate? {
        val first = nextExpected(r, config) ?: return null
        val anchor = anchorOf(r) ?: return null
        var e = first
        var k = 0L
        while (window(e, r.interval, config).end.isBefore(onDay) && k < MAX_CYCLE_STEPS) { k++; e = advance(first, r.interval, anchor, k) ?: return null }
        return e
    }

    /**
     * E-6, Q-11 (a): the cycle the status describes on [today]. Of the cycles from [nextExpected] up to [openCycle], the latest
     * whose grace end (expected + [RecurringConfig.graceDays]) is before [today]; with none, [nextExpected]. So a cycle that passed
     * its grace unseen keeps its past-grace status until a payment attaches or the owner answers, even after the next cycle opens.
     * Matching never reads it. Null with no expected day.
     */
    fun statusCycle(r: RecurringRecord, today: LocalDate, config: RecurringConfig): LocalDate? {
        val first = nextExpected(r, config) ?: return null
        val open = openCycle(r, today, config) ?: return first
        val anchor = anchorOf(r) ?: return first
        var passed: LocalDate? = null
        var e = first
        var k = 0L
        while (!e.isAfter(open) && k <= MAX_CYCLE_STEPS) {
            if (e.plusDays(config.graceDays.toLong()).isBefore(today)) passed = e
            k++
            e = advance(first, r.interval, anchor, k) ?: break
        }
        return passed ?: first
    }

    /** Approximate interval length in days, for windows only. */
    fun intervalDays(i: RecurringInterval): Long = when (i) {
        RecurringInterval.WEEKLY -> 7; RecurringInterval.FORTNIGHTLY -> 14; RecurringInterval.MONTHLY -> 30
        RecurringInterval.QUARTERLY -> 91; RecurringInterval.ANNUAL -> 365; RecurringInterval.UNKNOWN -> 0
    }

    /** [expected - lead, expected + interval/2]: a payment inside it belongs to this cycle (a late one included). */
    fun window(expected: LocalDate, interval: RecurringInterval, config: RecurringConfig): DayWindow {
        val len = intervalDays(interval)
        val lead = minOf(config.leadDaysMax.toLong(), len / 4)
        return DayWindow(expected.minusDays(lead), expected.plusDays(len / 2))
    }

    fun daysBetween(a: LocalDate, b: LocalDate) = ChronoUnit.DAYS.between(a, b)
}
