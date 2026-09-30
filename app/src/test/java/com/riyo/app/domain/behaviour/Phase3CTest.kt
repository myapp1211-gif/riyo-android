package com.riyo.app.domain.behaviour

import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Phase 3C: measurable goals and experiments, conservative results, explicit-feedback learning, the hold policy. */
class Phase3CTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 9, 30)
    private fun at(h: Int, m: Int = 0, d: LocalDate = today) = ZonedDateTime.of(d.atTime(h, m), zone).toInstant().toEpochMilli()

    private fun hours(vararg pairs: Pair<Int, Int>) = MutableList(24) { 0 }.also { l -> pairs.forEach { (h, v) -> l[h] = v } }
    private fun rollup(d: LocalDate, checks21: Int, late: Long = 0, switches10: Int = 0, longest: Long = 0) = DayRollup(
        d, 50, 60, 20, 10, 30, 5, 1, longest * 60_000, 9, 2, 6, emptyMap(), null, null, null, null, late * 60_000,
        null, null, null, null, hours(21 to 30), hours(21 to checks21), hours(21 to checks21), hours(), hours(10 to switches10), null, null,
    )
    private fun day(d: LocalDate, checks21: Int, screen: Long = 300, complete: Boolean = true, apps: Map<String, Int> = mapOf("wa" to 20), late: Long = 0) =
        DayData(d, complete, rollup(d, checks21, late), screen, apps)

    private val evening = MetricSpec(MetricKind.CHECKS_IN_WINDOW, 21, 22)

    // ---------------------------------------------------------------- metrics

    @Test fun metricsReadRollupsAndWindowsCanWrapMidnight() {
        assertEquals(12.0, MetricValues.value(evening, day(today, 12))!!, 0.0)
        assertEquals(listOf(23, 0, 1), MetricSpec(MetricKind.CHECKS_IN_WINDOW, 23, 2).hours)
        assertEquals(20.0, MetricValues.value(MetricSpec(MetricKind.APP_SESSIONS, packageName = "wa"), day(today, 1))!!, 0.0)
        assertEquals(300.0, MetricValues.value(MetricSpec(MetricKind.SCREEN_TIME), day(today, 1))!!, 0.0)
        // Not measured that day → null, never zero.
        assertNull(MetricValues.value(MetricSpec(MetricKind.LINKED_IN_WINDOW, 21, 22), day(today, 1)))
        assertNull(MetricValues.value(evening, DayData(today, true, null, 100, emptyMap())))
    }

    @Test fun metricSpecRoundTrips() {
        val m = MetricSpec(MetricKind.APP_SESSIONS, null, null, "com.whatsapp")
        assertEquals(m, MetricSpec.decode(m.encode()))
        assertEquals(evening, MetricSpec.decode(evening.encode()))
        assertEquals("estimated phone checks, 9–10 PM", evening.describe())
    }

    // ---------------------------------------------------------------- baseline

    private val start = today
    private fun history(values: List<Int>) = values.mapIndexed { i, v -> day(start.minusDays(i + 1L), v) }

    @Test fun baselineIsYourOwnRecentDays() {
        val b = ExperimentMath.baseline(evening, history(listOf(14, 12, 16, 14, 13, 15, 14)) + day(start.minusDays(20), 99, complete = false), start)!!
        assertEquals(14.0, b.median, 0.0)
        assertEquals(7, b.days)                                                      // partial day ignored
        assertEquals(13.5, b.low, 0.0); assertEquals(14.5, b.high, 0.0)
    }

    @Test fun insufficientBaseline() {
        assertNull(ExperimentMath.baseline(evening, emptyList(), start))
        assertEquals(Confidence.INSUFFICIENT_DATA, ExperimentMath.confidence(7, 3))
        assertEquals(Confidence.INSUFFICIENT_DATA, ExperimentMath.confidence(2, 14))
        assertEquals(Confidence.LOW, ExperimentMath.confidence(4, 7))
        assertEquals(Confidence.MEDIUM, ExperimentMath.confidence(7, 7))
        assertEquals(Confidence.HIGH, ExperimentMath.confidence(10, 14))
    }

    // ---------------------------------------------------------------- before / after

    private fun experiment(baseline: MetricBaseline?, result: ExperimentResult? = null, intervention: Intervention = Intervention.SELF_DIRECTED,
                           status: ExperimentStatus = ExperimentStatus.ACTIVE, approved: Long? = 1, metric: MetricSpec = evening) =
        Experiment(1, null, ExperimentType.EVENING_CHECKS, "Fewer checks, 9–10 PM", "h", intervention, metric, 8.0, 7, start, status,
            baseline, 300.0, approved, result, createdAt = 1)

    @Test fun beforeAfterIsDescribedConservatively() {
        val days = history(listOf(14, 12, 16, 14, 13, 15, 14)) + (0 until 7).map { day(start.plusDays(it.toLong()), 8, screen = 262) }
        val b = ExperimentMath.baseline(evening, days, start)!!
        val r = ExperimentMath.result(evening, b, ExperimentMath.screenBaseline(days, start), days, start, start.plusDays(6))!!
        assertEquals(8.0, r.value, 0.0); assertEquals(7, r.days)
        assertEquals(Change.LOWER, r.change)
        assertEquals("-43%", ExperimentText.percent(r))
        assertEquals(Confidence.MEDIUM, r.confidence)
        assertEquals(38L, r.lessScreenMin)
        val line = ExperimentText.resultLine(experiment(b, r), r)
        assertEquals("Your estimated phone checks, 9–10 PM were lower during the experiment: 8 checks a day on average, against your usual 14 checks.", line)
        assertEquals("The change coincided with the experiment.", ExperimentText.coincided(r))
        assertEquals("38m less phone use a day than your baseline.", ExperimentText.lessScreen(r))
    }

    @Test fun withinTheUsualRangeIsAboutTheSameAndNeverCoincides() {
        val days = history(listOf(14, 12, 16, 14, 13, 15, 14)) + (0 until 3).map { day(start.plusDays(it.toLong()), 14) }
        val b = ExperimentMath.baseline(evening, days, start)!!
        val r = ExperimentMath.result(evening, b, null, days, start, start.plusDays(6))!!
        assertEquals(Change.ABOUT_THE_SAME, r.change)
        assertNull(ExperimentText.coincided(r))
        assertTrue(ExperimentText.resultLine(experiment(b, r), r).contains("about the same"))
    }

    @Test fun lowConfidenceNeverSaysCoincided() {
        val days = history(listOf(14, 12, 16, 14, 13, 15, 14)) + (0 until 3).map { day(start.plusDays(it.toLong()), 2) }
        val r = ExperimentMath.result(evening, ExperimentMath.baseline(evening, days, start), null, days, start, start.plusDays(6))!!
        assertEquals(Change.LOWER, r.change); assertEquals(Confidence.LOW, r.confidence)
        assertNull(ExperimentText.coincided(r))
    }

    @Test fun noMeasuredDaysMeansNoResult() {
        assertNull(ExperimentMath.result(evening, null, null, listOf(day(start, 5, complete = false)), start, start.plusDays(6)))
    }

    @Test fun resultWordsNeverJudgeOrClaimCause() {
        val days = history(listOf(14, 12, 16, 14, 13, 15, 14)) + (0 until 7).map { day(start.plusDays(it.toLong()), 8, screen = 250) }
        val b = ExperimentMath.baseline(evening, days, start)!!
        val r = ExperimentMath.result(evening, b, ExperimentMath.screenBaseline(days, start), days, start, start.plusDays(6))!!
        val words = listOfNotNull(ExperimentText.resultLine(experiment(b, r), r), ExperimentText.coincided(r), ExperimentText.lessScreen(r)) +
            Intervention.entries.map { it.description } + ExperimentType.entries.map { it.label }
        words.forEach { w ->
            val l = w.lowercase()
            SrioText.JUDGING.forEach { j -> assertFalse("\"$w\" judges", l.contains(Regex("\\b$j\\b"))) }
            listOf("caused", "because of riyo", "saved", "reclaimed", "you wasted", "exceeded").forEach { assertFalse("\"$w\" says $it", l.contains(it)) }
        }
    }

    // ---------------------------------------------------------------- goals

    @Test fun goalsAreMeasuredFromRecentDays() {
        val g = Goal(1, "Fewer evening checks", evening, MetricBaseline(14.0, 13.0, 15.0, 7), 8.0, start, null, GoalStatus.ACTIVE, 1)
        val days = history(listOf(14, 14, 14)) + listOf(day(start, 10), day(start.plusDays(1), 6))
        val (cur, n) = Goals.current(g, days)!!
        assertEquals(8.0, cur, 0.0); assertEquals(2, n)
        assertTrue(Goals.met(g, cur))
        assertEquals(1f, Goals.progress(g, cur), 0f)
        assertEquals(0.5f, Goals.progress(g, 11.0), 0f)
        assertNull(Goals.current(g, history(listOf(14))))                       // nothing since it started
        val longer = g.copy(metric = MetricSpec(MetricKind.LONGEST_STRETCH), target = 60.0)
        assertFalse(Goals.met(longer, 40.0)); assertTrue(Goals.met(longer, 60.0))
    }

    // ---------------------------------------------------------------- suggestions & learning

    private fun pattern(type: PatternType, conf: Confidence, start: Int? = 20, end: Int? = 22, pkg: String? = null) =
        BehaviourPattern(type, DayType.WEEKDAY, start, end, PatternEvidence(5, 6, 12, 8, 10, "m", "r", pkg), conf, today.minusDays(1))

    @Test fun suggestionsNeedEvidenceWithMediumConfidence() {
        val s = Suggestions.from(listOf(pattern(PatternType.TIME_WINDOW_CHECKING, Confidence.LOW), pattern(PatternType.LATE_NIGHT_USE, Confidence.MEDIUM, 23, 5)),
            SuggestionMemory(), emptyList(), 0)
        assertEquals(listOf(ExperimentType.SLEEP), s.map { it.type })
        assertTrue(s.single().noticed.contains("5 of your last 6 weekdays"))
        assertTrue(Suggestions.from(emptyList(), SuggestionMemory(), emptyList(), 0).isEmpty())
        // Weekday/weekend difference is descriptive only: never turned into a suggestion.
        assertTrue(Suggestions.from(listOf(pattern(PatternType.WEEKDAY_WEEKEND_DIFFERENCE, Confidence.HIGH)), SuggestionMemory(), emptyList(), 0).isEmpty())
    }

    @Test fun repeatedRejectionStopsATypeAndNotNowHidesIt() {
        val p = listOf(pattern(PatternType.TIME_WINDOW_CHECKING, Confidence.HIGH))
        val key = Suggestions.from(p, SuggestionMemory(), emptyList(), 0).single().key
        assertTrue(Suggestions.from(p, SuggestionMemory(hidden = mapOf(key to 100)), emptyList(), 50).isEmpty())
        assertEquals(1, Suggestions.from(p, SuggestionMemory(hidden = mapOf(key to 100)), emptyList(), 150).size)
        assertEquals(1, Suggestions.from(p, SuggestionMemory(declined = mapOf(ExperimentType.EVENING_CHECKS to 1)), emptyList(), 0).size)
        assertTrue(Suggestions.from(p, SuggestionMemory(declined = mapOf(ExperimentType.EVENING_CHECKS to 2)), emptyList(), 0).isEmpty())
    }

    @Test fun acceptedAndUsefulTypesComeFirst() {
        val p = listOf(pattern(PatternType.LATE_NIGHT_USE, Confidence.HIGH, 23, 5), pattern(PatternType.TIME_WINDOW_CHECKING, Confidence.HIGH))
        assertEquals(ExperimentType.SLEEP, Suggestions.from(p, SuggestionMemory(), emptyList(), 0).first().type)
        val learned = SuggestionMemory(accepted = mapOf(ExperimentType.EVENING_CHECKS to 2), useful = mapOf(ExperimentType.EVENING_CHECKS to 1))
        assertEquals(ExperimentType.EVENING_CHECKS, Suggestions.from(p, learned, emptyList(), 0).first().type)
        val notUseful = SuggestionMemory(accepted = mapOf(ExperimentType.SLEEP to 1), notUseful = mapOf(ExperimentType.SLEEP to 2))
        assertEquals(ExperimentType.EVENING_CHECKS, Suggestions.from(p, notUseful, emptyList(), 0).first().type)
    }

    @Test fun aRunningExperimentIsNotSuggestedAgain() {
        val p = listOf(pattern(PatternType.TIME_WINDOW_CHECKING, Confidence.HIGH))
        val running = experiment(null, metric = MetricSpec(MetricKind.CHECKS_IN_WINDOW, 20, 22))
        assertTrue(Suggestions.from(p, SuggestionMemory(), listOf(running), 0).isEmpty())
    }

    // ---------------------------------------------------------------- the hold intervention

    private val hold = experiment(null, intervention = Intervention.HOLD_LOW_PRIORITY)

    @Test fun holdsOnlyLowPriorityInAnApprovedActiveWindow() {
        val in21 = at(21, 20)
        assertEquals(40 * 60_000L, HoldPolicy.holdFor(PriorityLevel.LOW, false, true, listOf(hold), in21, zone))
        assertNotNull(HoldPolicy.holdFor(PriorityLevel.NOISE, false, true, listOf(hold), in21, zone))
        assertNull(HoldPolicy.holdFor(PriorityLevel.NORMAL, false, true, listOf(hold), in21, zone))
        assertNull(HoldPolicy.holdFor(PriorityLevel.IMPORTANT, false, true, listOf(hold), in21, zone))
        assertNull(HoldPolicy.holdFor(PriorityLevel.LOW, true, true, listOf(hold), in21, zone))            // protected
        assertNull(HoldPolicy.holdFor(PriorityLevel.LOW, false, false, listOf(hold), in21, zone))          // preference off
        assertNull(HoldPolicy.holdFor(PriorityLevel.LOW, false, true, listOf(hold), at(20, 59), zone))     // outside the window
        assertNull(HoldPolicy.holdFor(PriorityLevel.LOW, false, true, listOf(hold.copy(approvedAt = null)), in21, zone))
        assertNull(HoldPolicy.holdFor(PriorityLevel.LOW, false, true, listOf(hold.copy(status = ExperimentStatus.STOPPED)), in21, zone))
        assertNull(HoldPolicy.holdFor(PriorityLevel.LOW, false, true, listOf(experiment(null)), in21, zone))  // self-directed: never
        assertNull(HoldPolicy.holdFor(PriorityLevel.LOW, false, true, listOf(hold), at(21, 20, start.plusDays(7)), zone))  // after its last day
    }

    @Test fun holdAcrossMidnightEndsWithTheWindow() {
        val night = hold.copy(metric = MetricSpec(MetricKind.CHECKS_IN_WINDOW, 23, 1))
        assertEquals(90 * 60_000L, HoldPolicy.holdFor(PriorityLevel.LOW, false, true, listOf(night), at(23, 30), zone))
    }

    @Test fun protectedNotificationsAreNeverHeld() {
        fun n(type: EventType? = null, pinned: Boolean = false) = Fixtures.note(level = PriorityLevel.LOW, pinned = pinned, event = type?.let { Fixtures.event(it) })
        assertTrue(HoldProtection.isProtected(n(EventType.OTP), null))
        assertTrue(HoldProtection.isProtected(n(EventType.DEBIT), null))
        assertTrue(HoldProtection.isProtected(n(EventType.SUSPICIOUS), null))
        assertTrue(HoldProtection.isProtected(n(pinned = true), null))
        assertTrue(HoldProtection.isProtected(n(), "call")); assertTrue(HoldProtection.isProtected(n(), "alarm"))
        assertFalse(HoldProtection.isProtected(n(), "promo"))
    }

    // ---------------------------------------------------------------- privacy

    @Test fun experimentDataHoldsNoContent() {
        val s = Suggestions.from(listOf(pattern(PatternType.REPEATED_SHORT_SESSIONS, Confidence.HIGH, null, null, "com.whatsapp")),
            SuggestionMemory(), emptyList(), 0) { "WhatsApp" }.single()
        assertEquals("Fewer repeated opens of WhatsApp", s.title)
        assertEquals("APP_SESSIONS|||com.whatsapp", s.metric.encode())                  // what is stored: a metric and a package, nothing else
        listOf(s.title, s.noticed, s.hypothesis).forEach { assertFalse(it.contains(Regex("\\d{5,}"))) }
    }
}
