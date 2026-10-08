package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg.UBER
import com.riyo.app.domain.Msg.group
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.Msg.whatsapp
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.EventStage
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.Explainer
import com.riyo.app.domain.engine.NoiseFingerprint
import com.riyo.app.domain.engine.RideStage
import com.riyo.app.domain.engine.TextSignals
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pre-Phase-3 understanding: ride started, Hinglish money, one payment across apps, event-aware reasons, time and noise. */
class PrePhase3IntelligenceTest {
    private val sms = "com.google.android.apps.messaging"
    private val hdfc = "com.snapwork.hdfc"
    private fun uber(title: String, minutesAgo: Long) = run(Msg.app(UBER, "Uber", title, "", minutesAgo))

    // ---------------------------------------------------------------- Ride "started"

    @Test fun tripStartedIsAStageAndLeavesNowBehind() {
        assertEquals(RideStage.STARTED, TextSignals.extract("Your trip has started", "").rideStage)
        val assigned = uber("Your driver has been assigned", 30)
        val arriving = uber("Your driver is 2 minutes away", 15)
        val started = uber("Your trip has started", 5)
        val ride = EventThreads.link(listOf(assigned, arriving, started)).getValue(started.id)
        assertEquals(EventStage.RIDE_STARTED, ride.stage)
        assertFalse(ride.isComplete)
        assertEquals("Trip started", started.event?.title)
        // In the cab: nothing left to act on, and the "arriving" alert has been overtaken.
        assertTrue(AttentionPlanner.planWithGuard(listOf(assigned, arriving, started), now, zone).all.isEmpty())
    }

    // ---------------------------------------------------------------- Hinglish money

    @Test fun hinglishPaymentFailureIsProtected() {
        val failed = run(Msg.app(sms, "Messages", "AX-HDFCBK", "Aapka Rs 500 ka payment fail ho gaya. Ref 123456"))
        assertEquals(EventType.PAYMENT_FAILED, failed.event?.type)
        assertTrue(failed.needsAttention)
        assertTrue(AttentionPlanner.isSafetyCritical(failed))
    }

    @Test fun hinglishDebitAndCredit() {
        assertTrue(TextSignals.extract("AX-SBIINB", "Aapke account se Rs 1,200 kat gaye").isDebit)
        assertTrue(TextSignals.extract("PhonePe", "Rs 300 ka refund aa gaya").isCredit)
        assertTrue(TextSignals.extract("Bhai", "Payment fail ho gaya, dobara bhejo").urgent)
    }

    // ---------------------------------------------------------------- One payment, several apps

    private val smsDebit = run(Msg.app(sms, "Messages", "AX-HDFCBK", "Rs.2,500 debited from A/c XX1234 to Swiggy on 30-09", 10))
    private val appDebit = run(Msg.app(hdfc, "HDFC Bank", "HDFC Bank", "₹2,500 spent on your card XX1234 at Swiggy", 6))

    @Test fun sameDebitFromTwoAppsIsOneEvent() {
        val threads = EventThreads.link(listOf(smsDebit, appDebit))
        val t = threads.getValue(appDebit.id)
        assertEquals(EventKind.TRANSACTION, t.kind)
        assertEquals(2, t.updates)
        assertEquals("Same payment reported by 2 apps", t.context)
        val plan = AttentionPlanner.planWithGuard(listOf(smsDebit, appDebit), now, zone)
        assertEquals(1, plan.all.count { it.id == smsDebit.id || it.id == appDebit.id })
    }

    @Test fun twoPaymentsAreNotMerged() {
        // Same app, same amount: two real payments, never one.
        val again = run(Msg.app(sms, "Messages", "AX-HDFCBK", "Rs.2,500 debited from A/c XX1234 to Zomato on 30-09", 4))
        assertNotEquals(EventThreads.link(listOf(smsDebit, again)).getValue(again.id).key, EventThreads.link(listOf(smsDebit, again)).getValue(smsDebit.id).key)
        // Different amount across apps: not the same payment.
        val other = run(Msg.app(hdfc, "HDFC Bank", "HDFC Bank", "₹900 spent on your card XX1234 at Uber", 6))
        assertEquals(1, EventThreads.link(listOf(smsDebit, other)).getValue(other.id).updates)
    }

    // ---------------------------------------------------------------- Event-aware "why"

    @Test fun explanationStartsFromTheEvent() {
        val booked = uber("Your Uber is booked", 40)
        val assigned = uber("Your driver has been assigned", 30)
        val arriving = uber("Your driver is 2 minutes away", 3)
        val thread = EventThreads.link(listOf(booked, assigned, arriving)).getValue(arriving.id)
        val why = Explainer.explain(arriving, now, zone, thread).because
        assertEquals("Active ride", why[0])
        assertEquals("Driver assigned → Driver arriving (3 updates)", why[1])
        assertTrue(why.contains("Your driver is arriving"))
        assertTrue(why.none { it.any(Char::isDigit) && it.contains("score", ignoreCase = true) })
    }

    // ---------------------------------------------------------------- Work hours

    @Test fun workHoursNudgeWorkButNeverOverrideUrgency() {
        val msg = group("Sales Team", "Please share the deck with the client")
        val weekday = run(msg, day = 3, hour = 11)
        val saturdayNight = run(msg, day = 6, hour = 21)
        assertTrue(Reason.WORK_HOURS in weekday.reasonCodes)
        assertTrue(Reason.OFF_HOURS in saturdayNight.reasonCodes)
        assertTrue(weekday.score > saturdayNight.score)
        val urgent = run(group("Sales Team", "URGENT: client call moved to 9 PM tonight"), day = 6, hour = 21)
        assertFalse(Reason.OFF_HOURS in urgent.reasonCodes)
        assertTrue(urgent.needsAttention)
        // Unknown day (as in older tests): no time-of-day treatment at all.
        assertFalse(run(msg).reasonCodes.any { it == Reason.WORK_HOURS || it == Reason.OFF_HOURS })
    }

    // ---------------------------------------------------------------- Noise fingerprinting

    @Test fun fingerprintIgnoresNumbers() {
        assertEquals(NoiseFingerprint.of("Swiggy", "Your order #123 is 2 min away!"), NoiseFingerprint.of("Swiggy", "Your order #98765 is 15 min away"))
        assertNotEquals(NoiseFingerprint.of("App", "Your daily summary is ready"), NoiseFingerprint.of("App", "Your password was changed"))
    }

    @Test fun repeatedPatternYouNeverActOnIsLowered() {
        val raw = Msg.app("com.example.fitness", "FitApp", "FitApp", "Your daily summary is ready")
        val lowered = run(raw, repeats = 6)
        assertTrue(Reason.REPEATED_TEMPLATE in lowered.reasonCodes)
        assertTrue(lowered.score < run(raw).score)
        assertFalse(Reason.REPEATED_TEMPLATE in run(raw, repeats = 6, engaged = true).reasonCodes)   // you do act on it
        assertFalse(Reason.REPEATED_TEMPLATE in run(raw, repeats = 3).reasonCodes)                   // not enough repeats
    }

    @Test fun repeatingEventsAndSafetyAreNeverLowered() {
        assertFalse(Reason.REPEATED_TEMPLATE in run(Msg.app(UBER, "Uber", "Your driver is 2 minutes away", ""), repeats = 9).reasonCodes)
        val alert = run(Msg.app(sms, "Messages", "AX-SBIINB", "New login to your account from an unknown device"), repeats = 9)
        assertFalse(Reason.REPEATED_TEMPLATE in alert.reasonCodes)
        assertTrue(alert.needsAttention)
    }

    @Test fun oneAppCanStillBeLowAndNow() {
        // Fingerprinting lowers a pattern, not the app.
        val summary = run(Msg.app(UBER, "Uber", "Uber", "See what's new this week"), repeats = 8)
        val arriving = run(Msg.app(UBER, "Uber", "Your driver is 2 minutes away", ""), repeats = 8)
        assertTrue(summary.level.isFiltered)
        assertTrue(arriving.needsAttention)
    }

    // ---------------------------------------------------------------- Contacts (optional)

    @Test fun savedContactCountsOnlyWhenKnown() {
        val dm = whatsapp("Priya", "Are you free this evening?")
        assertTrue(Reason.KNOWN_CONTACT in run(dm, contact = true).reasonCodes)
        assertFalse(Reason.KNOWN_CONTACT in run(dm, contact = null).reasonCodes)
        // DIO V1 (DD-3, 2026-10-08): in a group the member who wrote may be a saved contact. The code is recorded so a
        // mention can be KNOWN, but it carries no points: the +8 stays for direct messages only.
        val fromContact = run(group("Family", "Dinner at 8", from = "Priya"), contact = true)
        val unknown = run(group("Family", "Dinner at 8", from = "Priya"), contact = null)
        assertTrue(Reason.KNOWN_CONTACT in fromContact.reasonCodes)
        assertFalse(Reason.KNOWN_CONTACT in unknown.reasonCodes)
        assertEquals(unknown.score, fromContact.score)
    }
}
