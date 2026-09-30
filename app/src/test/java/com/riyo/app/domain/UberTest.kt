package com.riyo.app.domain

import com.riyo.app.domain.Msg.UBER
import com.riyo.app.domain.Msg.appRule
import com.riyo.app.domain.Msg.bucket
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.Msg.uber
import com.riyo.app.domain.Msg.why
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RuleAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Brief §8: one app, many levels, decided by what each notification means. */
class UberTest {
    private val promo = uber("20% off your next ride", "Use code RIDE20 this weekend")
    private val booked = uber("Your Uber is booked")
    private val assigned = uber("Your driver has been assigned", "Suresh, white hatchback")
    private val arriving = uber("Your driver is 2 minutes away")
    private val completed = uber("Trip completed. ₹428.")

    @Test fun promotionIsQuiet() {
        val p = run(promo)
        assertTrue(p.level.isFiltered)
        assertNull(p.event)
    }

    @Test fun rideBookedIsUseful() {
        val b = run(booked)
        assertEquals(PriorityLevel.NORMAL, b.level)
        assertEquals(EventType.RIDE, b.event?.type)
        assertEquals("Ride booked", b.event?.title)
    }

    @Test fun driverAssignedIsImportant() {
        val a = run(assigned)
        assertEquals(PriorityLevel.IMPORTANT, a.level)
        assertTrue(why(a).contains("Your driver has been assigned"))
    }

    @Test fun driverArrivingIsNow() {
        val a = run(arriving)
        assertTrue(a.needsAttention)
        assertEquals(AttentionBucket.NOW, bucket(a))
        assertTrue(why(a).contains("Your driver is arriving"))
    }

    @Test fun tripCompletedIsUseful() {
        val c = run(completed)
        assertEquals(PriorityLevel.NORMAL, c.level)
        assertEquals("Ride completed", c.event?.title)
    }

    @Test fun uberIsNotGloballyImportant() {
        val levels = listOf(promo, booked, assigned, arriving, completed).map { run(it).level }.toSet()
        assertTrue(levels.size >= 3)
        assertFalse(levels.all { it.needsAttention })
    }

    @Test fun quietUberStillLetsTheDriverThrough() {
        val quiet = listOf(appRule(RuleAction.QUIET, UBER))
        assertTrue(run(promo, quiet).level.isFiltered)
        assertEquals(PriorityLevel.NORMAL, run(booked, quiet).level)
        assertEquals(PriorityLevel.IMPORTANT, run(assigned, quiet).level)
        assertEquals(AttentionBucket.NOW, bucket(run(arriving, quiet)))
    }

    @Test fun ignoredUberStaysOutOfAttention() {
        val ignore = listOf(appRule(RuleAction.MUTE, UBER))
        assertEquals(PriorityLevel.NOISE, run(arriving, ignore).level)
    }
}
