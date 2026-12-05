package com.riyo.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Contract v2.3 #52: the Riyo Year counts are content-free, kept 13 months, and feed plain facts only. */
class RiyoYearTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(d: LocalDate, hour: Int = 12) = d.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    private val today = LocalDate.of(2026, 12, 22)
    private val now = at(today, 20)
    private val empty = RiyoYear.Counts(null, emptyList())

    @Test fun counts_onlyEndedEvents_byDayKindAndHow_nothingElse() {
        val ended = listOf(
            RiyoYear.Ended(EventKind.DELIVERY, EventPhase.COMPLETED, at(today.minusDays(3))),
            RiyoYear.Ended(EventKind.DELIVERY, EventPhase.COMPLETED, at(today.minusDays(3), 18)),
            RiyoYear.Ended(EventKind.RIDE, EventPhase.CANCELLED, at(today.minusDays(1))),
        )
        val c = RiyoYear.update(empty, ended, emptyList(), now, zone, startFloor = null)
        assertEquals(listOf(RiyoYear.Row(today.minusDays(3), "DELIVERY", "COMPLETED", 2), RiyoYear.Row(today.minusDays(1), "RIDE", "CANCELLED", 1)), c.rows)
        // The stored form holds day keys, kinds, stages and counts: no app, amount or text can be in it.
        val stored = RiyoYear.encode(c)
        assertEquals("v=1\nfrom=${today.minusDays(RiyoYear.RECOUNT_DAYS)}\nr=${today.minusDays(3)},DELIVERY,COMPLETED,2\nr=${today.minusDays(1)},RIDE,CANCELLED,1\n", stored)
        assertEquals(c, RiyoYear.decode(stored))
    }

    @Test fun startsFromInstall_whenLaterThanWhatRiyoStillHolds() {
        val installed = today.minusDays(10)
        val c = RiyoYear.update(empty, emptyList(), emptyList(), now, zone, startFloor = installed)
        assertEquals(installed, c.from)
    }

    @Test fun olderDays_areKeptAsCounted_recentDaysRecounted_andThirteenMonthsIsTheEnd() {
        val old = RiyoYear.Row(today.minusDays(200), "TRAVEL", "COMPLETED", 3)
        val tooOld = RiyoYear.Row(today.minusMonths(14), "TRAVEL", "COMPLETED", 1)
        val recent = RiyoYear.Row(today.minusDays(5), "DELIVERY", "COMPLETED", 9)
        val kept = RiyoYear.Counts(today.minusMonths(15), listOf(tooOld, old, recent))
        val c = RiyoYear.update(kept, emptyList(), emptyList(), now, zone, null)
        // The event ledger no longer has the recent delivery (forgotten), so it is recounted to nothing; the old trip stays.
        assertEquals(listOf(old), c.rows)
        assertEquals(today.minusMonths(RiyoYear.KEEP_MONTHS), c.from)
        // Same input, same output.
        assertEquals(c, RiyoYear.update(kept, emptyList(), emptyList(), now, zone, null))
    }

    @Test fun unseenDays_areMarked_andStayWhenHistoryIsDeleted() {
        val gap = at(today.minusDays(2), 22)..at(today.minusDays(1), 3)
        val c = RiyoYear.update(empty, listOf(RiyoYear.Ended(EventKind.FOOD, EventPhase.COMPLETED, at(today))), listOf(gap), now, zone, null)
        assertEquals(setOf(today.minusDays(2), today.minusDays(1)), c.rows.filter { it.kind == RiyoYear.UNSEEN }.map { it.day }.toSet())
        val forgot = RiyoYear.withoutEvents(c)
        assertTrue(forgot.rows.all { it.kind == RiyoYear.UNSEEN })
        assertEquals(2, forgot.rows.size)
    }

    @Test fun yearStory_plainFacts_noZeros_saysWhenItCouldntSeeEverything() {
        val c = RiyoYear.Counts(LocalDate.of(2026, 1, 1), listOf(
            RiyoYear.Row(LocalDate.of(2026, 3, 1), "DELIVERY", "COMPLETED", 36),
            RiyoYear.Row(LocalDate.of(2026, 4, 1), "DELIVERY", "COMPLETED", 1),
            RiyoYear.Row(LocalDate.of(2026, 4, 1), "DELIVERY", "CANCELLED", 4),
            RiyoYear.Row(LocalDate.of(2026, 5, 1), "TRANSACTION", "COMPLETED", 400),
            RiyoYear.Row(LocalDate.of(2025, 12, 31), "RIDE", "COMPLETED", 5),
        ))
        val s = RiyoYear.storyNow(c, listOf(at(LocalDate.of(2026, 6, 1))), installedAt = 0L, now = now, zone = zone, dismissed = emptySet(), observingNow = true)!!
        assertEquals("Your 2026 with Riyo", s.title)
        assertEquals(listOf("You kept 1 Moment.", "37 packages arrived."), s.facts)
        assertFalse(s.partial)
        assertNull(s.note)
        assertEquals(RiyoYear.PARTIAL, s.withCoverage(observingNow = false).note)
        val unseen = c.copy(rows = c.rows + RiyoYear.Row(LocalDate.of(2026, 7, 1), RiyoYear.UNSEEN, RiyoYear.SEEN_STAGE, 1))
        assertTrue(RiyoYear.storyNow(unseen, emptyList(), 0L, now, zone, emptySet(), true)!!.partial)
        // Never comparisons, causes or scores: every fact is a count of one kind of thing.
        s.facts.forEach { f -> assertFalse(f, Regex("(?i)more|less|than|busiest|most|best|worst|because|score|%").containsMatchIn(f)) }
    }

    @Test fun yearStory_showsOnlyFrom20DecemberTo6January_andOnceClosed_neverAgain() {
        val c = RiyoYear.Counts(LocalDate.of(2026, 1, 1), listOf(RiyoYear.Row(LocalDate.of(2026, 3, 1), "TRAVEL", "COMPLETED", 2)))
        fun on(d: LocalDate, dismissed: Set<String> = emptySet()) = RiyoYear.yearStory(c, emptyList(), at(d), zone, dismissed, true)
        assertNull(on(LocalDate.of(2026, 12, 19)))
        assertEquals("Your 2026 with Riyo", on(LocalDate.of(2026, 12, 20))!!.title)
        assertEquals("Your 2026 with Riyo", on(LocalDate.of(2027, 1, 6))!!.title)
        assertNull(on(LocalDate.of(2027, 1, 7)))
        assertNull(on(LocalDate.of(2026, 12, 25), setOf("reveal:year:2026")))
    }

    @Test fun nothingSeen_nothingSaid_butAnUnreadableLedgerIsSaid() {
        assertNull(RiyoYear.storyNow(empty, emptyList(), 0L, now, zone, emptySet(), true))
        val s = RiyoYear.storyNow(null, emptyList(), 0L, now, zone, emptySet(), true)
        assertNotNull(s)
        assertTrue(s!!.unreadable)
        assertEquals(RiyoYear.UNREADABLE, s.note)
    }

    @Test fun firstThirtyDays_onDays30To36_coversFromInstall() {
        val installDay = LocalDate.of(2026, 5, 10)
        val installed = at(installDay, 9)
        val c = RiyoYear.Counts(installDay, listOf(RiyoYear.Row(installDay.plusDays(3), "MEETING", "COMPLETED", 4), RiyoYear.Row(installDay.plusDays(31), "MEETING", "COMPLETED", 9)))
        fun on(d: LocalDate) = RiyoYear.first30Story(c, emptyList(), installed, at(d), zone, emptySet(), true)
        assertNull(on(installDay.plusDays(29)))
        val s = on(installDay.plusDays(30))!!
        assertEquals("Your first 30 days with Riyo", s.title)
        assertEquals(listOf("You had 4 meetings."), s.facts)
        assertEquals("10 May to 8 June 2026.", s.period)
        assertNotNull(on(installDay.plusDays(36)))
        assertNull(on(installDay.plusDays(37)))
    }

    @Test fun decode_refusesWhatItCantRead() {
        assertNull(RiyoYear.decode("v=2\nfrom=\n"))
        assertNull(RiyoYear.decode("v=1\nfrom=\nr=2026-01-01,DELIVERY,COMPLETED,-1\n"))
        assertNull(RiyoYear.decode("v=1\nfrom=\nr=2026-01-01,Amazon parcel,COMPLETED,1\n"))
    }
}
