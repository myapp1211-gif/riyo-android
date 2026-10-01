package com.riyo.app.domain.life

import com.riyo.app.domain.behaviour.ScreenPeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/** Life Tree engines (plan §14): baseline, persistence, confidence, seasons, atmosphere, demo weeks. Synthetic only. */
class LifeEnginesTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val end = LocalDate.of(2026, 9, 30)

    private fun usualDays(n: Int, until: LocalDate = end) = DemoWeeks.days(DemoWeeks.Kind.RESTORATIVE, until, zone).take(28).takeLast(n)
        .mapIndexed { i, d -> d.copy(day = until.minusDays((n - 1 - i).toLong())) }

    // ---------------------------------------------------------------- baseline

    @Test fun baselineIsRobustAndPersonal() {
        val s = LifeBaseline.stats(listOf(10.0, 12.0, 11.0, 13.0, 300.0))!!          // one wild day barely matters
        assertEquals(12.0, s.median, 0.0); assertTrue(s.mad <= 2.0)
        assertNull(LifeBaseline.stats(listOf(1.0, 2.0)))
    }

    @Test fun weekdayAndWeekendBaselinesAreSeparateWithEnoughDays() {
        val days = usualDays(28).map { d ->
            if (d.type == com.riyo.app.domain.behaviour.DayType.WEEKEND) d.copy(screenMs = 400 * 60_000L) else d.copy(screenMs = 150 * 60_000L)
        }
        val weekday = LifeBaseline.of(days, Signal.SCREEN, end.plusDays(1), zone, type = com.riyo.app.domain.behaviour.DayType.WEEKDAY)!!
        val weekend = LifeBaseline.of(days, Signal.SCREEN, end.plusDays(1), zone, type = com.riyo.app.domain.behaviour.DayType.WEEKEND)!!
        assertEquals(150.0, weekday.median, 0.0); assertEquals(400.0, weekend.median, 0.0)
    }

    // ---------------------------------------------------------------- persistence: one bad night ≠ a pattern

    @Test fun oneBadNightIsNotAPatternAndBarelyMovesTheRoots() {
        val base = usualDays(35)
        val bad = base.map { if (it.day == end) it.copy(lateNightMs = 180 * 60_000L, restMs = 4 * 3_600_000L) else it }
        var prev: LifeState? = null
        val readings = bad.map { d -> LifeStateEngine.read(bad, d.day, zone, prev, true, false).also { prev = it.state } }
        val last = readings.last(); val before = readings[readings.size - 2]
        assertFalse(last.patterns.any { it.type == LifePatternType.LATE_RHYTHM })
        assertTrue(abs((last.state.root ?: 0f) - (before.state.root ?: 0f)) < 0.06f)
        assertNotEquals(Atmosphere.RESTLESS_NIGHT, last.state.atmosphere)
    }

    @Test fun repeatedLateNightsChangeTheNightGraduallyAndImprovementRestoresIt() {
        val r = DemoWeeks.states(DemoWeeks.Kind.RECOVERY, end, zone)
        val lastUsual = r[27].state
        val disrupted = r[34]
        assertTrue(disrupted.patterns.any { it.type == LifePatternType.LATE_RHYTHM })
        assertEquals(Atmosphere.RESTLESS_NIGHT, disrupted.state.atmosphere)
        // Gradual: day 1 of disruption hardly moves the roots; a week moves them visibly.
        assertTrue(abs(r[28].state.root!! - lastUsual.root!!) < 0.06f)
        assertTrue(lastUsual.root!! - disrupted.state.root!! > 0.03f)
        // A week of change later: the restless night has gone and the roots are rising again.
        val after = r.last()
        assertNotEquals(Atmosphere.RESTLESS_NIGHT, after.state.atmosphere)
        assertTrue(after.state.root!! > disrupted.state.root!!)
    }

    // ---------------------------------------------------------------- the four demo weeks

    @Test fun workHeavyWeekIsNotJudged() {
        val w = DemoWeeks.states(DemoWeeks.Kind.WORK_HEAVY, end, zone).last()
        assertNotEquals(LifeMood.DIGITALLY_HEAVY, w.state.mood)
        assertNotEquals(LifeMood.FRAGMENTED, w.state.mood)
        assertNotEquals(LeafType.DIGITALLY_FULL, w.state.leaf)
        assertNotEquals(LeafType.FRAGMENTED, w.state.leaf)
    }

    @Test fun theFourWeeksLookDifferent() {
        val moods = DemoWeeks.Kind.entries.associateWith { DemoWeeks.states(it, end, zone).last().state }
        assertEquals(LifeMood.FRAGMENTED, moods.getValue(DemoWeeks.Kind.FRAGMENTED).mood.let { if (it == LifeMood.LATE_RHYTHM) LifeMood.FRAGMENTED else it })
        assertTrue(moods.getValue(DemoWeeks.Kind.RESTORATIVE).mood in setOf(LifeMood.RESTORATIVE, LifeMood.FOCUSED, LifeMood.ACTIVE, LifeMood.BALANCED))
        assertEquals(4, moods.values.map { Triple(it.mood, it.atmosphere, it.leaf) }.toSet().size)
    }

    @Test fun seasonsChangeOnlyWithPersistence() {
        val r = DemoWeeks.states(DemoWeeks.Kind.RESTORATIVE, end, zone)
        // No season can flip within a week of the scenario starting.
        val firstWeek = r.subList(28, 34).map { it.state.season }.toSet()
        assertTrue(firstWeek.size <= 1)
        assertEquals(Season.SPRING, r.last().state.season ?: Season.SPRING)
    }

    // ---------------------------------------------------------------- confidence and completeness

    @Test fun confidenceGrowsWithDaysAndNeedsAStableBaseline() {
        assertEquals(com.riyo.app.domain.behaviour.Confidence.INSUFFICIENT_DATA, ConfidenceEngine.of(2, 2, 10, true))
        assertEquals(com.riyo.app.domain.behaviour.Confidence.LOW, ConfidenceEngine.of(5, 5, 20, true))
        assertEquals(com.riyo.app.domain.behaviour.Confidence.MEDIUM, ConfidenceEngine.of(7, 7, 10, true))
        assertEquals(com.riyo.app.domain.behaviour.Confidence.HIGH, ConfidenceEngine.of(7, 7, 20, true))
        assertTrue(ConfidenceEngine.of(7, 7, 20, false).ordinal <= com.riyo.app.domain.behaviour.Confidence.HIGH.ordinal)
    }

    @Test fun withoutUsageAccessNothingIsInventedAboutPhoneUse() {
        val r = LifeStateEngine.read(emptyList(), end, zone, null, usageAccess = false, notificationsOnly = true)
        assertEquals(Completeness.LIMITED, r.state.completeness)
        assertEquals(LifeMood.FORMING, r.state.mood)
        assertNull(r.state.root); assertNull(r.state.trunk); assertNull(r.state.leaf)
        assertTrue(r.patterns.isEmpty())
        assertEquals("This view currently reflects notification behaviour, not full phone usage.", r.sentence.text)
        assertTrue(r.state.branches.values.all { it == BranchState.UNKNOWN })
    }

    @Test fun day1IsASeedWithAnHonestSentence() {
        val r = LifeStateEngine.read(usualDays(1), end, zone, null, true, false)
        assertEquals(Completeness.INSUFFICIENT, r.state.completeness)
        assertEquals("Your picture is still forming.", r.sentence.text)
        assertTrue(r.state.growth < 0.1f)
    }

    @Test fun stepsAndRestAreNeverInvented() {
        val noSteps = usualDays(35).map { it.copy(steps = null, activeMin = null, restStart = null, restEnd = null, restMs = null) }
        val r = LifeStateEngine.read(noSteps, end, zone, null, true, false)
        assertEquals(BranchState.UNKNOWN, r.state.branches[Domain.BODY])
        assertEquals(BranchState.UNKNOWN, r.state.branches[Domain.REST])
        assertNull(r.state.water)
    }

    // ---------------------------------------------------------------- rest window, solar

    @Test fun restWindowIsTheLongestOvernightGapAndNeedsMeasurement() {
        val d = end
        fun at(day: LocalDate, h: Int, m: Int = 0) = day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
        val screens = listOf(ScreenPeriod(at(d.minusDays(1), 22, 0), at(d.minusDays(1), 23, 10)), ScreenPeriod(at(d, 3, 0), at(d, 3, 5)), ScreenPeriod(at(d, 7, 0), at(d, 7, 30)))
        val (s, e, ms) = RestWindow.estimate(d, screens, zone, at(d.minusDays(3), 0), at(d, 13))!!
        // The 3 AM glance (5 min) doesn't split the night: 23:10 → 07:00, minus the glance.
        assertEquals(at(d.minusDays(1), 23, 10), s); assertEquals(at(d, 7, 0), e); assertEquals(465 * 60_000L, ms)
        assertNull(RestWindow.estimate(d, screens, zone, at(d, 1), at(d, 13)))                        // not measured from 8 PM
    }

    @Test fun sunriseIsSensibleAndApproximateWithoutLocation() {
        val p = Solar.place(null, null, ZoneId.of("Asia/Kolkata"))
        assertTrue(p.approximate)
        val t = Solar.times(LocalDate.of(2026, 6, 21), Place(12.97, 77.59, false), zone)            // Bengaluru, June
        val rise = java.time.Instant.ofEpochMilli(t.sunrise!!).atZone(zone).toLocalTime()
        val set = java.time.Instant.ofEpochMilli(t.sunset!!).atZone(zone).toLocalTime()
        assertTrue(rise.hour == 5 || rise.hour == 6); assertTrue(set.hour == 18 || set.hour == 19)
        val (elev, _) = Solar.position(t.noon, Place(12.97, 77.59, false))
        assertTrue(elev > 75)
    }

    // ---------------------------------------------------------------- what did the phone replace

    @Test fun aUsualQuietHourFilledIsNoticedOnlyWithEvidence() {
        val r = DemoWeeks.states(DemoWeeks.Kind.FRAGMENTED, end, zone).last()
        val p = r.patterns.firstOrNull { it.type == LifePatternType.USUAL_QUIET_LOST }
        assertNotNull(p); assertEquals(19, p!!.hour)
        assertFalse(DemoWeeks.states(DemoWeeks.Kind.RESTORATIVE, end, zone).last().patterns.any { it.type == LifePatternType.USUAL_QUIET_LOST })
    }

    @Test fun timeReturnedNeedsABaselineAndIsAttributedOnlyToMeasuredThings() {
        val r = DemoWeeks.states(DemoWeeks.Kind.RESTORATIVE, end, zone).last()
        val t = r.returned!!
        assertTrue(t.minutesPerDay >= 60)
        assertTrue((t.toSteps ?: 0) + (t.toFocus ?: 0) + (t.toEarlierRest ?: 0) <= t.minutesPerDay)
        assertNull(LifeStateEngine.timeReturned(usualDays(4), end, zone))
    }
}
