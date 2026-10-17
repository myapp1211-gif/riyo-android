package com.riyo.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A14 §2.11: the pure rule and the in-memory tally behind the noisy-channel guide. */
class NoisyChannelGuideTest {
    private val t = NoisyChannelGuide.THRESHOLD_UPDATES
    private fun c(pkg: String, ch: String, n: Int) = ChannelCount(pkg, ch, n)

    @Test fun belowTheThresholdNothingQualifies() {
        assertTrue(NoisyChannelGuide.qualifying(listOf(c("a", "x", t - 1)), emptySet()).isEmpty())
    }

    @Test fun atAndAboveTheThresholdAChannelQualifies() {
        val g = NoisyChannelGuide.qualifying(listOf(c("a", "x", t), c("b", "y", t + 30)), emptySet())
        assertEquals(listOf("b" to "y", "a" to "x"), g.map { it.packageName to it.channelId })   // most updates first
        assertEquals(listOf(t + 30, t), g.map { it.updates })
    }

    @Test fun theDefaultThresholdIsTwelve() = assertEquals(12, NoisyChannelGuide.THRESHOLD_UPDATES)

    @Test fun aDismissedChannelStaysHiddenEvenWhenItGetsLouder() {
        val declined = setOf(NoisyChannelGuide.key("a", "x"))
        assertTrue(NoisyChannelGuide.qualifying(listOf(c("a", "x", 500)), declined).isEmpty())
    }

    @Test fun twoChannelsOfOneAppAreSeparate() {
        val declined = setOf(NoisyChannelGuide.key("a", "x"))
        val g = NoisyChannelGuide.qualifying(listOf(c("a", "x", t), c("a", "y", t)), declined)
        assertEquals(listOf("y"), g.map { it.channelId })
        assertNotEquals(NoisyChannelGuide.key("a", "x"), NoisyChannelGuide.key("a", "y"))
    }

    @Test fun theKeyCarriesThePackageAndChannelAndIsNotAnotherKnownKey() {
        assertEquals("chguide:com.app:ch_1", NoisyChannelGuide.key("com.app", "ch_1"))
        assertTrue(NoisyChannelGuide.key("a", "x") != "relay_dnd_guide")
    }

    @Test fun aBlankChannelNeverQualifies() {
        assertTrue(NoisyChannelGuide.qualifying(listOf(c("a", "", 99)), emptySet()).isEmpty())
    }

    @Test fun theOrderIsStable() {
        val g = NoisyChannelGuide.qualifying(listOf(c("b", "x", t), c("a", "z", t), c("a", "y", t)), emptySet())
        assertEquals(listOf("a" to "y", "a" to "z", "b" to "x"), g.map { it.packageName to it.channelId })
    }

    @Test fun onlyOngoingKindsAreCounted() {
        assertTrue(NoisyChannelGuide.isOngoingKind(true, 0))
        assertTrue(NoisyChannelGuide.isOngoingKind(false, CaptureInput.FLAG_NO_CLEAR))
        assertTrue(NoisyChannelGuide.isOngoingKind(false, CaptureInput.FLAG_FOREGROUND_SERVICE))
        assertFalse(NoisyChannelGuide.isOngoingKind(false, CaptureInput.FLAG_GROUP_SUMMARY))
        assertFalse(NoisyChannelGuide.isOngoingKind(false, 0))
    }

    @Test fun mediaAndProgressAreNotCounted() {
        assertFalse(NoisyChannelGuide.isCountable(CaptureClass.MEDIA))
        assertFalse(NoisyChannelGuide.isCountable(CaptureClass.PROGRESS))
        assertTrue(NoisyChannelGuide.isCountable(CaptureClass.ONGOING_UNCLASSIFIED))
        assertTrue(NoisyChannelGuide.isCountable(null))
    }

    // ---- the in-memory tally

    private val hour = 3_600_000L

    @Test fun theTallyCountsUpdatesInTheLastDayOnly() {
        val tally = ChannelUpdateTally()
        val now = 100 * hour
        repeat(5) { tally.record("a", "x", now - 30 * hour + it) }      // older than a day by the time we look
        repeat(3) { tally.record("a", "x", now - hour + it) }
        assertEquals(listOf(ChannelCount("a", "x", 3)), tally.counts(now))
    }

    @Test fun recordSaysWhenAChannelNewlyReachesTheThresholdOnce() {
        val tally = ChannelUpdateTally()
        val hits = (1..t + 3).map { tally.record("a", "x", 1_000L * it) }
        assertEquals(1, hits.count { it })
        assertTrue(hits[t - 1])
    }

    @Test fun anEmptyTallyIsAnUnderCountNotAnInvention() {
        // After a restart nothing is known: no counts, so no guide can be shown on a number Riyo did not watch.
        assertTrue(ChannelUpdateTally().counts(1L).isEmpty())
    }

    @Test fun theTallyIsBounded() {
        val tally = ChannelUpdateTally(maxChannels = 3, perChannelCap = 5)
        repeat(4) { tally.record("p$it", "c", 10L + it) }
        assertEquals(3, tally.counts(1_000L).size)
        repeat(50) { tally.record("big", "c", 2_000L + it) }
        assertEquals(5, tally.counts(3_000L).first { it.packageName == "big" }.updates)
    }

    @Test fun twoChannelsOfOneAppAreCountedApart() {
        val tally = ChannelUpdateTally()
        repeat(2) { tally.record("a", "x", 10L + it) }
        tally.record("a", "y", 20L)
        assertEquals(setOf(ChannelCount("a", "x", 2), ChannelCount("a", "y", 1)), tally.counts(100L).toSet())
    }

    private fun assertNotEquals(a: Any, b: Any) = assertTrue(a != b)

    // ---- G-1: Android's auto-group summary of an ongoing child is not an update

    private val autogroupSummary = 0x400   // Notification.FLAG_AUTOGROUP_SUMMARY
    private fun verdict(isOngoing: Boolean, flags: Int) = CaptureClassifier().classify(
        CaptureInput("com.oyo", isOngoing, flags, null, "t", "x"), "com.riyo.app", paused = false)

    @Test fun anAutogroupSummaryOfAnOngoingChildIsNotCounted() {
        val flags = CaptureInput.FLAG_ONGOING_EVENT or CaptureInput.FLAG_GROUP_SUMMARY or autogroupSummary
        assertTrue(NoisyChannelGuide.isOngoingKind(true, flags))          // it passes the kind check, as seen on the phone
        val v = verdict(true, flags)
        assertEquals(CaptureClass.GROUP_SUMMARY, v.captureClass)
        assertFalse(NoisyChannelGuide.isCountable(v.captureClass))
    }

    @Test fun aPlainOngoingChildPostIsStillCounted() {
        val v = verdict(true, CaptureInput.FLAG_ONGOING_EVENT)
        assertTrue(NoisyChannelGuide.isOngoingKind(true, CaptureInput.FLAG_ONGOING_EVENT))
        assertTrue(NoisyChannelGuide.isCountable(v.captureClass))
    }

    // ---- G-2: A14 2.2(e) protected sources are never guided

    @Test fun protectedSourcesNeverQualifyAtAnyCount() {
        val pkgs = RelayPolicy.KEEP_PACKAGES + listOf("com.google.android.gms.persistent", "com.google.android.gms.location")
        pkgs.forEach { p ->
            assertTrue("$p must not be guided", NoisyChannelGuide.qualifying(listOf(c(p, "ch", 500)), emptySet()).isEmpty())
        }
    }

    @Test fun eachProtectedFamilyIsNamed() {
        listOf("com.android.cellbroadcastreceiver", "com.google.android.cellbroadcastreceiver", "android", "com.google.android.apps.adm", "com.google.android.gms")
            .forEach { assertFalse(it, NoisyChannelGuide.isGuidable(it)) }
        assertTrue(NoisyChannelGuide.isGuidable("com.oyo"))
    }
}
