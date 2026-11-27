package com.riyo.app.lio.stage1a

import com.riyo.app.domain.lio.AdHocBook
import com.riyo.app.domain.lio.BookPeriod
import com.riyo.app.domain.lio.Cadence
import com.riyo.app.domain.lio.ConfirmationSource
import com.riyo.app.domain.lio.ExperienceBook
import com.riyo.app.domain.lio.ExperienceType
import com.riyo.app.domain.lio.LioMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Signed Lio Stage 1A R7: the Experience Book's period maths and order (EB-Q6, EB-Q7), pure JVM, clock and zone passed in.
 * N18, N20, N21, the finished-period rule (W-N03 with the owner's "Until the next one"), bookKey (R02) and the formats (G3, LINE1).
 * N20 is tightened, and N20-A1 to N20-A3 added, by the signed nine-month amendment R2 (the 9-month anchor year, rule (C)).
 */
class ExperienceBookPeriodTest {
    private val ist = ZoneId.of("Asia/Kolkata")
    private val utc = ZoneOffset.UTC
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)
    private fun p(a: LocalDate, b: LocalDate) = BookPeriod(a, b)
    private var nextId = 1L
    private fun moment(at: LocalDateTime, offsetMin: Int?, uid: String = "u${nextId}", zone: ZoneId = ist): LioMemory {
        val ms = if (offsetMin != null) at.toInstant(ZoneOffset.ofTotalSeconds(offsetMin * 60)).toEpochMilli() else at.atZone(zone).toInstant().toEpochMilli()
        return LioMemory(id = nextId++, start = ms, end = ms, placeKey = null, placeLabel = null, experienceType = ExperienceType.OTHER, category = null,
            evidenceSummary = "", confirmationSource = ConfirmationSource.MANUAL, occurredOffsetMinutes = offsetMin, uid = uid)
    }

    @Test fun periodMaths_monthsQuartersHalvesYearsRolling_startInclusiveEndExclusive_offsetThenCapturedZone() {
        // EB-Q6: Monthly is calendar months.
        assertEquals(p(d(2026, 11, 1), d(2026, 12, 1)), ExperienceBook.periodOf(d(2026, 11, 27), Cadence.MONTHLY, 9, null))
        // 3 months: calendar quarters unless a Start month is chosen.
        assertEquals(p(d(2026, 10, 1), d(2027, 1, 1)), ExperienceBook.periodOf(d(2026, 11, 27), Cadence.THREE_MONTHS, null, null))
        assertEquals(p(d(2026, 9, 1), d(2026, 12, 1)), ExperienceBook.periodOf(d(2026, 11, 27), Cadence.THREE_MONTHS, 9, null))
        assertEquals("rolling quarters cross the year", p(d(2026, 12, 1), d(2027, 3, 1)), ExperienceBook.periodOf(d(2027, 2, 28), Cadence.THREE_MONTHS, 9, null))
        // 6 months: Jan-Jun / Jul-Dec by default.
        assertEquals(p(d(2026, 7, 1), d(2027, 1, 1)), ExperienceBook.periodOf(d(2026, 11, 27), Cadence.SIX_MONTHS, null, null))
        assertEquals(p(d(2026, 1, 1), d(2026, 7, 1)), ExperienceBook.periodOf(d(2026, 6, 30), Cadence.SIX_MONTHS, null, null))
        // Yearly: the calendar year by default; rolling from a Start month.
        assertEquals(p(d(2026, 1, 1), d(2027, 1, 1)), ExperienceBook.periodOf(d(2026, 11, 27), Cadence.YEARLY, null, null))
        assertEquals(p(d(2026, 4, 1), d(2027, 4, 1)), ExperienceBook.periodOf(d(2026, 11, 27), Cadence.YEARLY, 4, null))
        // 9 months (signed nine-month amendment R2): the first period starts on the 1st of the Start month in the anchor year, and
        // the rest follow back to back, nine months each, with no gap or overlap, forwards and backwards; for every Start month
        // and every anchor year 2020 to 2034.
        for (m in 1..12) for (y in 2020..2034) {
            val first = ExperienceBook.periodOf(d(y, m, 1), Cadence.NINE_MONTHS, m, y)
            assertEquals("Start month $m, year $y: the first period starts on the 1st of the Start month", d(y, m, 1), first.start)
            var fwd = first
            repeat(20) {
                assertEquals(9, java.time.Period.between(fwd.start, fwd.endExclusive).toTotalMonths().toInt())
                val next = ExperienceBook.periodOf(fwd.endExclusive, Cadence.NINE_MONTHS, m, y)
                assertEquals("back to back forwards ($m, $y)", fwd.endExclusive, next.start)
                assertEquals("nine months each ($m, $y)", 9, java.time.Period.between(next.start, next.endExclusive).toTotalMonths().toInt())
                fwd = next
            }
            var back = first
            repeat(20) {
                val prev = ExperienceBook.periodOf(back.start.minusDays(1), Cadence.NINE_MONTHS, m, y)
                assertEquals("back to back backwards ($m, $y)", back.start, prev.endExclusive)
                assertEquals("nine months each ($m, $y)", 9, java.time.Period.between(prev.start, prev.endExclusive).toTotalMonths().toInt())
                back = prev
            }
        }
        // The amendment's worked examples (section 3), as exact intervals, each with the year rule (C) gives on that day:
        // (the period shown on the day, the first period).
        fun nine(day: LocalDate, start: Int?): Pair<BookPeriod, BookPeriod> {
            val m = ExperienceBook.startMonth(Cadence.NINE_MONTHS, start)
            val y = ExperienceBook.anchorYearFor(m, day)
            return ExperienceBook.periodOf(day, Cadence.NINE_MONTHS, start, y) to ExperienceBook.periodOf(d(y, m, 1), Cadence.NINE_MONTHS, start, y)
        }
        assertEquals(2026, ExperienceBook.anchorYearFor(9, d(2026, 11, 27)))
        assertEquals("September on 27 Nov 2026: the first period itself", p(d(2026, 9, 1), d(2027, 6, 1)) to p(d(2026, 9, 1), d(2027, 6, 1)), nine(d(2026, 11, 27), 9))
        assertEquals(2026, ExperienceBook.anchorYearFor(3, d(2026, 11, 27)))
        assertEquals("March on 27 Nov 2026: the first period itself", p(d(2026, 3, 1), d(2026, 12, 1)) to p(d(2026, 3, 1), d(2026, 12, 1)), nine(d(2026, 11, 27), 3))
        assertEquals(2027, ExperienceBook.anchorYearFor(1, d(2026, 11, 27)))
        assertEquals("no Start month (January) on 27 Nov 2026: 2027", p(d(2026, 4, 1), d(2027, 1, 1)) to p(d(2027, 1, 1), d(2027, 10, 1)), nine(d(2026, 11, 27), null))
        assertEquals(2025, ExperienceBook.anchorYearFor(12, d(2026, 2, 10)))
        assertEquals("December on 10 Feb 2026: the first period itself", p(d(2025, 12, 1), d(2026, 9, 1)) to p(d(2025, 12, 1), d(2026, 9, 1)), nine(d(2026, 2, 10), 12))
        assertEquals(2027, ExperienceBook.anchorYearFor(2, d(2026, 11, 1)))
        assertEquals("February on 1 Nov 2026, the worst case", p(d(2026, 5, 1), d(2027, 2, 1)) to p(d(2027, 2, 1), d(2027, 11, 1)), nine(d(2026, 11, 1), 2))
        assertEquals("the worst case: the first period starts 92 days later", 92L, java.time.temporal.ChronoUnit.DAYS.between(d(2026, 11, 1), d(2027, 2, 1)))
        // The 121 review's rows (M-1), as a regression: with the year stored, the period that holds the Start month of that year
        // starts in it (121 gave June 2026, March 2027, October 2025 and July 2026 for four of these rows).
        listOf(9 to 2025, 9 to 2026, 9 to 2027, 1 to 2026, 1 to 2027).forEach { (m, y) ->
            assertEquals("Start month $m, $y", d(y, m, 1), ExperienceBook.periodOf(d(y, m, 15), Cadence.NINE_MONTHS, m, y).start)
        }
        assertEquals("September 2026 starts in September 2026 (121: June)", p(d(2026, 9, 1), d(2027, 6, 1)), ExperienceBook.periodOf(d(2026, 9, 1), Cadence.NINE_MONTHS, 9, 2026))
        // Boundaries: start inclusive, end exclusive (EB-Q6b).
        val nov = ExperienceBook.periodOf(d(2026, 11, 1), Cadence.MONTHLY, null, null)
        assertTrue(d(2026, 11, 1) in nov); assertTrue(d(2026, 11, 30) in nov); assertFalse(d(2026, 12, 1) in nov); assertFalse(d(2026, 10, 31) in nov)
        // EB-Q6a / EB-Q6e: a Moment's own offset first; a Moment without one uses the captured zone, never the phone's.
        val lateNightIst = moment(LocalDateTime.of(2026, 11, 30, 23, 30), 330)   // 18:00 UTC, still 30 Nov where it happened
        assertEquals(d(2026, 11, 30), ExperienceBook.localDate(lateNightIst, ZoneId.of("America/New_York")))
        val noOffset = moment(LocalDateTime.of(2026, 11, 30, 23, 30), null, zone = ist)   // stored without an offset
        assertEquals("the captured fallback zone decides", d(2026, 11, 30), ExperienceBook.localDate(noOffset, ist))
        assertEquals("a different captured zone gives its own day", d(2026, 11, 30), ExperienceBook.localDate(noOffset, ZoneId.of("Asia/Kolkata")))
        assertEquals(d(2026, 12, 1), ExperienceBook.localDate(noOffset, ZoneId.of("Asia/Tokyo")))
        val entries = ExperienceBook.entries(listOf(lateNightIst, noOffset), nov, ist)
        assertEquals("both belong to November by the rule", 2, entries.size)
    }

    @Test fun bookKey_isTheConcreteIntervalAsIsoLocalDates_startInclusiveEndExclusive() {
        val q = p(d(2026, 9, 1), d(2026, 12, 1))
        assertEquals("2026-09-01/2026-12-01", q.bookKey)
        assertEquals(q, ExperienceBook.parseKey(q.bookKey))
        assertNull(ExperienceBook.parseKey("2026-09-01"))
        assertNull(ExperienceBook.parseKey("2026-12-01/2026-09-01"))
        assertEquals("a chosen range includes both days", p(d(2026, 10, 12), d(2026, 11, 9)), ExperienceBook.chosen(d(2026, 10, 12), d(2026, 11, 8)))
    }

    @Test fun liveBookOldestFirst_starsNeverChangeOrder() {
        val a = moment(LocalDateTime.of(2026, 11, 20, 9, 0), 330, "a")
        val b = moment(LocalDateTime.of(2026, 11, 2, 9, 0), 330, "b")
        val c = moment(LocalDateTime.of(2026, 11, 11, 9, 0), 330, "c")
        val nov = p(d(2026, 11, 1), d(2026, 12, 1))
        assertEquals(listOf("b", "c", "a"), ExperienceBook.entries(listOf(a, b, c), nov, ist).map { it.uid })
        assertEquals("a star never moves an entry", listOf("b", "c", "a"), ExperienceBook.entries(listOf(a, b, c), nov, ist, starred = setOf("a")).map { it.uid })
        assertEquals("the filter only filters", listOf("c", "a"), ExperienceBook.entries(listOf(a, b, c), nov, ist, starred = setOf("a", "c"), starredOnly = true).map { it.uid })
        // EB-Q7d: fixed month headings in order, only for months with an entry.
        val q = p(d(2026, 9, 1), d(2026, 12, 1))
        val sep = moment(LocalDateTime.of(2026, 9, 5, 7, 10), 330, "s")
        assertEquals(listOf(YearMonth.of(2026, 9), YearMonth.of(2026, 11)), ExperienceBook.byMonth(ExperienceBook.entries(listOf(a, sep, b), q, ist), ist).map { it.first })
    }

    @Test fun emptyPeriodShowsNothing() {
        val nov = p(d(2026, 11, 1), d(2026, 12, 1))
        assertTrue(ExperienceBook.entries(emptyList(), nov, ist).isEmpty())
        assertTrue("no heading for an empty period", ExperienceBook.byMonth(emptyList(), ist).isEmpty())
        val oct = moment(LocalDateTime.of(2026, 10, 3, 9, 0), 330)
        assertTrue(ExperienceBook.entries(listOf(oct), nov, ist).isEmpty())
        // ... and a finished period with nothing in it has no "book is ready" line.
        assertNull(ExperienceBook.readyPeriod(true, d(2026, 12, 3), Cadence.MONTHLY, null, null, emptyList(), emptySet(), ist))
    }

    @Test fun finishedPeriodLine_onlyWhenSwitchedOn_forTheLastFinishedPeriod_untilTheNextOneFinishes() {
        val oct = moment(LocalDateTime.of(2026, 10, 24, 21, 15), 330, "oct")
        val nov = moment(LocalDateTime.of(2026, 11, 8, 16, 20), 330, "nov")
        val all = listOf(oct, nov)
        assertNull("off by default: no line", ExperienceBook.readyPeriod(false, d(2026, 11, 27), Cadence.MONTHLY, null, null, all, emptySet(), ist))
        assertEquals(p(d(2026, 10, 1), d(2026, 11, 1)), ExperienceBook.readyPeriod(true, d(2026, 11, 1), Cadence.MONTHLY, null, null, all, emptySet(), ist))
        assertEquals("it stays until the next one finishes (nothing stored)", p(d(2026, 10, 1), d(2026, 11, 1)),
            ExperienceBook.readyPeriod(true, d(2026, 11, 30), Cadence.MONTHLY, null, null, all, emptySet(), ist))
        assertEquals("then the next one", p(d(2026, 11, 1), d(2026, 12, 1)), ExperienceBook.readyPeriod(true, d(2026, 12, 1), Cadence.MONTHLY, null, null, all, emptySet(), ist))
        assertNull("a period whose only entry is left out is empty", ExperienceBook.readyPeriod(true, d(2026, 11, 2), Cadence.MONTHLY, null, null, all, setOf("oct"), ist))
    }

    @Test fun formats_asApprovedAtG3_andTheOwnersLine1ForLongerPeriods() {
        assertEquals("1 Sep – 30 Nov 2026", ExperienceBook.dates(p(d(2026, 9, 1), d(2026, 12, 1))))
        assertEquals("LINE1 cross-year dates line", "1 Nov 2026 – 31 Jan 2027", ExperienceBook.dates(p(d(2026, 11, 1), d(2027, 2, 1))))
        assertEquals("12 Oct – 8 Nov 2026", ExperienceBook.dates(ExperienceBook.chosen(d(2026, 10, 12), d(2026, 11, 8))))
        assertEquals("September 2026", ExperienceBook.monthHeading(YearMonth.of(2026, 9)))
        assertEquals("September", ExperienceBook.monthName(9))
        assertEquals("October 2026", ExperienceBook.periodName(p(d(2026, 10, 1), d(2026, 11, 1))))
        assertEquals("LINE1", "September to November 2026", ExperienceBook.periodName(p(d(2026, 9, 1), d(2026, 12, 1))))
        assertEquals("LINE1 across years", "November 2026 to January 2027", ExperienceBook.periodName(p(d(2026, 11, 1), d(2027, 2, 1))))
        assertEquals("Your October 2026 book is ready.", com.riyo.app.ui.lio.LioCentreWords.ready(ExperienceBook.periodName(p(d(2026, 10, 1), d(2026, 11, 1)))))
        assertEquals("Your September to November 2026 book is ready.", com.riyo.app.ui.lio.LioCentreWords.ready(ExperienceBook.periodName(p(d(2026, 9, 1), d(2026, 12, 1)))))
        assertEquals("Your November 2026 to January 2027 book is ready.", com.riyo.app.ui.lio.LioCentreWords.ready(ExperienceBook.periodName(p(d(2026, 11, 1), d(2027, 2, 1)))))
        val at = LocalDate.of(2026, 11, 27).atStartOfDay(utc).toInstant()
        assertEquals("G3 City and offset", "Kolkata (GMT+5:30)", ExperienceBook.zoneName("Asia/Kolkata", at))
        assertEquals("London (GMT+0:00)", ExperienceBook.zoneName("Europe/London", at))
        assertEquals("Sao Paulo (GMT−3:00)", ExperienceBook.zoneName("America/Sao_Paulo", at))
    }

    @Test fun adHocRange_keepsItsMarksForThisVisitOnly() {
        val book = AdHocBook()
        book.leaveOut("x"); assertTrue("no range, nothing to leave out of", book.leftOut.isEmpty())
        val r = ExperienceBook.chosen(d(2026, 10, 12), d(2026, 11, 8))
        book.choose(r); book.leaveOut("x"); assertEquals(setOf("x"), book.leftOut)
        book.choose(r); assertEquals("the same range keeps it", setOf("x"), book.leftOut)
        book.choose(ExperienceBook.chosen(d(2026, 8, 3), d(2026, 8, 30))); assertTrue("a new range starts with nothing left out", book.leftOut.isEmpty())
        assertTrue("a new screen starts with neither", AdHocBook().let { it.range == null && it.leftOut.isEmpty() })
    }

    /** N20-A1 (signed nine-month amendment R2): Monthly, 3, 6 and 12 months ignore the anchor year: the same intervals as before. */
    @Test fun nineMonthAnchor_otherCadencesIgnoreTheYear() {
        var day = d(2025, 1, 1)
        while (day.isBefore(d(2028, 1, 1))) {
            for (c in listOf(Cadence.MONTHLY, Cadence.THREE_MONTHS, Cadence.SIX_MONTHS, Cadence.YEARLY)) for (m in listOf<Int?>(null) + (1..12)) {
                // The interval as it was before the amendment: counted from the Start month on one month line.
                val index = day.year * 12L + (day.monthValue - 1)
                val first = index - Math.floorMod(index - (ExperienceBook.startMonth(c, m) - 1), c.months.toLong())
                val start = d(Math.floorDiv(first, 12L).toInt(), Math.floorMod(first, 12L).toInt() + 1, 1)
                val before = p(start, start.plusMonths(c.months.toLong()))
                for (y in listOf<Int?>(null, 1999, 2026, 2031)) {
                    assertEquals("$c, Start month $m, year $y, on $day", before, ExperienceBook.periodOf(day, c, m, y))
                }
            }
            day = day.plusDays(13)
        }
        assertEquals(p(d(2026, 9, 1), d(2026, 12, 1)), ExperienceBook.periodOf(d(2026, 11, 27), Cadence.THREE_MONTHS, 9, 2031))
        assertEquals(p(d(2026, 4, 1), d(2027, 4, 1)), ExperienceBook.periodOf(d(2026, 11, 27), Cadence.YEARLY, 4, 1999))
        assertEquals(p(d(2026, 11, 1), d(2026, 12, 1)), ExperienceBook.periodOf(d(2026, 11, 27), Cadence.MONTHLY, 9, 2026))
    }

    /** N20-A2: with no year stored, 2026 is used (also in 2027 and 2030); 0, -5 and 12026 count as no year. */
    @Test fun nineMonthAnchor_noYearStoredUses2026_andAnImplausibleYearCountsAsNone() {
        assertEquals(2026, ExperienceBook.DEFAULT_NINE_MONTH_ANCHOR_YEAR)
        for (y in listOf(2026, 2027, 2030)) for (month in 1..12) for (dom in listOf(1, 15, 28)) for (m in listOf<Int?>(null) + (1..12)) {
            val day = d(y, month, dom)
            val with2026 = ExperienceBook.periodOf(day, Cadence.NINE_MONTHS, m, 2026)
            assertEquals("no year on $day, Start month $m", with2026, ExperienceBook.periodOf(day, Cadence.NINE_MONTHS, m, null))
            for (bad in listOf(0, -5, 12026)) assertEquals("$bad counts as none ($day, $m)", with2026, ExperienceBook.periodOf(day, Cadence.NINE_MONTHS, m, bad))
            assertEquals(with2026, ExperienceBook.current(day, Cadence.NINE_MONTHS, m, null))
            assertEquals(ExperienceBook.lastFinished(day, Cadence.NINE_MONTHS, m, 2026), ExperienceBook.lastFinished(day, Cadence.NINE_MONTHS, m, null))
        }
        assertEquals("the 2026 line, January: 1 Oct 2026 to 30 Jun 2027", p(d(2026, 10, 1), d(2027, 7, 1)), ExperienceBook.periodOf(d(2026, 11, 27), Cadence.NINE_MONTHS, null, null))
    }

    /** N20-A3: rule (C), and the pure rule of the amendment's section 4 (when the year is written, kept or removed). */
    @Test fun anchorYearAfter_writtenOnChoosingNineMonthsOrChangingTheStartMonth_removedOtherwise() {
        // Rule (C) over the 144 pairs of choice month and Start month in 2026.
        var holds = 0; var later = 0; var sameYear = 0; var yearBefore = 0; var yearAfter = 0
        for (c in 1..12) for (m in 1..12) {
            val day = d(2026, c, 15)
            val y = ExperienceBook.anchorYearFor(m, day)
            assertTrue("($c, $m): last year, this year or next year", y in 2025..2027)
            when (y) { 2026 -> sameYear++; 2025 -> yearBefore++; else -> yearAfter++ }
            val first = p(d(y, m, 1), d(y, m, 1).plusMonths(9))
            assertEquals("($c, $m): the first period is a period on its own line", first, ExperienceBook.periodOf(first.start, Cadence.NINE_MONTHS, m, y))
            assertTrue("($c, $m): never already over", day.isBefore(first.endExclusive))
            if (day in first) holds++ else {
                later++
                val monthsLater = java.time.Period.between(d(2026, c, 1), first.start).toTotalMonths()
                assertTrue("($c, $m): starts 1 to 3 months later, not $monthsLater", monthsLater in 1..3)
            }
        }
        assertEquals("the first period holds the day in 108 of the 144 pairs", 108, holds)
        assertEquals("and starts 1 to 3 months later in the other 36", 36, later)
        assertEquals("the stored year is the year of the choice in 102", 102, sameYear)
        assertEquals("the year before in 36", 36, yearBefore)
        assertEquals("the year after in 6", 6, yearAfter)
        // Every day of 2025 to 2028 and every Start month: the first period starts at most 92 days later and is never already over.
        var day = d(2025, 1, 1); var worst = 0L
        while (day.isBefore(d(2029, 1, 1))) {
            for (m in 1..12) {
                val start = d(ExperienceBook.anchorYearFor(m, day), m, 1)
                val wait = java.time.temporal.ChronoUnit.DAYS.between(day, start)
                assertTrue("$day, Start month $m: $wait days", wait <= 92)
                assertTrue("$day, Start month $m: never already over", day.isBefore(start.plusMonths(9)))
                worst = maxOf(worst, wait)
            }
            day = day.plusDays(1)
        }
        assertEquals(92L, worst)
        // The pure rule (section 4).
        val nov27 = d(2026, 11, 27); val jan3 = d(2027, 1, 3)
        val three = Cadence.THREE_MONTHS; val nine = Cadence.NINE_MONTHS
        assertEquals("3 months to 9 months: the (C) year (no Start month, 27 Nov 2026)", 2027, ExperienceBook.anchorYearAfter(three, null, nine, null, null, nov27))
        assertEquals("on 9 months, January to September: the (C) year (3 Jan 2027)", 2026, ExperienceBook.anchorYearAfter(nine, null, nine, 9, 2027, jan3))
        assertEquals("on 9 months, the same Start month: kept", 2027, ExperienceBook.anchorYearAfter(nine, 9, nine, 9, 2027, jan3))
        assertEquals("no month to January, the same month shown: kept", 2030, ExperienceBook.anchorYearAfter(nine, null, nine, 1, 2030, jan3))
        assertNull("tapping 9 months again: kept, also when none is stored", ExperienceBook.anchorYearAfter(nine, 4, nine, 4, null, jan3))
        for (other in listOf(Cadence.MONTHLY, Cadence.THREE_MONTHS, Cadence.SIX_MONTHS, Cadence.YEARLY)) {
            assertNull("9 months to $other: removed", ExperienceBook.anchorYearAfter(nine, 9, other, 9, 2026, jan3))
        }
        assertNull("a Start month change on 3 months: none", ExperienceBook.anchorYearAfter(three, 1, three, 9, null, jan3))
        assertNull(ExperienceBook.anchorYearAfter(Cadence.YEARLY, 4, Cadence.YEARLY, 6, null, nov27))
    }
}
