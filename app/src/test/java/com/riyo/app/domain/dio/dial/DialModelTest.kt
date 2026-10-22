package com.riyo.app.domain.dio.dial

import com.riyo.app.domain.engine.dio.dial.DialBand
import com.riyo.app.domain.engine.dio.dial.DialModel
import com.riyo.app.domain.engine.dio.dial.DialTone
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.domain.engine.dio.world.DioSituationType
import com.riyo.app.domain.engine.dio.world.DioStage
import com.riyo.app.domain.engine.dio.world.DioWorld
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class DialModelTest {
    private val utc: ZoneId = ZoneId.of("UTC")
    private val ny: ZoneId = ZoneId.of("America/New_York")

    private fun ms(z: ZoneId, y: Int, mo: Int, d: Int, h: Int, mi: Int = 0): Long =
        LocalDateTime.of(y, mo, d, h, mi).atZone(z).toInstant().toEpochMilli()

    private fun t(h: Int, mi: Int = 0) = ms(utc, 2026, 10, 17, h, mi)
    private fun yesterday(h: Int, mi: Int = 0) = ms(utc, 2026, 10, 16, h, mi)
    private val now = t(15, 0)

    private fun sit(
        id: String, grammar: DioGrammar, startedAt: Long, updatedAt: Long = startedAt,
        type: DioSituationType = DioSituationType.DELIVERY, stages: List<DioStage> = emptyList(),
        dueAt: Long? = null, status: String = "Status of $id", title: String = "Title $id",
    ) = DioSituation(
        id = id, title = title, type = type, areaId = "a", state = "ACTIVE", grammar = grammar, statusLine = status, changeType = null,
        sources = emptyList(), evidenceCount = 1, startedAt = startedAt, updatedAt = updatedAt, expectedNext = null, expiresAt = null,
        confidence = 1f, coverage = DioCoverage.COVERED, stages = stages, actions = emptyList(), dueAt = dueAt,
    )

    private fun world(vararg s: DioSituation, gaps: List<LongRange> = emptyList(), lastLooked: Long? = null) =
        DioWorld(emptyList(), s.toList(), emptyList(), lastLooked, gaps, observingSince = yesterday(0))

    private fun spec(w: DioWorld, at: Long = now, z: ZoneId = utc) = DialModel.project(w, at, z)

    @Test fun deterministic() {
        val w = world(sit("a", DioGrammar.NEEDS_ME, t(9)), sit("b", DioGrammar.HAPPENING, t(8)), gaps = listOf(t(5, 13)..t(6, 55)))
        assertEquals(spec(w), spec(w))
    }

    @Test fun emptyWorld() {
        val s = spec(world())
        assertTrue(s.arcs.isEmpty()); assertTrue(s.fog.isEmpty()); assertNull(s.lastLookedHour)
        assertEquals(15f, s.nowHour, 0.001f)
        assertEquals(t(0), s.dayStartMillis)
        assertEquals("Nothing needs you right now.", s.headline)
    }

    @Test fun clipsAcrossMidnight() {
        val a = spec(world(sit("a", DioGrammar.NEEDS_ME, yesterday(22)))).arcs.single()
        assertEquals(0f, a.fromHour, 0f); assertTrue(a.continuesFromYesterday); assertEquals(15f, a.toHour, 0.001f)
        val b = spec(world(sit("b", DioGrammar.HAPPENING, t(9, 30)))).arcs.single()
        assertEquals(9.5f, b.fromHour, 0.001f); assertFalse(b.continuesFromYesterday)
    }

    @Test fun settledOnlyIfSettledToday() {
        val s = spec(world(
            sit("old", DioGrammar.SETTLED, yesterday(10), yesterday(12)),
            sit("today", DioGrammar.SETTLED, yesterday(23), t(11)),
        ))
        val a = s.arcs.single()
        assertEquals("today", a.id); assertEquals(DialBand.SETTLED, a.band); assertEquals(DialTone.SAND, a.tone)
        assertEquals(11f, a.toHour, 0.001f); assertTrue(a.continuesFromYesterday)
    }

    @Test fun bandsAndTones() {
        val s = spec(world(
            sit("conv", DioGrammar.NEEDS_ME, t(9), type = DioSituationType.CONVERSATION),
            sit("bill", DioGrammar.NEEDS_ME, t(9), type = DioSituationType.BILL),
            sit("way", DioGrammar.HAPPENING, t(9)),
        )).arcs.associateBy { it.id }
        assertEquals(DialTone.CORAL, s.getValue("conv").tone); assertEquals(DialBand.NEEDS_YOU, s.getValue("conv").band)
        assertEquals(DialTone.AMBER, s.getValue("bill").tone)
        assertEquals(DialTone.TEAL, s.getValue("way").tone); assertEquals(DialBand.ON_ITS_WAY, s.getValue("way").band)
    }

    @Test fun lanePackingNoOverlapAndStable() {
        val w = world(
            sit("c", DioGrammar.HAPPENING, t(9), t(9)),
            sit("a", DioGrammar.SETTLED, t(1), t(3)),
            sit("b", DioGrammar.SETTLED, t(2), t(4)),
            sit("d", DioGrammar.SETTLED, t(5), t(6)),
            sit("e", DioGrammar.SETTLED, t(5), t(7)),
        )
        val s = spec(w)
        val set = s.settled.associateBy { it.id }
        assertEquals(0, set.getValue("a").lane); assertEquals(1, set.getValue("b").lane)
        assertEquals(0, set.getValue("d").lane); assertEquals(1, set.getValue("e").lane)
        for (band in DialBand.values()) for (lane in 0..3) {
            val arcs = s.arcs.filter { it.band == band && it.lane == lane }.sortedBy { it.fromHour }
            arcs.zipWithNext().forEach { (x, y) -> assertTrue(x.toHour < y.fromHour) }
        }
        val reversed = w.copy(situations = w.situations.reversed())
        assertEquals(s, spec(reversed))
    }

    @Test fun fogClippedMergedAndPartiallyObserved() {
        val w = world(
            sit("in", DioGrammar.HAPPENING, t(5), t(5)),
            sit("out", DioGrammar.HAPPENING, t(9), t(9)),
            gaps = listOf(t(5, 0)..t(6, 0), t(5, 30)..t(7, 0), yesterday(22)..t(1, 0), t(20)..t(22), t(14)..t(18)),
        )
        val s = spec(w)
        assertEquals(listOf(0f to 1f, 5f to 7f, 14f to 15f), s.fog.map { it.fromHour to it.toHour })
        val arcs = s.arcs.associateBy { it.id }
        assertTrue(arcs.getValue("in").partiallyObserved)
        assertTrue(arcs.getValue("out").partiallyObserved) // 9..15 reaches the 14..15 fog
        val clear = spec(world(sit("x", DioGrammar.HAPPENING, t(9)), gaps = listOf(t(5)..t(6)))).arcs.single()
        assertFalse(clear.partiallyObserved)
    }

    @Test fun lastLooked() {
        assertEquals(10.5f, spec(world(lastLooked = t(10, 30))).lastLookedHour!!, 0.001f)
        assertNull(spec(world(lastLooked = yesterday(23))).lastLookedHour)
        assertNull(spec(world(lastLooked = null)).lastLookedHour)
    }

    @Test fun unknownNeverDrawnOrCountedAsNeedsYou() {
        val s = spec(world(sit("u", DioGrammar.UNKNOWN, t(9)), sit("n", DioGrammar.NEEDS_ME, t(9))))
        assertEquals(listOf("n"), s.arcs.map { it.id })
        assertEquals("One thing needs you.", s.headline)
        assertTrue(s.subline, s.subline.contains("Riyo couldn't make sense of one thing."))
        val only = spec(world(sit("u", DioGrammar.UNKNOWN, t(9)), sit("u2", DioGrammar.UNKNOWN, t(9))))
        assertTrue(only.arcs.isEmpty())
        assertTrue(only.subline, only.subline.contains("Riyo couldn't make sense of two things."))
        val both = spec(world(sit("u", DioGrammar.UNKNOWN, t(9)), sit("w", DioGrammar.HAPPENING, t(9))))
        assertEquals("One is on its way, and one thing Riyo couldn't make sense of.", both.subline)
        assertEquals("Nothing needs you right now.", only.headline)
    }

    @Test fun headlineNeverCalmOverAGapThatCounts() {
        val s = spec(world(gaps = listOf(t(5, 13)..t(6, 55))))
        assertEquals("A18: the plain count, no verdict and no confession", "0 things on the dial", s.headline)
        assertEquals("", s.subline)
        val busy = spec(world(
            sit("a", DioGrammar.NEEDS_ME, t(8)), sit("b", DioGrammar.NEEDS_ME, t(8)), sit("c", DioGrammar.NEEDS_ME, t(8)),
            sit("w1", DioGrammar.HAPPENING, t(8)), sit("w2", DioGrammar.HAPPENING, t(8)),
            gaps = listOf(t(5, 13)..t(6, 55)),
        ))
        assertEquals("a positive count is always true, never hedged", "Three things need you.", busy.headline)
        assertTrue(busy.subline, busy.subline.contains("Two are on their way"))
        assertFalse(busy.subline.contains("couldn't see"))
    }

    @Test fun holdBack_24hAfterAGap_thenTheCalmHeadlineReturns() {
        assertEquals("0 things on the dial", spec(world(gaps = listOf(yesterday(20)..yesterday(22)))).headline)       // ended 17 h ago
        val exactly24 = spec(world(gaps = listOf(t(14, 0)..t(15, 0))), at = t(15, 0) + 24 * 3_600_000L)
        assertEquals("exactly 24 h after it ended: still held", "0 things on the dial", exactly24.headline)
        val after = spec(world(gaps = listOf(t(14, 0)..t(15, 0))), at = t(15, 0) + 24 * 3_600_000L + 1)
        assertEquals("Nothing needs you right now.", after.headline)
    }

    @Test fun fogFromYesterdayOnlyDoesNotCountAsFogToday() {
        assertEquals("Nothing needs you right now.", spec(world(gaps = listOf(yesterday(2)..yesterday(4)))).headline)
    }

    @Test fun springForwardDayIsWallClock() {
        // 2026-03-08 America/New_York: 02:00 -> 03:00. Day is 23 hours long, dial still 0..24 wall clock.
        val n = ms(ny, 2026, 3, 8, 15, 0)
        val s = DialModel.project(world(sit("a", DioGrammar.HAPPENING, ms(ny, 2026, 3, 8, 1, 30))), n, ny)
        assertEquals(ms(ny, 2026, 3, 8, 0, 0), s.dayStartMillis)
        assertEquals(15f, s.nowHour, 0.001f)
        assertEquals(1.5f, s.arcs.single().fromHour, 0.001f); assertEquals(15f, s.arcs.single().toHour, 0.001f)
    }

    @Test fun fallBackDayIsWallClockAndNeverInverted() {
        // 2026-11-01 America/New_York: 02:00 -> 01:00, the 01:xx hour happens twice.
        val n = ms(ny, 2026, 11, 1, 15, 0)
        val first = LocalDateTime.of(2026, 11, 1, 1, 30).atZone(ny).withEarlierOffsetAtOverlap().toInstant().toEpochMilli()
        val second = LocalDateTime.of(2026, 11, 1, 1, 10).atZone(ny).withLaterOffsetAtOverlap().toInstant().toEpochMilli()
        val s = DialModel.project(
            world(sit("a", DioGrammar.SETTLED, first, second), sit("b", DioGrammar.HAPPENING, ms(ny, 2026, 11, 1, 0, 30)), gaps = listOf(first..second)),
            n, ny,
        )
        assertEquals(15f, s.nowHour, 0.001f)
        s.arcs.forEach { assertTrue(it.fromHour <= it.toHour); assertTrue(it.toHour < 24f) }
        s.fog.forEach { assertTrue(it.fromHour <= it.toHour) }
        assertEquals(1, s.fog.size)
        assertTrue(s.arcs.first { it.id == "a" }.partiallyObserved)
    }

    @Test fun dueHourOnlyLaterToday() {
        val later = spec(world(sit("a", DioGrammar.NEEDS_ME, t(9), dueAt = t(23, 59)))).arcs.single()
        assertEquals(23f + 59f / 60f, later.dueHour!!, 0.001f)
        assertNull(spec(world(sit("a", DioGrammar.NEEDS_ME, t(9), dueAt = t(12)))).arcs.single().dueHour)
        assertNull(spec(world(sit("a", DioGrammar.NEEDS_ME, t(9), dueAt = ms(utc, 2026, 10, 18, 9)))).arcs.single().dueHour)
        assertNull(spec(world(sit("a", DioGrammar.NEEDS_ME, t(9)))).arcs.single().dueHour)
        assertNull(spec(world(sit("a", DioGrammar.SETTLED, t(9), t(10), dueAt = t(23)))).arcs.single().dueHour)
    }

    @Test fun momentsAreTodayAndContentFree() {
        val stages = listOf(
            DioStage("Ordered", true, false, yesterday(20)),
            DioStage("Shipped", true, false, t(8, 30)),
            DioStage("Out for delivery", true, true, t(12)),
            DioStage("Delivered", false, false, null),
        )
        val a = spec(world(sit("a", DioGrammar.HAPPENING, yesterday(20), t(12), stages = stages, status = "Out for delivery"))).arcs.single()
        assertEquals(listOf(8.5f to "Shipped", 12f to "Out for delivery"), a.moments.map { it.hour to it.label })
        assertTrue(a.aheadMoments.isEmpty())
        assertEquals("Out for delivery", a.statusLine)
        assertEquals("Title a", a.title)
        val ahead = spec(world(sit("m", DioGrammar.HAPPENING, t(9), stages = listOf(DioStage("Boarding", false, false, t(17)))))).arcs.single()
        assertEquals(listOf(17f to "Boarding"), ahead.aheadMoments.map { it.hour to it.label })
    }

    private fun blind(w: DioWorld, since: Long?) = w.copy(blindNow = true, blindSince = since)

    @Test fun neverObservedKeepsInternalFog_butSaysOnlyTheConservativeCount() {
        val s = spec(blind(world(), 0L))
        assertEquals(listOf(0f to 15f), s.fog.map { it.fromHour to it.toHour })     // recorded internally (feeds coverage), never drawn or worded
        assertEquals("0 things on the dial", s.headline)
    }

    @Test fun pausedSinceElevenShowsFogFromElevenToNow() {
        val s = spec(blind(world(gaps = listOf(t(11)..now)), t(11)))
        assertEquals(listOf(11f to 15f), s.fog.map { it.fromHour to it.toHour })
        // no recorded period covering it: the stretch is still added
        val s2 = spec(blind(world(), t(11)))
        assertEquals(listOf(11f to 15f), s2.fog.map { it.fromHour to it.toHour })
    }

    @Test fun observingNormallyHasNoExtraFog() {
        assertTrue(spec(world(sit("a", DioGrammar.NEEDS_ME, t(9)))).fog.isEmpty())
    }

    @Test fun blindCountIsNotHedged_itIsTrue() {
        val w = blind(world(
            sit("a", DioGrammar.NEEDS_ME, t(9)), sit("b", DioGrammar.NEEDS_ME, t(9)),
            sit("c", DioGrammar.NEEDS_ME, t(9)), sit("d", DioGrammar.NEEDS_ME, t(9)),
        ), 0L)
        assertEquals("Four things need you.", spec(w).headline)
        assertEquals("One thing needs you.", spec(blind(world(sit("a", DioGrammar.NEEDS_ME, t(9))), 0L)).headline)
    }

    @Test fun grantedMidDay_isNotDrawnAsFog_andNothingSaysWatchingSince() {
        val s = spec(world().copy(observingSince = t(11, 52)))
        assertTrue("Q2: no pre-grant hatching", s.fog.isEmpty())
        assertEquals("Nothing needs you right now.", s.headline)
        assertEquals("", s.subline)
    }

    @Test fun watchedSinceBeforeTodayAddsNoFog() {
        val s = spec(world().copy(observingSince = yesterday(8)))
        assertTrue(s.fog.isEmpty()); assertEquals("", s.subline); assertEquals("Nothing needs you right now.", s.headline)
    }

    @Test fun unknownStartOfWatching_addsNoFogAndNoSentence() {
        val s = spec(world().copy(observingSince = null))
        assertTrue(s.fog.isEmpty())
        assertEquals("", s.subline)
        assertEquals("", spec(world()).subline)
    }

    @Test fun touchingGapsReadAsOne() {
        val s = spec(world(gaps = listOf(t(8, 50)..t(13, 40), t(14, 30)..t(14, 57), t(14, 57)..t(15, 0))))
        assertEquals(listOf(8f + 50f / 60f, 14.5f), s.fog.map { it.fromHour })
        assertEquals("", s.subline)
        val adjacent = spec(world(gaps = listOf(t(14, 30)..t(14, 56), t(14, 57)..t(15, 0))))
        assertEquals(1, adjacent.fog.size)
    }

    @Test fun midnightAndNoonGaps_areInternalFogOnly_noClockSentence() {
        val s = spec(world(gaps = listOf(t(0)..t(11, 51))))
        assertEquals(listOf(0f to 11f + 51f / 60f), s.fog.map { it.fromHour to it.toHour })
        assertEquals("", s.subline)
        assertFalse(s.headline.contains("couldn't"))
    }

}
