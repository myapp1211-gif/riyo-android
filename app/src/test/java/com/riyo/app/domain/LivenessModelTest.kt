package com.riyo.app.domain

import com.riyo.app.domain.engine.LivenessModel
import com.riyo.app.domain.engine.LivenessModel.ExitRecord
import com.riyo.app.domain.engine.LivenessModel.Kind
import com.riyo.app.domain.engine.LivenessModel.ProcessMarker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 0.57.2: sleep is not blindness, but a death is, and any doubt keeps the conservative gap. Pure: no clock, no Android. */
class LivenessModelTest {
    private val t0 = 1_800_000_000_000L
    private val min = 60_000L
    private val marker = ProcessMarker(aliveAt = t0, suspendedMs = 1_000_000L)

    // ---- onAlive (10 min threshold) ----

    @Test fun sleepingPhone_liveProcess_noGap() {
        // 3 hours later, 2h58m of it suspended: only 2 awake minutes.
        val a = LivenessModel.onAlive(t0, t0 + 180 * min, marker, 1_000_000L + 178 * min)
        assertEquals(Kind.SUSPEND_NOT_COUNTED, a.kind); assertNull(a.start); assertEquals(178 * min, a.suspendedIgnoredMs)
    }

    @Test fun awakeButStarved_stillAGap_conservativeFromLastSignOfLife() {
        // 30 minutes passed and the phone was NOT suspended: Riyo was starved while awake: unchanged behaviour.
        val a = LivenessModel.onAlive(t0, t0 + 30 * min, marker, 1_000_000L)
        assertEquals(Kind.UNEXPLAINED, a.kind); assertEquals(t0, a.start)
    }

    @Test fun partlySuspended_onlyAwakeTimeCountsAgainstTheThreshold() {
        // 40 min elapsed, 25 suspended -> 15 awake > 10 -> gap (whole interval, as before).
        assertEquals(Kind.UNEXPLAINED, LivenessModel.onAlive(t0, t0 + 40 * min, marker, 1_000_000L + 25 * min).kind)
        // 40 min elapsed, 31 suspended -> 9 awake <= 10 -> no gap.
        assertEquals(Kind.SUSPEND_NOT_COUNTED, LivenessModel.onAlive(t0, t0 + 40 * min, marker, 1_000_000L + 31 * min).kind)
    }

    @Test fun thresholdIsTenMinutes_unchanged() {
        assertEquals(Kind.NONE, LivenessModel.onAlive(t0, t0 + 10 * min, marker, 1_000_000L).kind)
        assertEquals(Kind.UNEXPLAINED, LivenessModel.onAlive(t0, t0 + 10 * min + 1, marker, 1_000_000L).kind)
    }

    @Test fun noMarker_newProcess_orMismatchedMarker_keepsTheConservativeGap() {
        // A new process has no in-memory marker: nothing may be subtracted even if the phone slept.
        assertEquals(Kind.UNEXPLAINED, LivenessModel.onAlive(t0, t0 + 180 * min, null, 5_000_000L).kind)
        assertEquals(Kind.UNEXPLAINED, LivenessModel.onAlive(t0, t0 + 180 * min, ProcessMarker(t0 - 1, 0), 5_000_000L).kind)
    }

    @Test fun suspendedTimeCannotExceedElapsed_orGoNegative() {
        assertEquals(Kind.SUSPEND_NOT_COUNTED, LivenessModel.onAlive(t0, t0 + 60 * min, marker, 1_000_000L + 999 * min).kind)
        assertEquals(Kind.UNEXPLAINED, LivenessModel.onAlive(t0, t0 + 60 * min, marker, 500_000L).kind)   // clock went "back": counted as awake
    }

    @Test fun noPreviousSignOfLife_nothing() { assertEquals(Kind.NONE, LivenessModel.onAlive(null, t0, null, 0).kind) }

    // ---- onConnected (5 min threshold) ----

    @Test fun repeatedConnectInTheSameLiveProcess_whilePhoneSlept_noGap() {
        val a = LivenessModel.onConnected(t0, t0 + 120 * min, marker, 1_000_000L + 118 * min, emptyList())
        assertEquals(Kind.SUSPEND_NOT_COUNTED, a.kind); assertNull(a.start)
    }

    @Test fun deathWhileAsleep_withExitRecord_gapFromTheDeathToTheReconnect() {
        // Last sign of life 3 h ago; the process died 20 min ago; reconnected now: blind 20 min, not 180.
        val a = LivenessModel.onConnected(t0, t0 + 180 * min, null, 0, listOf(ExitRecord(t0 + 160 * min, 10)))
        assertEquals(Kind.DEATH, a.kind); assertEquals(t0 + 160 * min, a.start)
    }

    @Test fun deathInTheSmallHours_reconnectedMuchLater_isBlindUntilTheReconnect() {
        // Died at 02:00, Android restarted the service only at 05:30: blind 3.5 h, from the death.
        val a = LivenessModel.onConnected(t0, t0 + 400 * min, null, 0, listOf(ExitRecord(t0 + 30 * min, 10)))
        assertEquals(Kind.DEATH, a.kind); assertEquals(t0 + 30 * min, a.start)
    }

    @Test fun twoDeaths_theFirstOneStartsTheGap() {
        val a = LivenessModel.onConnected(t0, t0 + 100 * min, null, 0, listOf(ExitRecord(t0 + 70 * min, 10), ExitRecord(t0 + 40 * min, 3)))
        assertEquals(t0 + 40 * min, a.start)
    }

    @Test fun quickRestart_deathThenReconnectInSeconds_noRecordedGap_butTheDeathIsNoted() {
        val a = LivenessModel.onConnected(t0, t0 + 180 * min, null, 0, listOf(ExitRecord(t0 + 180 * min - 2_000, 10)))
        assertEquals(Kind.NONE, a.kind); assertNull(a.start); assertEquals(t0 + 180 * min - 2_000, a.deathAt)
    }

    @Test fun noExitRecord_isDoubt_conservativeGapFromLastSignOfLife_unchanged() {
        val a = LivenessModel.onConnected(t0, t0 + 180 * min, null, 0, emptyList())
        assertEquals(Kind.UNOBSERVED, a.kind); assertEquals(t0, a.start)
    }

    @Test fun exitRecordOlderThanTheLastSignOfLife_isNotThisGap_conservative() {
        // e.g. a reboot or power-off left only an old exit record: it proves nothing about this interval.
        val a = LivenessModel.onConnected(t0, t0 + 180 * min, null, 0, listOf(ExitRecord(t0 - 5 * min, 10)))
        assertEquals(Kind.UNOBSERVED, a.kind); assertEquals(t0, a.start)
    }

    @Test fun exitRecordInTheFuture_isDoubt_conservative() {
        val a = LivenessModel.onConnected(t0, t0 + 180 * min, null, 0, listOf(ExitRecord(t0 + 190 * min, 10)))
        assertEquals(Kind.UNOBSERVED, a.kind); assertEquals(t0, a.start)
    }

    @Test fun recentSignOfLife_newProcess_noGap_unchanged() {
        assertEquals(Kind.NONE, LivenessModel.onConnected(t0, t0 + 5 * min, null, 0, emptyList()).kind)
        assertEquals(Kind.UNOBSERVED, LivenessModel.onConnected(t0, t0 + 5 * min + 1, null, 0, emptyList()).kind)
    }

    @Test fun deathGap_followsTheFiveMinuteFloor_unchanged() {
        assertEquals(Kind.NONE, LivenessModel.onConnected(t0, t0 + 100 * min, null, 0, listOf(ExitRecord(t0 + 100 * min - 5 * min, 10))).kind)
        assertEquals(Kind.DEATH, LivenessModel.onConnected(t0, t0 + 100 * min, null, 0, listOf(ExitRecord(t0 + 100 * min - 5 * min - 1, 10))).kind)
    }

    @Test fun neverReportsLessBlindnessThanTheRealGap() {
        // For every death time, the recorded start is never LATER than the death (so the blind interval is never shortened).
        for (death in 0..170 step 10) {
            val a = LivenessModel.onConnected(t0, t0 + 180 * min, null, 0, listOf(ExitRecord(t0 + death * min, 9)))
            if (a.start != null) assertEquals(t0 + death * min, a.start)
        }
    }

    @Test fun noPreviousSignOfLife_nothing_onConnected() { assertEquals(Kind.NONE, LivenessModel.onConnected(null, t0, null, 0, emptyList()).kind) }

    // ---- OWNER-0572-COVERAGE-Q9: only a genuine observation failure is a gap ----

    @Test fun phoneSleep_noFalseGap() {
        // Overnight: screen off, nothing posted, processor suspended 7h50 of 8h. Listener stayed bound in a live process.
        val night = LivenessModel.onAlive(t0, t0 + 480 * min, marker, 1_000_000L + 470 * min)
        assertNull(night.start); assertEquals(Kind.SUSPEND_NOT_COUNTED, night.kind)
        // And the reconnect report for the same live process (Android repeats it) is no gap either.
        assertNull(LivenessModel.onConnected(t0, t0 + 480 * min, marker, 1_000_000L + 477 * min, emptyList()).start)
        // Deep idle (Doze) is the same suspended time; nothing is created.
        assertNull(LivenessModel.onAlive(t0, t0 + 90 * min, marker, 1_000_000L + 88 * min).start)
    }

    @Test fun normalNotification_noFalseGap() {
        // A notification arrives (a callback = a sign of life) after the phone slept: Android woke Riyo for it. No gap.
        val a = LivenessModel.onAlive(t0, t0 + 200 * min, marker, 1_000_000L + 199 * min)
        assertNull(a.start); assertEquals(Kind.SUSPEND_NOT_COUNTED, a.kind)
        // The next callback a minute later, on cadence: nothing.
        assertEquals(Kind.NONE, LivenessModel.onAlive(t0 + 200 * min, t0 + 201 * min, ProcessMarker(t0 + 200 * min, 1_000_000L + 199 * min), 1_000_000L + 199 * min).kind)
    }

    @Test fun genuineFailures_stillGaps() {
        assertEquals(Kind.DEATH, LivenessModel.onConnected(t0, t0 + 180 * min, null, 0, listOf(ExitRecord(t0 + 100 * min, 10))).kind)
        assertEquals(Kind.UNEXPLAINED, LivenessModel.onAlive(t0, t0 + 60 * min, marker, 1_000_000L).kind)    // starved while awake
    }

    @Test fun sleepReconcile_dueOnlyForLongSuspend_notPaused_withAccess_andRateLimited() {
        val m = 60_000L
        assertEquals(true, com.riyo.app.domain.engine.SleepReconcile.due(10 * m, 100 * m, null, paused = false, accessGranted = true))
        assertEquals(false, com.riyo.app.domain.engine.SleepReconcile.due(10 * m - 1, 100 * m, null, false, true))
        assertEquals(false, com.riyo.app.domain.engine.SleepReconcile.due(60 * m, 100 * m, null, paused = true, accessGranted = true))
        assertEquals(false, com.riyo.app.domain.engine.SleepReconcile.due(60 * m, 100 * m, null, false, accessGranted = false))
        assertEquals(false, com.riyo.app.domain.engine.SleepReconcile.due(60 * m, 100 * m, 91 * m, false, true))
        assertEquals(true, com.riyo.app.domain.engine.SleepReconcile.due(60 * m, 100 * m, 90 * m, false, true))
    }
}
