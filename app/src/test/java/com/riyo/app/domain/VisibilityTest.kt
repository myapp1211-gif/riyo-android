package com.riyo.app.domain

import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.GapLevel
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.VisibilityState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Contract v4 Decision 9 (pure rules). */
class VisibilityTest {
    private val now = 1_800_000_000_000L
    private val min = 60_000L

    @Test fun unknownListenerStateIsNeverHealthy() {
        assertEquals(VisibilityState.UNKNOWN, Visibility.state(false, true, null, null, now))
        assertEquals("connected but no sign of life", VisibilityState.UNKNOWN, Visibility.state(false, true, true, null, now))
        assertEquals("sign of life too old", VisibilityState.UNKNOWN, Visibility.state(false, true, true, now - Visibility.ALIVE_STALE_MS - 1, now))
        assertFalse(VisibilityState.UNKNOWN.allClearAllowed)
        assertEquals(VisibilityState.OBSERVING, Visibility.state(false, true, true, now - min, now))
        assertTrue(VisibilityState.OBSERVING.allClearAllowed)
    }

    @Test fun pausedIsItsOwnState_andNeverAnAllClear() {
        assertEquals(VisibilityState.PAUSED, Visibility.state(true, true, true, now, now))
        assertEquals("paused wins over blindness", VisibilityState.PAUSED, Visibility.state(true, false, false, null, now))
        assertFalse(VisibilityState.PAUSED.allClearAllowed)
        assertEquals("Paused", Visibility.headline(VisibilityState.PAUSED)!!.first)
    }

    @Test fun blindStatesComeFromLivenessEvidence_notSilence() {
        assertEquals(VisibilityState.NO_ACCESS, Visibility.state(false, false, true, now, now))
        assertEquals(VisibilityState.DISCONNECTED, Visibility.state(false, true, false, now, now))
        listOf(VisibilityState.NO_ACCESS, VisibilityState.DISCONNECTED, VisibilityState.UNKNOWN).forEach {
            assertFalse(it.allClearAllowed)
            assertFalse("never the all-clear text", Visibility.headline(it)!!.first.contains("Nothing needs you"))
        }
        // Silence is only internal LOW ACTIVITY.
        assertTrue(Visibility.lowActivity(now - 13 * 60 * min, now))
        assertEquals(VisibilityState.OBSERVING, Visibility.state(false, true, true, now - min, now))
    }

    @Test fun recoveryLadder_exactContractValues() {
        assertEquals(GapLevel.RECORD_ONLY, Visibility.level(10 * min - 1))
        assertEquals(GapLevel.NOTICE, Visibility.level(10 * min))
        assertEquals(GapLevel.NOTICE, Visibility.level(30 * min - 1))
        assertEquals(GapLevel.NOTICE_AND_NOTIFY, Visibility.level(30 * min))
    }

    @Test fun gapNotice_onlyForRecoveredGapsOf10MinWithin24h_notDismissed() {
        val short = BlindPeriod(1, now - 20 * min, now - 15 * min, "X")                 // 5 min: record only
        val gap = BlindPeriod(2, now - 60 * min, now - 40 * min, "X")                   // 20 min
        assertEquals(2L, Visibility.notice(listOf(short, gap), now)!!.id)
        assertNull("still open: Home shows the blind state itself", Visibility.notice(listOf(BlindPeriod(3, now - 60 * min, null, "X")), now))
        assertNull("expires after 24 h", Visibility.notice(listOf(gap), now + 25 * 60 * min))
        assertNull("dismissed", Visibility.notice(listOf(gap.copy(noticeDismissed = true)), now))
        assertEquals("Riyo couldn't see notifications between A and B. Items cleared during this time may be missing.",
            Visibility.noticeText(gap) { t -> if (t == gap.start) "A" else "B" })
    }

    /** Gap copy stays cautious when callback delivery cannot be established. */
    @Test fun gapWording_followsWhyRiyoCouldNotSee() {
        fun gap(reason: String) = BlindPeriod(2, now - 60 * min, now - 40 * min, reason)
        val t = { p: BlindPeriod -> { x: Long -> if (x == p.start) "A" else "B" } }
        val paused = gap("UNEXPLAINED")
        val unexplainedNotice = Visibility.noticeText(paused, t(paused))
        assertEquals("Riyo couldn't confirm which notifications Android delivered between A and B. Some notifications may be missing.", unexplainedNotice)
        assertTrue("states uncertainty", unexplainedNotice.contains("may be missing"))
        assertFalse("does not claim catch-up", unexplainedNotice.contains("caught up"))
        assertFalse("does not claim a phone-caused pause", unexplainedNotice.contains("phone paused"))
        assertEquals("Riyo couldn't confirm notifications", Visibility.noticeTitle(paused))
        assertEquals("Riyo couldn't confirm what happened" to "Some notifications from that time may be missing.", Visibility.recovered(paused))
        for (reason in listOf("DISCONNECTED", "UNOBSERVED")) {
            val lost = gap(reason)
            assertEquals(reason, "Riyo couldn't see notifications between A and B. Items cleared during this time may be missing.", Visibility.noticeText(lost, t(lost)))
            assertEquals(reason, "Riyo couldn't see your notifications", Visibility.noticeTitle(lost))
            assertEquals(reason, Visibility.RECOVERED, Visibility.recovered(lost))
        }
        assertEquals("liveness remains unknown when its evidence is stale", VisibilityState.UNKNOWN,
            Visibility.state(false, true, true, now - Visibility.ALIVE_STALE_MS - 1, now))
        assertFalse("unknown liveness is not an all-clear", Visibility.allClear(VisibilityState.UNKNOWN, null))
        assertEquals("no gap known: the cautious wording", Visibility.RECOVERED, Visibility.recovered(null))
    }

    @Test fun trustNotification_oncePerMaterialLoss_neverWhenSuppressedSeenOrInRiyo() {
        val loss = BlindPeriod(1, now - 31 * min, now, "X")
        assertTrue(Visibility.trustDue(loss, now, inRiyo = false))
        assertFalse("under 30 min", Visibility.trustDue(loss.copy(start = now - 29 * min), now, false))
        assertFalse("already posted", Visibility.trustDue(loss.copy(notified = true), now, false))
        assertFalse("lost while in Riyo", Visibility.trustDue(loss.copy(suppressed = true), now, false))
        assertFalse("gap notice already seen", Visibility.trustDue(loss.copy(noticeSeen = true), now, false))
        assertFalse("user is in Riyo", Visibility.trustDue(loss, now, true))
        assertTrue("live loss still open", Visibility.trustDue(loss.copy(end = null), now, false))
    }
}
