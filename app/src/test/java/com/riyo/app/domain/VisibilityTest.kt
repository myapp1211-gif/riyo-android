package com.riyo.app.domain

import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.GapLevel
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.VisibilityState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Contract v4 Decision 9 (pure rules), as amended by A18 (0.57.2 coverage presentation). Matrix items 11 to 21. */
class VisibilityTest {
    private val now = 1_800_000_000_000L
    private val min = 60_000L
    private val hour = 60 * min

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
            assertFalse("never the all-clear text", Visibility.headline(it)?.first.orEmpty().contains("Nothing needs you"))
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

    // ------------------------------------------------------------ A18: access prompt (matrix 18 to 21)

    @Test fun accessRemoved_promptIsExactlyTheApprovedAction_andNoConfession() {
        val blind = Visibility.state(paused = false, accessGranted = false, connected = null, lastAliveAt = null, now = now)
        assertEquals(VisibilityState.NO_ACCESS, blind)
        assertEquals("Riyo needs notification access" to "Turn it on to see what needs you.", Visibility.headline(blind))
        val all = VisibilityState.entries.mapNotNull { Visibility.headline(it) }.flatMap { listOf(it.first, it.second) }
        all.forEach { text ->
            listOf("couldn't see", "can't see", "broken", "missing", "unsafe", "critical", "emergency").forEach {
                assertFalse("'$text' must not contain '$it'", text.contains(it, ignoreCase = true))
            }
        }
    }

    @Test fun accessRestored_promptResolves() {
        assertNotNull(Visibility.headline(Visibility.state(false, false, true, now, now)))
        val back = Visibility.state(paused = false, accessGranted = true, connected = true, lastAliveAt = now, now = now)
        assertEquals(VisibilityState.OBSERVING, back)
        assertNull("no prompt once observing", Visibility.headline(back))
    }

    @Test fun shortUnbind_asksForNothing_untilTenMinutes() {
        val since = now - 10 * min + 1                                    // unbound for 9:59.999
        val early = Visibility.state(false, true, false, now, now, disconnectedSince = since)
        assertEquals(VisibilityState.UNKNOWN, early)
        assertNull("no reconnect prompt yet", Visibility.headline(early))
        assertFalse(early.allClearAllowed)
        val ten = Visibility.state(false, true, false, now, now, disconnectedSince = now - 10 * min)
        assertEquals(VisibilityState.DISCONNECTED, ten)
        assertEquals("Riyo needs to reconnect" to "Open notification access and turn Riyo off and on again.", Visibility.headline(ten))
    }

    @Test fun pausedByTheUser_stillSaysPaused() {
        assertEquals("Paused", Visibility.headline(VisibilityState.PAUSED)!!.first)
    }

    // ------------------------------------------------------------ A18: gap starts / continues / ends and the 24 h hold-back (matrix 11 to 17)

    @Test fun gapStarts_openGapOfAnyLength_holdsBackTheCalmClaim_butIsNotShown() {
        val open = BlindPeriod(1, now - 2 * min, null, "X")
        assertNotNull(Visibility.holdBack(listOf(open), now))
        assertFalse(Visibility.fullyObservedNow(VisibilityState.OBSERVING, listOf(open), now))
    }

    @Test fun gapContinues_stillHeldBack_asItGrows() {
        val open = BlindPeriod(1, now - 5 * hour, null, "X")
        assertEquals(1L, Visibility.holdBack(listOf(open), now)!!.id)
        assertEquals(1L, Visibility.holdBack(listOf(open), now + hour)!!.id)
    }

    @Test fun gapEnds_under10Minutes_changesNothing() {
        val s59 = BlindPeriod(1, now - 59_000L, now, "X")
        val s9m59 = BlindPeriod(2, now - (10 * min - 1), now, "X")
        assertNull("59 s", Visibility.holdBack(listOf(s59), now))
        assertNull("9:59.999", Visibility.holdBack(listOf(s9m59), now))
        assertTrue(Visibility.fullyObservedNow(VisibilityState.OBSERVING, listOf(s59, s9m59), now))
    }

    @Test fun gapEnds_at10Minutes_activatesTheHoldBack() {
        val ten = BlindPeriod(1, now - 10 * min, now, "X")
        assertEquals(1L, Visibility.holdBack(listOf(ten), now)!!.id)
        assertFalse("no calm claim right after a 10-minute gap", Visibility.fullyObservedNow(VisibilityState.OBSERVING, listOf(ten), now))
        assertFalse(Visibility.allClear(VisibilityState.OBSERVING, Visibility.holdBack(listOf(ten), now)))
    }

    @Test fun holdBack_lasts24h_afterTheGapEnds_thenExpires() {
        val gap = BlindPeriod(1, now - 3 * hour, now - 2 * hour, "X")          // 1 h long, ended 2 h ago
        val end = gap.end!!
        assertNotNull("inside the 24 h", Visibility.holdBack(listOf(gap), end + 24 * hour - 1))
        assertNotNull("at exactly 24 h", Visibility.holdBack(listOf(gap), end + 24 * hour))
        assertNull("24 h + 1 ms: expired", Visibility.holdBack(listOf(gap), end + 24 * hour + 1))
        assertTrue("the calm claim returns", Visibility.fullyObservedNow(VisibilityState.OBSERVING, listOf(gap), end + 24 * hour + 1))
        assertFalse("not during the hold-back", Visibility.fullyObservedNow(VisibilityState.OBSERVING, listOf(gap), end + 24 * hour))
    }

    @Test fun noFalseAllClear_duringHoldBack_orWhenNotObserving_orStorageBad() {
        val gap = BlindPeriod(1, now - 2 * hour, now - hour, "X")
        VisibilityState.entries.forEach { s ->
            assertFalse("$s during the hold-back", Visibility.fullyObservedNow(s, listOf(gap), now))
        }
        VisibilityState.entries.filter { it != VisibilityState.OBSERVING }.forEach { s ->
            assertFalse("$s is never fully observed", Visibility.fullyObservedNow(s, emptyList(), now))
        }
        assertFalse("storage problem", Visibility.fullyObservedNow(VisibilityState.OBSERVING, emptyList(), now, storageOk = false))
        assertTrue("control: observing, no gaps", Visibility.fullyObservedNow(VisibilityState.OBSERVING, emptyList(), now))
    }

    @Test fun holdBack_takesTheLatest_andNeverNeedsADismiss() {
        val older = BlindPeriod(1, now - 20 * hour, now - 19 * hour, "X")
        val newer = BlindPeriod(2, now - 3 * hour, now - 2 * hour, "X", noticeSeen = true, noticeDismissed = true)
        assertEquals("a stored 'dismissed' flag changes nothing: nothing is shown", 2L, Visibility.holdBack(listOf(older, newer), now)!!.id)
    }

    // ------------------------------------------------------------ A18: the trust notification (matrix 14, 37 to 39)

    @Test fun trustNotification_onlyWhileBlindNow_neverForAnEndedGap() {
        val live = BlindPeriod(1, now - 31 * min, null, "X")
        assertTrue(Visibility.trustDue(live, now, inRiyo = false))
        assertFalse("ended gap: never, even 31 minutes long", Visibility.trustDue(live.copy(end = now), now, false))
        assertFalse("ended gap, 5 hours", Visibility.trustDue(BlindPeriod(2, now - 6 * hour, now - hour, "X"), now, false))
        assertFalse("under 30 min", Visibility.trustDue(live.copy(start = now - 29 * min), now, false))
        assertFalse("already posted", Visibility.trustDue(live.copy(notified = true), now, false))
        assertFalse("lost while in Riyo", Visibility.trustDue(live.copy(suppressed = true), now, false))
        assertFalse("user is in Riyo", Visibility.trustDue(live, now, true))
    }
}
