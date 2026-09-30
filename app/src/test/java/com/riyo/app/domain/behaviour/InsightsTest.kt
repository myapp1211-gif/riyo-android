package com.riyo.app.domain.behaviour

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Phase 3A V2 measurements: each metric follows its written definition and says "not enough" rather than guess. */
class InsightsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 9, 30)                   // a Wednesday
    private fun at(h: Int, m: Int = 0, s: Int = 0, d: LocalDate = today) =
        ZonedDateTime.of(d.atTime(h, m, s), zone).toInstant().toEpochMilli()
    private val from = at(0)
    private val to = at(0, d = today.plusDays(1))
    private fun session(pkg: String, h: Int, m: Int, mins: Int, d: LocalDate = today) = UsageSession(pkg, at(h, m, d = d), at(h, m, d = d) + mins * 60_000L)

    // ---------------------------------------------------------------- screen periods (SessionBuilder)

    @Test fun screenOnPeriodsAreBuiltFromEvents() {
        val r = SessionBuilder.build(listOf(
            RawUsageEvent(at(9), "android", UsageKind.SCREEN_ON),
            RawUsageEvent(at(9, 0, 5), "", UsageKind.UNLOCK),
            RawUsageEvent(at(9, 0, 40), "android", UsageKind.SCREEN_OFF),
            RawUsageEvent(at(10), "android", UsageKind.SCREEN_ON),
        ), windowEnd = at(11))
        assertEquals(listOf(ScreenPeriod(at(9), at(9, 0, 40))), r.screens)
        assertEquals(at(10), r.screenOnSince)                          // still on: read again next time
    }

    // ---------------------------------------------------------------- checks

    @Test fun quickChecksAndReturnsFollowTheirDefinitions() {
        val screens = listOf(
            ScreenPeriod(at(9), at(9, 0, 30)),                          // unlocked, 30 s → quick
            ScreenPeriod(at(9, 2), at(9, 10)),                          // unlocked 90 s after the last screen-off → returned soon
            ScreenPeriod(at(12), at(12, 0, 20)),                        // glance without unlock: not a check
            ScreenPeriod(at(15), at(15, 0, 45)),                        // unlocked, quick, but hours later
        )
        val unlocks = listOf(at(9, 0, 2), at(9, 2, 1), at(15, 0, 3))
        val c = BehaviourMetrics.checks(unlocks, screens, from, to)!!
        assertEquals(3, c.unlocks)
        assertEquals(2, c.quick)
        assertEquals(1, c.returnedSoon)
    }

    @Test fun withoutScreenPeriodsQuickChecksAreNotClaimed() {
        assertNull(BehaviourMetrics.checks(listOf(at(9)), emptyList(), from, to))
    }

    // ---------------------------------------------------------------- rhythm

    @Test fun rhythmSplitsSessionsAtHourEdges() {
        val r = BehaviourMetrics.rhythm(listOf(UsageSession("wa", at(20, 40), at(21, 20))), listOf(at(20, 41), at(21, 5)), today, zone)
        assertEquals(20 * 60_000L, r[20].screenMs)
        assertEquals(20 * 60_000L, r[21].screenMs)
        assertEquals(1, r[20].unlocks)
        assertEquals(listOf("wa" to 20 * 60_000L), r[21].topApps)
        val parts = BehaviourMetrics.parts(r).associate { it.part to it.screenMs }
        assertEquals(20 * 60_000L, parts[DayPart.EVENING])
        assertEquals(20 * 60_000L, parts[DayPart.LATE_NIGHT])
        assertEquals(40 * 60_000L, parts.values.sum())
    }

    // ---------------------------------------------------------------- switching

    @Test fun switchesCountOnlyAppToAppMovesWithTheScreenOn() {
        val s = listOf(
            session("a", 9, 0, 5), session("b", 9, 5, 5), session("c", 9, 10, 5), session("c", 9, 16, 2),   // a→b, b→c; c→c isn't a switch
            session("d", 11, 0, 30),                                                                     // 1h40 later: not a switch
        ) + (0 until 6).map { session("e", 14, it * 5, 1) }                                             // e→e only
        val screens = listOf(ScreenPeriod(at(9), at(9, 20)), ScreenPeriod(at(11), at(11, 31)), ScreenPeriod(at(14), at(14, 30)))
        val sw = BehaviourMetrics.switching(s, screens, from, to)!!
        assertEquals(2, sw.switches)
        assertEquals("d", sw.longest!!.packageName)
    }

    @Test fun aScreenOffBetweenAppsIsNotASwitch() {
        val s = (0 until 10).map { session(if (it % 2 == 0) "a" else "b", 9, it * 2, 1) }
        val apart = (0 until 10).map { ScreenPeriod(at(9, it * 2), at(9, it * 2 + 1)) }                  // off between every session
        assertEquals(0, BehaviourMetrics.switching(s, apart, from, to)!!.switches)
        assertEquals(9, BehaviourMetrics.switching(s, listOf(ScreenPeriod(at(9), at(9, 30))), from, to)!!.switches)
    }

    @Test fun switchingNeedsASample() {
        assertNull(BehaviourMetrics.switching((0 until 9).map { session("a", 9, it * 2, 1) }, emptyList(), from, to))
    }

    // ---------------------------------------------------------------- after notifications

    @Test fun opensAfterANotificationAreSameAppAndWithinTwoMinutes() {
        val n = listOf("wa" to at(9), "wa" to at(12), "mail" to at(15))
        val s = listOf(
            session("wa", 9, 1, 1),                                     // 1 min after: counts
            session("wa", 12, 5, 1),                                    // 5 min after: doesn't
            session("chrome", 15, 0, 1),                                // another app: doesn't
            session("wa", 8, 59, 1),                                    // before the notification: doesn't
        )
        assertEquals(mapOf("wa" to 1), BehaviourMetrics.afterNotification(s, n, from, to))
    }

    // ---------------------------------------------------------------- short, repeated

    @Test fun shortRepeatedNeedsBothManySessionsAndAShortMedian() {
        val short = (0 until 12).map { UsageSession("wa", at(9, it), at(9, it) + 30_000) }
        assertTrue(BehaviourMetrics.shortRepeated(short))
        assertFalse(BehaviourMetrics.shortRepeated(short.take(9)))                                         // too few to say
        assertFalse(BehaviourMetrics.shortRepeated((0 until 12).map { UsageSession("wa", at(9 + it), at(9 + it) + 5 * 60_000) }))
    }

    // ---------------------------------------------------------------- available time

    @Test fun availableTimeOnlyWhenClearlyUnderYourUsual() {
        assertEquals(47 * 60_000L, BehaviourMetrics.available(TodayVsUsual(133 * 60_000L, 180 * 60_000L, 5, DayType.WEEKDAY)))
        assertNull(BehaviourMetrics.available(TodayVsUsual(175 * 60_000L, 180 * 60_000L, 5, DayType.WEEKDAY)))   // about the same
        assertNull(BehaviourMetrics.available(TodayVsUsual(200 * 60_000L, 180 * 60_000L, 5, DayType.WEEKDAY)))   // above
    }

    // ---------------------------------------------------------------- patterns

    private fun weekday(n: Int): LocalDate = generateSequence(today.minusDays(1)) { it.minusDays(1) }
        .filter { DayType.of(it) == DayType.WEEKDAY }.elementAt(n)

    private fun dayWithEveningChecks(d: LocalDate, checks: Int) = DayDetail(d,
        (0 until checks).map { UsageSession("wa", at(20, it * 5, d = d), at(20, it * 5, 30, d = d)) },
        (0 until checks).map { at(20, it * 5, d = d) } + at(9, d = d))

    @Test fun patternNeedsEnoughDays() {
        val r = Patterns.detect((0 until 4).map { dayWithEveningChecks(weekday(it), 8) }, DayType.WEEKDAY, zone)
        assertEquals(PatternResult.NotEnoughData(DayType.WEEKDAY, 4, 5), r)
    }

    @Test fun consistentEveningChecksAreAPatternWithEvidence() {
        val days = (0 until 5).map { dayWithEveningChecks(weekday(it), 8) } + dayWithEveningChecks(weekday(5), 2)
        val r = Patterns.detect(days, DayType.WEEKDAY, zone) as PatternResult.Found
        val p = r.patterns.single()
        assertEquals(20, p.startHour); assertEquals(22, p.endHour)
        assertEquals(5, p.daysSeen); assertEquals(6, p.daysConsidered)
        assertEquals(8, p.typicalUnlocks); assertEquals(8, p.typicalShortSessions)
        assertEquals("Evening checking, 8–10 PM", SrioText.patternTitle(p))
    }

    @Test fun inconsistentChecksAreNotAPattern() {
        val days = (0 until 6).map { dayWithEveningChecks(weekday(it), if (it < 3) 8 else 1) }
        assertTrue((Patterns.detect(days, DayType.WEEKDAY, zone) as PatternResult.Found).patterns.isEmpty())
    }

    // ---------------------------------------------------------------- categories

    @Test fun categoryPrecedenceIsYouThenEvidenceThenDeclaredThenUnknown() {
        val chats = AppEvidence(conversations = 5)
        assertEquals(AttentionCategory.LEARNING to CategorySource.YOU, AppCategories.resolve(AttentionCategory.LEARNING, chats, 4))
        assertEquals(AttentionCategory.COMMUNICATION to CategorySource.RIYO, AppCategories.resolve(null, chats, 4))
        assertEquals(AttentionCategory.SOCIAL to CategorySource.APP, AppCategories.resolve(null, AppEvidence(conversations = 2), 4))
        assertEquals(AttentionCategory.ENTERTAINMENT to CategorySource.APP, AppCategories.resolve(null, null, 2))
        assertEquals(AttentionCategory.UNCATEGORISED to CategorySource.NONE, AppCategories.resolve(null, null, null))
        assertEquals(AttentionCategory.UNCATEGORISED to CategorySource.NONE, AppCategories.resolve(null, null, -1))
    }

    // ---------------------------------------------------------------- the Srio day model

    private fun build(perApp: Boolean = true, notifications: List<Pair<String, Long>>? = null) = SrioBuilder.day(
        usage = DayUsage(today, 3 * 3_600_000L, 40, 30, emptyList(), from, complete = false),
        apps = listOf(AppUsage("wa", 60 * 60_000L, 20), AppUsage("chat", 100 * 60_000L, 10), AppUsage("com.riyo.app", 20 * 60_000L, 12)),
        sessions = listOf(session("wa", 9, 0, 1), session("wa", 20, 0, 1)),
        unlocks = listOf(at(9)), screens = emptyList(), notifications = notifications, isToday = true, zone = zone,
        label = { mapOf("wa" to "WhatsApp", "chat" to "Chat", "com.riyo.app" to "Riyo").getValue(it) },
        declaredCategory = { null }, userCategories = mapOf("chat" to "WORK"),
        evidence = mapOf("wa" to AppEvidence(conversations = 9)), ownPackage = "com.riyo.app", perApp = perApp,
        comparison = null, forming = "Your picture is still forming: 4 of 5 complete weekdays so far.", availableMs = null,
    )

    @Test fun riyoItselfIsKeptApartFromWhereTimeWent() {
        val d = build()
        assertEquals("com.riyo.app", d.riyo!!.packageName)
        assertTrue(d.apps.none { it.packageName == "com.riyo.app" })
        assertTrue(d.categories.flatMap { it.apps }.none { it.packageName == "com.riyo.app" })
        assertEquals(listOf(AttentionCategory.WORK, AttentionCategory.COMMUNICATION), d.categories.map { it.category })
    }

    @Test fun perAppOffMeansTotalsOnly() {
        val d = build(perApp = false)
        assertTrue(d.apps.isEmpty()); assertTrue(d.categories.isEmpty()); assertNull(d.riyo)
        assertEquals(3 * 3_600_000L, d.screenMs)
    }

    @Test fun afterNotificationsIsAbsentWhenAnalysisIsOff() {
        assertNull(build().afterNotifications)
        assertEquals(1, build(notifications = listOf("wa" to at(8, 59))).afterNotifications)
    }

    @Test fun srioWordsNeverJudge() {
        val p = CheckingPattern(20, 22, DayType.WEEKDAY, 5, 7, 12, 8)
        val words = build().strings + listOf(
            SrioText.patternTitle(p), SrioText.patternEvidence(p), SrioText.PATTERN_OFFER, SrioText.NOT_ENOUGH,
            SrioText.available(47 * 60_000L, DayType.WEEKDAY), SrioText.afterNotifications(12), SrioText.riyoNote(40)!!,
            SrioText.checks(Checks(74, 19, 11)), SrioText.patternsForming(PatternResult.NotEnoughData(DayType.WEEKDAY, 4, 5)),
            SrioText.dayComparison(TodayVsUsual(200 * 60_000L, 100 * 60_000L, 5, DayType.WEEKDAY)),
        )
        words.forEach { w -> SrioText.JUDGING.forEach { j -> assertFalse("\"$w\" judges (\"$j\")", w.lowercase().contains(Regex("\\b$j\\b"))) } }
    }

    @Test fun hourAndWindowLabels() {
        assertEquals("12 AM", SrioText.hour(0)); assertEquals("9 PM", SrioText.hour(21))
        assertEquals("8–10 PM", SrioText.window(20, 22)); assertEquals("11 AM–1 PM", SrioText.window(11, 13))
    }
}
