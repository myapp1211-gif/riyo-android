package com.riyo.app.domain.behaviour

import com.riyo.app.domain.behaviour.UsageKind.PAUSED
import com.riyo.app.domain.behaviour.UsageKind.RESUMED
import com.riyo.app.domain.behaviour.UsageKind.SCREEN_OFF
import com.riyo.app.domain.behaviour.UsageKind.SHUTDOWN
import com.riyo.app.domain.behaviour.UsageKind.STARTUP
import com.riyo.app.domain.behaviour.UsageKind.STOPPED
import com.riyo.app.domain.behaviour.UsageKind.UNLOCK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Phase 3A: events → sessions → days. Measurement only, no interpretation. */
class UsageMeasurementTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val day = LocalDate.of(2026, 9, 30)
    private fun at(h: Int, m: Int = 0, s: Int = 0, d: LocalDate = day) = ZonedDateTime.of(d.atTime(h, m, s), zone).toInstant().toEpochMilli()
    private fun ev(ts: Long, pkg: String, kind: UsageKind, cls: String? = "Main") = RawUsageEvent(ts, pkg, kind, cls)
    private val min = 60_000L

    // ---------------------------------------------------------------- sessions

    @Test fun oneAppOneSession() {
        val r = SessionBuilder.build(listOf(ev(at(9), "wa", RESUMED), ev(at(9, 10), "wa", PAUSED)), windowEnd = at(12))
        assertEquals(listOf(UsageSession("wa", at(9), at(9, 10))), r.closed)
        assertTrue(r.open.isEmpty())
    }

    @Test fun multipleSessionsAndInAppScreenChangesMerge() {
        val r = SessionBuilder.build(listOf(
            ev(at(9), "wa", RESUMED, "A"), ev(at(9, 5), "wa", PAUSED, "A"),
            ev(at(9, 5, 1), "wa", RESUMED, "B"), ev(at(9, 8), "wa", PAUSED, "B"),       // 1 s later: same session
            ev(at(10), "wa", RESUMED, "A"), ev(at(10, 2), "wa", STOPPED, "A"),          // a new session
        ), windowEnd = at(12))
        assertEquals(listOf(UsageSession("wa", at(9), at(9, 8)), UsageSession("wa", at(10), at(10, 2))), r.closed)
    }

    @Test fun screenOffEndsEverything() {
        val r = SessionBuilder.build(listOf(ev(at(22), "yt", RESUMED), ev(at(22, 30), "", SCREEN_OFF)), windowEnd = at(23))
        assertEquals(listOf(UsageSession("yt", at(22), at(22, 30))), r.closed)
    }

    @Test fun restartNeverCountsTimeThePhoneWasOff() {
        // Shutdown event: closed there.
        val a = SessionBuilder.build(listOf(ev(at(8), "maps", RESUMED), ev(at(8, 20), "", SHUTDOWN), ev(at(9), "", STARTUP)), windowEnd = at(10))
        assertEquals(at(8, 20), a.closed.single().end)
        // No shutdown event (battery pulled): closed at the last event before the restart.
        val b = SessionBuilder.build(listOf(ev(at(8), "maps", RESUMED), ev(at(8, 5), "", UNLOCK), ev(at(11), "", STARTUP)), windowEnd = at(12))
        assertEquals(at(8, 5), b.closed.single().end)
    }

    @Test fun appStillOpenIsProvisional() {
        val r = SessionBuilder.build(listOf(ev(at(9), "insta", RESUMED)), windowEnd = at(9, 30))
        assertTrue(r.closed.isEmpty())
        assertEquals(listOf(UsageSession("insta", at(9), at(9, 30), open = true)), r.open)
    }

    @Test fun homeScreenSystemUiAndNoiseAreNotAppUse() {
        val r = SessionBuilder.build(listOf(
            ev(at(9), "launcher", RESUMED), ev(at(9, 1), "launcher", PAUSED),
            ev(at(9, 2), "com.android.systemui", RESUMED), ev(at(9, 3), "com.android.systemui", PAUSED),
            ev(at(9, 4), "blink", RESUMED), ev(at(9, 4) + 500, "blink", PAUSED),       // half a second: a transition
        ), windowEnd = at(10), excluded = SessionBuilder.SYSTEM_EXCLUDED + "launcher")
        assertTrue(r.closed.isEmpty())
    }

    @Test fun movingBetweenScreensOfOneAppIsOneSession() {
        // Real Android order: A paused → B resumed → A stopped (late). The late stop must not end the session.
        val r = SessionBuilder.build(listOf(
            ev(at(9), "wa", RESUMED, "Chats"),
            ev(at(9, 1), "wa", PAUSED, "Chats"), ev(at(9, 1) + 200, "wa", RESUMED, "Conversation"), ev(at(9, 1) + 900, "wa", STOPPED, "Chats"),
            ev(at(9, 20), "wa", PAUSED, "Conversation"), ev(at(9, 20) + 500, "wa", STOPPED, "Conversation"),
        ), windowEnd = at(10))
        assertEquals(listOf(UsageSession("wa", at(9), at(9, 20))), r.closed)
    }

    @Test fun anUnknownActivityStoppingDoesNotEndTheSession() {
        val r = SessionBuilder.build(listOf(ev(at(9), "bank", RESUMED, "Home"), ev(at(9, 3), "bank", STOPPED, "Splash"), ev(at(9, 10), "bank", PAUSED, "Home")),
            windowEnd = at(10))
        assertEquals(at(9, 10), r.closed.single().end)
    }

    @Test fun unlocksAndFirstEventAreRecorded() {
        val r = SessionBuilder.build(listOf(ev(at(7), "", UNLOCK), ev(at(8), "", UNLOCK)), windowEnd = at(9))
        assertEquals(listOf(at(7), at(8)), r.unlocks)
        assertEquals(at(7), r.firstEventAt)
    }

    // ---------------------------------------------------------------- days

    @Test fun overlappingAppsCountOnceInScreenTime() {
        // Split screen / picture-in-picture: 9:00–9:30 and 9:10–9:40 → 40 minutes, not 60.
        val sessions = listOf(UsageSession("maps", at(9), at(9, 30)), UsageSession("music", at(9, 10), at(9, 40)))
        val d = DailyAggregator.aggregate(sessions, emptyList(), day, zone, firstMeasuredAt = at(0) - 1, measuredUntil = at(23, 59, 59) + 1000)
        assertEquals(40 * min, d.screenTimeMs)
        assertEquals(setOf(30 * min), d.apps.map { it.foregroundMs }.toSet())
        assertEquals(2, d.sessions)
    }

    @Test fun midnightSplitsTimeButTheSessionCountsOnItsStartDay() {
        val s = listOf(UsageSession("yt", at(23, 40), at(0, 20, d = day.plusDays(1))))
        val first = DailyAggregator.aggregate(s, emptyList(), day, zone, 0, Long.MAX_VALUE)
        val second = DailyAggregator.aggregate(s, emptyList(), day.plusDays(1), zone, 0, Long.MAX_VALUE)
        assertEquals(20 * min, first.screenTimeMs)
        assertEquals(20 * min, second.screenTimeMs)
        assertEquals(1, first.sessions)
        assertEquals(0, second.sessions)
        assertEquals(1, second.apps.single().let { if (it.foregroundMs == 20 * min) 1 else 0 })
    }

    @Test fun timeZoneDecidesTheDay() {
        // 20:00 UTC on the 30th is 01:30 IST on 1 Oct.
        val ts = ZonedDateTime.of(2026, 9, 30, 20, 0, 0, 0, ZoneId.of("UTC")).toInstant().toEpochMilli()
        assertEquals(LocalDate.of(2026, 10, 1), DailyAggregator.dayOf(ts, zone))
        assertEquals(LocalDate.of(2026, 9, 30), DailyAggregator.dayOf(ts, ZoneId.of("UTC")))
    }

    @Test fun coverageMarksPartialDays() {
        val s = listOf(UsageSession("wa", at(15), at(15, 30)))
        val partial = DailyAggregator.aggregate(s, emptyList(), day, zone, firstMeasuredAt = at(14, 10), measuredUntil = at(23, 59) + 2 * min)
        assertFalse(partial.complete)
        assertEquals(at(14, 10), partial.measuredFrom)
        val full = DailyAggregator.aggregate(s, emptyList(), day, zone, firstMeasuredAt = at(0) - min, measuredUntil = at(0, d = day.plusDays(1)))
        assertTrue(full.complete)
        // Today, still running: never complete.
        assertFalse(DailyAggregator.aggregate(s, emptyList(), day, zone, at(0) - min, at(16)).complete)
    }

    @Test fun missingEventsMeanNoTimeNotInventedTime() {
        val d = DailyAggregator.aggregate(emptyList(), emptyList(), day, zone, at(0) - min, at(0, d = day.plusDays(1)))
        assertEquals(0L, d.screenTimeMs)
        assertTrue(d.apps.isEmpty())
    }

    @Test fun usageUntilTheSameTimeOfDay() {
        val s = listOf(UsageSession("wa", at(8), at(9)), UsageSession("wa", at(20), at(21)))
        assertEquals(60 * min, DailyAggregator.usageUntil(s, day, zone, 12 * 60 * min))
        assertEquals(30 * min, DailyAggregator.usageUntil(s, day, zone, (8 * 60 + 30) * min))
    }
}
