package com.riyo.app.domain.behaviour

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Phase 3B: rollups, patterns with confidence, explainable insights and the profile. Synthetic data only. */
class Phase3BTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 9, 30)                   // a Wednesday
    private fun at(h: Int, m: Int = 0, s: Int = 0, d: LocalDate = today) = ZonedDateTime.of(d.atTime(h, m, s), zone).toInstant().toEpochMilli()
    private fun ses(pkg: String, h: Int, m: Int, sec: Int, d: LocalDate = today) = UsageSession(pkg, at(h, m, d = d), at(h, m, d = d) + sec * 1000L)
    private fun roll(sessions: List<UsageSession>, notifications: List<NotificationMark>? = null, screens: List<ScreenPeriod> = emptyList(),
                     unlocks: List<Long> = emptyList(), modes: List<ModePeriod>? = null, d: LocalDate = today) =
        Rollups.compute(d, zone, sessions, unlocks, screens, notifications, modes)

    // ---------------------------------------------------------------- notifications → interaction

    @Test fun notificationFollowedByOpeningThatAppIsLinked() {
        val r = roll(listOf(ses("wa", 22, 5, 72)), listOf(NotificationMark("wa", "p:wa:asha", at(22, 4))))
        assertEquals(1, r.linked); assertEquals(1, r.bursts); assertEquals(1, r.respondedBursts)
        assertEquals(1.0, r.responseRate!!, 0.0)
        assertEquals(1, r.hourLinked!![22])
    }

    @Test fun notificationWithNoInteractionIsNotLinked() {
        val r = roll(listOf(ses("wa", 22, 30, 60), ses("chrome", 22, 5, 60)), listOf(NotificationMark("wa", "p:wa:asha", at(22, 4))))
        assertEquals(0, r.linked); assertEquals(1, r.bursts); assertEquals(0, r.respondedBursts)
    }

    @Test fun manyMessagesFromOneConversationAreOneBurst() {
        val marks = (0 until 5).map { NotificationMark("wa", "p:wa:asha", at(21, it)) } + NotificationMark("wa", "p:wa:ravi", at(21, 2)) +
            NotificationMark("wa", "p:wa:asha", at(23))                                             // same thread, an hour later: a new burst
        val r = roll(listOf(ses("wa", 21, 5, 60)), marks)
        assertEquals(3, r.bursts); assertEquals(7, r.burstNotifications)
        assertEquals(1, r.linked)                                                                   // one open, counted once
        assertEquals(1, r.respondedBursts)                                                          // Asha (ended 9:04); Ravi's ended 9:02, 3 min before
    }

    @Test fun analysisOffMeansNotMeasuredNotZero() {
        val r = roll(listOf(ses("wa", 22, 5, 60)), notifications = null)
        assertNull(r.linked); assertNull(r.bursts); assertNull(r.responseRate); assertNull(r.hourLinked)
    }

    // ---------------------------------------------------------------- checking, repeated, long

    @Test fun repeatedShortSessionsFollowTheConfigurableThresholds() {
        val s = listOf(ses("wa", 21, 0, 42), ses("wa", 21, 2, 18), ses("wa", 21, 4, 31), ses("wa", 21, 6, 12),   // a run of 4
            ses("wa", 23, 0, 20), ses("wa", 23, 20, 20), ses("wa", 23, 40, 20))                                   // too far apart
        val r = roll(s)
        assertEquals(1, r.repeatedRuns); assertEquals(4, r.repeatedSessions); assertEquals(mapOf("wa" to 1), r.repeatedApps)
        val strict = Rollups.repeatedRuns(s, BehaviourThresholds(repeatedMinSessions = 5))
        assertTrue(strict.isEmpty())
        val loose = Rollups.repeatedRuns(s, BehaviourThresholds(repeatedMaxGapMs = 30 * 60_000L))
        assertEquals(2, loose.size)
    }

    @Test fun aLongSessionBreaksARunAndIsTheLongestStretch() {
        val s = listOf(ses("wa", 9, 0, 20), ses("wa", 9, 1, 20), ses("wa", 9, 2, 40 * 60), ses("wa", 9, 45, 20))
        val r = roll(s)
        assertEquals(0, r.repeatedRuns)
        assertEquals(40 * 60_000L, r.longestMs); assertEquals(9, r.longestHour)
    }

    @Test fun estimatedChecksIgnoreBlips() {
        val screens = listOf(ScreenPeriod(at(9), at(9, 0, 1)), ScreenPeriod(at(10), at(10, 0, 30)), ScreenPeriod(at(21), at(21, 5)))
        val r = roll(emptyList(), screens = screens, unlocks = listOf(at(10, 0, 2)))
        assertEquals(2, r.checks)
        assertEquals(1, r.hourChecks[10]); assertEquals(1, r.hourChecks[21]); assertEquals(0, r.hourChecks[9])
        assertNull(roll(emptyList()).checks)                                                         // no screen data: not measured
    }

    // ---------------------------------------------------------------- switching

    @Test fun contextSwitchesBackAndForthAndHighSwitchHours() {
        val s = (0 until 24).map { ses(if (it % 2 == 0) "chrome" else "wa", 10, it * 2, 60) } + ses("yt", 15, 0, 600)
        val r = roll(s, screens = listOf(ScreenPeriod(at(10), at(11)), ScreenPeriod(at(15), at(15, 11))))
        assertEquals(23, r.switches)
        assertEquals(22, r.backAndForth)
        assertEquals(1, r.highSwitchHours)
        assertEquals(23, r.hourSwitches[10])
    }

    // ---------------------------------------------------------------- time of day

    @Test fun hourVectorsAggregateByClockHour() {
        val r = roll(listOf(UsageSession("wa", at(20, 30), at(21, 30)), ses("x", 23, 30, 30 * 60)), unlocks = listOf(at(20, 31), at(23, 31)))
        assertEquals(30, r.hourScreenMin[20]); assertEquals(30, r.hourScreenMin[21]); assertEquals(30, r.hourScreenMin[23])
        assertEquals(1, r.hourUnlocks[20]); assertEquals(1, r.hourUnlocks[23])
        assertEquals(30 * 60_000L, r.lateNightMs)
        assertEquals(90, r.screenMin)
    }

    // ---------------------------------------------------------------- focus

    @Test fun focusInterruptionsAreCountedInsideFocusPeriodsOnly() {
        val modes = listOf(ModePeriod("NORMAL", at(0), at(9)), ModePeriod("FOCUS", at(9), at(10, 30)), ModePeriod("NORMAL", at(10, 30), at(23)))
        val screens = listOf(ScreenPeriod(at(9, 10), at(9, 12)), ScreenPeriod(at(9, 40), at(9, 41)), ScreenPeriod(at(11), at(11, 5)))
        val s = listOf(ses("docs", 9, 10, 60), ses("wa", 9, 11, 40), ses("wa", 11, 0, 60))
        val r = roll(s, listOf(NotificationMark("wa", "p:wa:asha", at(9, 10, 30))), screens, modes = modes)
        assertEquals(90 * 60_000L, r.focusMs)
        assertEquals(2, r.focusChecks); assertEquals(1, r.focusSwitches); assertEquals(1, r.focusLinked)
        assertNull(roll(s, modes = null).focusMs)                                                   // no mode history: not measured
    }

    // ---------------------------------------------------------------- history, baseline, patterns

    private fun weekdays(n: Int): List<LocalDate> = generateSequence(today.minusDays(1)) { it.minusDays(1) }
        .filter { DayType.of(it) == DayType.WEEKDAY }.take(n).toList()

    /** A day with [evening] estimated checks between 8 and 10 PM (and a few in the morning). */
    private fun day(d: LocalDate, evening: Int, lateMin: Int = 0): DayRollup {
        val screens = (0 until evening).map { ScreenPeriod(at(20, d = d) + it * 240_000L, at(20, d = d) + it * 240_000L + 30_000) } +
            (0 until 2).map { ScreenPeriod(at(9, it * 10, d = d), at(9, it * 10, 30, d = d)) }
        val s = if (lateMin > 0) listOf(UsageSession("yt", at(23, 0, d = d), at(23, 0, d = d) + lateMin * 60_000L)) else emptyList()
        return roll(s, screens = screens, d = d)
    }

    private fun history(rollups: List<DayRollup>) = BehaviourHistory.of(rollups, rollups.map { it.day }.toSet(), today)

    @Test fun insufficientBaselineMeansNoPatternsAndNoComparisons() {
        val h = history(weekdays(4).map { day(it, 8) })
        assertFalse(h.enough)
        assertTrue(PatternEngine.detect(h).isEmpty())
        assertTrue(InsightEngine.todayVsUsual(TodayBehaviour(day(today, 20), 23, true), h).isEmpty())
        assertEquals(Confidence.INSUFFICIENT_DATA, Confidence.of(4, 4, 5))
    }

    @Test fun weekendDaysAreNeverUsedForAWeekdayPattern() {
        val weekends = generateSequence(today.minusDays(1)) { it.minusDays(1) }.filter { DayType.of(it) == DayType.WEEKEND }.take(8).toList()
        val h = history(weekends.map { day(it, 8) } + weekdays(3).map { day(it, 0) })
        assertEquals(DayType.WEEKDAY, h.type); assertEquals(3, h.days.size); assertFalse(h.enough)
    }

    @Test fun eveningCheckingPatternHasEvidenceAndConfidence() {
        val h = history(weekdays(5).mapIndexed { i, d -> day(d, if (i == 3) 1 else 8) })
        val p = PatternEngine.detect(h).single { it.type == PatternType.TIME_WINDOW_CHECKING && it.startHour == 20 }
        assertEquals(4, p.evidence.observedDays); assertEquals(5, p.evidence.consideredDays)
        assertEquals(8L, p.evidence.typical)
        assertEquals(Confidence.MEDIUM, p.confidence)                                              // 4 of 5 = 0.8, but only 5 days
        val high = PatternEngine.detect(history(weekdays(10).map { day(it, 8) })).single { it.type == PatternType.TIME_WINDOW_CHECKING && it.startHour == 20 }
        assertEquals(Confidence.HIGH, high.confidence)
    }

    @Test fun confidenceLevels() {
        assertEquals(Confidence.HIGH, Confidence.of(9, 10, 5))
        assertEquals(Confidence.MEDIUM, Confidence.of(7, 10, 5))
        assertEquals(Confidence.LOW, Confidence.of(2, 5, 5))
        assertNull(Confidence.of(1, 10, 5))                                                          // too inconsistent to mention
    }

    @Test fun aPatternNotSeenOnTheLastThreeDaysExpires() {
        val days = weekdays(8)
        val h = history(days.mapIndexed { i, d -> day(d, if (i < 3) 0 else 8) })                   // newest 3 without it
        assertTrue(PatternEngine.detect(h).none { it.type == PatternType.TIME_WINDOW_CHECKING && it.startHour == 20 })
    }

    @Test fun lateNightPattern() {
        val p = PatternEngine.detect(history(weekdays(6).map { day(it, 0, lateMin = 40) })).single { it.type == PatternType.LATE_NIGHT_USE }
        assertEquals(40L, p.evidence.typical); assertEquals(6, p.evidence.observedDays)
    }

    @Test fun usualRangeIsTheMiddleHalf() {
        assertEquals(6L to 8L, Stats.usual(listOf(5L, 6, 7, 8, 9)))
    }

    // ---------------------------------------------------------------- insights

    @Test fun todayIsComparedOnlyForPartsOfTheDayThatHaveEnded() {
        val h = history(weekdays(6).map { day(it, 7) })
        val todayRoll = day(today, 14)
        assertTrue(InsightEngine.todayVsUsual(TodayBehaviour(todayRoll, 20, true), h).none { it.id == "today:EVENING" })   // evening not over
        val done = InsightEngine.todayVsUsual(TodayBehaviour(todayRoll, 22, true), h)
        // Evening (5–9 PM) holds the 8 PM checks: 14 against a usual of 7.
        val e = done.single { it.id == "today:EVENING" }
        assertTrue(e.title.contains("higher than your usual"))
        assertEquals("Your usual: 7 (middle half of your last 6 weekdays)", e.usual)
        assertEquals(Confidence.MEDIUM, e.confidence)
    }

    @Test fun appSessionsAboveTheUsualWholeDay() {
        val h = history(weekdays(6).map { day(it, 7) })
        val i = InsightEngine.todayVsUsual(TodayBehaviour(day(today, 7), 12, true), h,
            appSessionsToday = mapOf("wa" to 11), appSessionsUsual = mapOf("wa" to listOf(6L, 7, 7, 8, 8, 6)), label = { "WhatsApp" })
        assertEquals("WhatsApp sessions are higher than your usual", i.single().title)
        assertEquals("Your usual for a whole weekday: 6–7", i.single().usual)                      // 25th–75th percentile
    }

    @Test fun headlineNeedsAtLeastMediumConfidence() {
        val low = Insight("x", Basis.OBSERVED, "t", "s", "w", null, "o", null, Confidence.LOW, "c")
        assertNull(InsightEngine.headline(emptyList(), listOf(low)))
        val med = low.copy(id = "y", confidence = Confidence.MEDIUM)
        assertEquals("y", InsightEngine.headline(emptyList(), listOf(low, med))!!.id)
    }

    @Test fun insightsAreExplainedNeverJudgeAndNeverClaimCause() {
        val h = history(weekdays(10).map { d ->
            val s = listOf(ses("wa", 21, 0, 20, d), ses("wa", 21, 1, 20, d), ses("wa", 21, 2, 20, d), UsageSession("yt", at(23, d = d), at(23, 40, d = d)))
            val marks = (0 until 6).map { NotificationMark("wa", "p:wa:t$it", at(21, d = d) - 30_000) }
            val screens = (0 until 8).map { ScreenPeriod(at(20, it * 5, d = d), at(20, it * 5, 30, d = d)) }
            roll(s, marks, screens, d = d)
        })
        val patterns = PatternEngine.detect(h)
        assertTrue(patterns.map { it.type }.containsAll(listOf(PatternType.REPEATED_SHORT_SESSIONS, PatternType.NOTIFICATION_LINKED, PatternType.LATE_NIGHT_USE)))
        val insights = patterns.map { InsightEngine.fromPattern(it) { "WhatsApp" } }
        insights.forEach { i ->
            assertTrue(i.why.isNotBlank() && i.calculation.isNotBlank() && i.observed.isNotBlank())
            i.strings.forEach { s ->
                val lower = s.lowercase()
                SrioText.JUDGING.forEach { j -> assertFalse("\"$s\" judges (\"$j\")", lower.contains(Regex("\\b$j\\b"))) }
                listOf("caused", "because of the notification", "you wanted", "addict", "saved", "always").forEach { w ->
                    assertFalse("\"$s\" claims \"$w\"", lower.contains(w))
                }
            }
        }
        assertEquals(Basis.INFERRED, insights.single { it.id.startsWith("NOTIFICATION_LINKED") }.basis)
        // No notification content can reach an insight: the engine only ever sees package names and counts.
        insights.forEach { i -> assertTrue(i.strings.none { it.contains("p:wa:") }) }
    }

    // ---------------------------------------------------------------- profile & day types

    @Test fun profileStatesMeasuresNotLabels() {
        val days = weekdays(6).map { day(it, 8, lateMin = 30) }
        val p = BehaviourProfile.build(days, mapOf(AttentionCategory.COMMUNICATION to List(6) { 0.4 }))
        assertEquals("Typically 30m between 11 PM and 5 AM.", p.single { it.name == "Night use" }.statement)
        assertEquals("Communication apps are typically 40% of your app time.", p.single { it.name == "Communication" }.statement)
        assertEquals(Confidence.INSUFFICIENT_DATA, p.single { it.name == "Notification responsiveness" }.confidence)
        p.forEach { d -> listOf("anxious", "addict", "you are a", "too much").forEach { assertFalse(d.statement.lowercase().contains(it)) } }
        assertEquals(Confidence.INSUFFICIENT_DATA, BehaviourProfile.build(days.take(3)).first().confidence)
    }

    @Test fun weekdaysAndWeekendsAreSummarisedSeparately() {
        val wd = weekdays(5).map { day(it, 8, lateMin = 60) }
        val we = generateSequence(today.minusDays(1)) { it.minusDays(1) }.filter { DayType.of(it) == DayType.WEEKEND }.take(2).map { day(it, 2) }.toList()
        val s = DayTypes.summarize(wd + we, (wd + we).map { it.day }.toSet())
        assertEquals(60L, s.single { it.type == DayType.WEEKDAY }.screenMin)
        assertNull(s.single { it.type == DayType.WEEKEND }.screenMin)                                // 2 of 3: not enough
    }

    // ---------------------------------------------------------------- lanes

    @Test fun rhythmLanesShowCategoriesRepeatedCheckingAndFocus() {
        val s = listOf(UsageSession("wa", at(21), at(21, 30)), ses("wa", 22, 0, 20), ses("wa", 22, 1, 20), ses("wa", 22, 2, 20),
            UsageSession("com.riyo.app", at(9), at(10)))
        val lanes = RhythmLanes.build(today, zone, s, { if (it == "wa") AttentionCategory.COMMUNICATION else AttentionCategory.UNCATEGORISED },
            "com.riyo.app", roll(s), listOf(ModePeriod("FOCUS", at(14), at(15))))
        assertEquals(30, lanes.single { it.label == "Communication" }.values[21])
        assertEquals(3, lanes.single { it.kind == LaneKind.REPEATED }.values[22])
        assertEquals(60, lanes.single { it.kind == LaneKind.FOCUS }.values[14])
        assertTrue(lanes.none { it.label == "Everything else" })                                     // Riyo itself isn't in the lanes
    }
}
