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
        assertEquals(p(d(2026, 11, 1), d(2026, 12, 1)), ExperienceBook.periodOf(d(2026, 11, 27), Cadence.MONTHLY, 9))
        // 3 months: calendar quarters unless a Start month is chosen.
        assertEquals(p(d(2026, 10, 1), d(2027, 1, 1)), ExperienceBook.periodOf(d(2026, 11, 27), Cadence.THREE_MONTHS, null))
        assertEquals(p(d(2026, 9, 1), d(2026, 12, 1)), ExperienceBook.periodOf(d(2026, 11, 27), Cadence.THREE_MONTHS, 9))
        assertEquals("rolling quarters cross the year", p(d(2026, 12, 1), d(2027, 3, 1)), ExperienceBook.periodOf(d(2027, 2, 28), Cadence.THREE_MONTHS, 9))
        // 6 months: Jan-Jun / Jul-Dec by default.
        assertEquals(p(d(2026, 7, 1), d(2027, 1, 1)), ExperienceBook.periodOf(d(2026, 11, 27), Cadence.SIX_MONTHS, null))
        assertEquals(p(d(2026, 1, 1), d(2026, 7, 1)), ExperienceBook.periodOf(d(2026, 6, 30), Cadence.SIX_MONTHS, null))
        // Yearly: the calendar year by default; rolling from a Start month.
        assertEquals(p(d(2026, 1, 1), d(2027, 1, 1)), ExperienceBook.periodOf(d(2026, 11, 27), Cadence.YEARLY, null))
        assertEquals(p(d(2026, 4, 1), d(2027, 4, 1)), ExperienceBook.periodOf(d(2026, 11, 27), Cadence.YEARLY, 4))
        // 9 months: rolling, back to back, never overlapping, never leaving a gap.
        var at = ExperienceBook.periodOf(d(2020, 1, 15), Cadence.NINE_MONTHS, 9)
        repeat(20) {
            assertEquals(9, java.time.Period.between(at.start, at.endExclusive).toTotalMonths().toInt())
            val next = ExperienceBook.periodOf(at.endExclusive, Cadence.NINE_MONTHS, 9)
            assertEquals("back to back", at.endExclusive, next.start)
            at = next
        }
        assertTrue("a 9-month period starts in the Start month on its line", generateSequence(at) { ExperienceBook.periodOf(it.endExclusive, Cadence.NINE_MONTHS, 9) }
            .take(12).any { it.start.monthValue == 9 })
        // Boundaries: start inclusive, end exclusive (EB-Q6b).
        val nov = ExperienceBook.periodOf(d(2026, 11, 1), Cadence.MONTHLY, null)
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
        assertNull(ExperienceBook.readyPeriod(true, d(2026, 12, 3), Cadence.MONTHLY, null, emptyList(), emptySet(), ist))
    }

    @Test fun finishedPeriodLine_onlyWhenSwitchedOn_forTheLastFinishedPeriod_untilTheNextOneFinishes() {
        val oct = moment(LocalDateTime.of(2026, 10, 24, 21, 15), 330, "oct")
        val nov = moment(LocalDateTime.of(2026, 11, 8, 16, 20), 330, "nov")
        val all = listOf(oct, nov)
        assertNull("off by default: no line", ExperienceBook.readyPeriod(false, d(2026, 11, 27), Cadence.MONTHLY, null, all, emptySet(), ist))
        assertEquals(p(d(2026, 10, 1), d(2026, 11, 1)), ExperienceBook.readyPeriod(true, d(2026, 11, 1), Cadence.MONTHLY, null, all, emptySet(), ist))
        assertEquals("it stays until the next one finishes (nothing stored)", p(d(2026, 10, 1), d(2026, 11, 1)),
            ExperienceBook.readyPeriod(true, d(2026, 11, 30), Cadence.MONTHLY, null, all, emptySet(), ist))
        assertEquals("then the next one", p(d(2026, 11, 1), d(2026, 12, 1)), ExperienceBook.readyPeriod(true, d(2026, 12, 1), Cadence.MONTHLY, null, all, emptySet(), ist))
        assertNull("a period whose only entry is left out is empty", ExperienceBook.readyPeriod(true, d(2026, 11, 2), Cadence.MONTHLY, null, all, setOf("oct"), ist))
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
}
