package com.riyo.app.domain.mio.recurring

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * A22-15: the expected day is a PREDICTION from the owner's kept payments, worded "Expected around {day}". Nothing is invented: with
 * an UNKNOWN interval there is no expected day. MONTHLY is anchored on the most common kept day of month (see [anchorDay]) and clamped to the
 * month's length (31 Jan -> 28/29 Feb -> 31 Mar); weekly and fortnightly add 7 or 14 days; quarterly and annual add 3 or 12 months.
 * No holiday or weekend calendar is used or invented: a bank holiday can move a debit, which is why the grace days exist.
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

    /** The expected day of the open cycle, or null when it cannot be told. */
    fun nextExpected(r: RecurringRecord): LocalDate? {
        val last = r.lastCyclePayment ?: return null
        val anchor = anchorDay(r.payments.filter { it.role == PaymentRole.CYCLE }.map { it.day }) ?: return null
        var expected = advance(last.day, r.interval, anchor) ?: return null
        // "Yes, still subscribed" after a missed cycle resets monitoring: the next cycle opens one interval later, no payment is invented.
        if (r.lifecycle == RecurringLifecycle.USER_CONFIRMED_ACTIVE && r.lifecycleDay.isAfter(last.day)) {
            var k = 1L
            while (!expected.isAfter(r.lifecycleDay) && k < 500) { k++; expected = advance(last.day, r.interval, anchor, k) ?: return null }
        }
        return expected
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
