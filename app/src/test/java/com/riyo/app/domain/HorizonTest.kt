package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.engine.Horizon
import com.riyo.app.domain.engine.HorizonLayer
import com.riyo.app.domain.engine.LiveEvents
import com.riyo.app.domain.engine.PulseLevel
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Home's horizon: NOW is current reality only. The pulse is how much deserves you (never a score),
 * and when nothing does, Home says so. Synthetic texts only.
 */
class HorizonTest {
    /** The old call, with the single needs-you count the Home flow would give (urgent threads + the people object) and an allowed all-clear. */
    private fun hz(urgent: Int, critical: Int, live: List<com.riyo.app.domain.engine.LiveEvent>, waitingPeople: Int, next: Int, held: Int, folded: Int = 0, invites: Int = 0, worth: Int = 0) =
        Horizon.of(urgent, critical, live, waitingPeople, next, held, folded, invites, worth,
            needsYou = urgent + (if (waitingPeople > 0) 1 else 0) + live.count { it.alert && !it.done }, allClearAllowed = true)

    private var id = 0L
    private fun msg(pkg: String, app: String, title: String, text: String, minutesAgo: Long): RiyoNotification =
        Msg.run(Msg.app(pkg, app, title, text, minutesAgo)).copy(id = 40_000L + id++)
    private fun live(items: List<RiyoNotification>, at: Long = now) = LiveEvents.of(items, at, max = 20)

    @Test fun quietIsSaidPlainlyAndDoesNotMove() {
        val v = hz(0, 0, emptyList(), 0, 0, 0)
        assertEquals(PulseLevel.STILL, v.pulse)
        assertEquals("Nothing needs you.", v.centre); assertEquals("Go live your life.", v.sub)
        assertEquals(HorizonLayer.NOW, v.start)
        val withNext = hz(0, 0, emptyList(), 0, 2, 40)
        assertEquals(PulseLevel.STILL, withNext.pulse)
        assertEquals("opens where something is", HorizonLayer.NEXT, withNext.start)
        assertEquals("2 coming up next. Nothing urgent.", withNext.sub)
        assertEquals("kept quietly is not attention", 0, withNext.later)
        assertEquals("40 kept out of your way", withNext.keptLine)
        assertEquals(2, hz(0, 0, emptyList(), 0, 0, 0, worth = 2).later)
        assertEquals(null, v.keptLine)
    }

    @Test fun thePulseFollowsWhatDeservesYou() {
        val arriving = live(listOf(msg("in.swiggy.android", "Swiggy", "On the way", "Your order #SW1 is arriving. Your delivery partner is 2 mins away.", 3)))
        assertEquals(1, arriving.size)
        val gentle = hz(0, 0, arriving, 0, 0, 0)
        assertEquals(PulseLevel.GENTLE, gentle.pulse)
        assertEquals("Food order · Arriving", gentle.centre)
        assertEquals(1, gentle.now)
        assertEquals(PulseLevel.GENTLE, hz(0, 0, emptyList(), 3, 0, 0).pulse)
        assertEquals(PulseLevel.PRESENT, hz(1, 0, emptyList(), 0, 0, 0).pulse)
        assertEquals("1 thing needs you", hz(1, 0, emptyList(), 0, 0, 0).centre)
        assertEquals(PulseLevel.STRONG, hz(3, 0, emptyList(), 0, 0, 0).pulse)
        val safety = hz(1, 1, emptyList(), 0, 0, 0)
        assertEquals(PulseLevel.STRONG, safety.pulse); assertEquals("One of them is about your safety.", safety.sub)
        // People waiting are one compact object in NOW, not one item per person.
        assertEquals(1, hz(0, 0, emptyList(), 9, 0, 0).now)
    }

    // ------------------------------------------------------------------ event trust: NOW is current reality

    @Test fun aDeliveredOrderNeverReachesNow() {
        val arriving = msg("com.google.android.apps.messaging", "Messages", "Swiggy", "Your food order #SW9001 is arriving. Your delivery partner is 2 mins away.", 15)
        val delivered = msg("in.swiggy.android", "Swiggy", "Delivered", "Your food order #SW9001 has been delivered. Enjoy your meal!", 2)
        val events = live(listOf(arriving, delivered))
        val v = hz(0, 0, events.filter { !it.done }, 0, 0, 0)
        assertEquals(0, v.now); assertEquals(PulseLevel.STILL, v.pulse)
    }

    @Test fun aStaleOrderLeavesNowWithoutBeingCalledDelivered() {
        val arriving = msg("in.swiggy.android", "Swiggy", "On the way", "Your order #SW9002 is arriving. Your delivery partner is 3 mins away.", 10)
        assertEquals(1, hz(0, 0, live(listOf(arriving)), 0, 0, 0).now)
        val later = now + 3 * 60 * MIN
        val v = hz(0, 0, live(listOf(arriving), later).filter { !it.done }, 0, 0, 0)
        assertEquals("stale: gone from NOW", 0, v.now)
        assertFalse(v.centre.contains("Delivered"))
    }

    @Test fun aPromotionIsNeverAnEventInNow() {
        val promo = msg("com.myntra.android", "Myntra", "Dream it, unbox at sunrise!", "Place your order tonight, delivered right by 6–9 AM!", 5)
        assertTrue(live(listOf(promo)).isEmpty())
        assertEquals(0, hz(0, 0, live(listOf(promo)), 0, 0, 0).now)
    }

    @Test fun oneRealThingIsOneObject() {
        val ride = live(listOf(msg("com.ubercab", "Uber", "Ride update", "Your driver is arriving. Toyota KA01 2345 is 3 mins away.", 3)))
        assertEquals(1, ride.size)
        val lead = ride.single().leadId
        // The thread that IS the ride folds into it; an unrelated thread stands alone.
        assertEquals(listOf(1), Horizon.standalone(listOf(listOf(lead, 7L), listOf(99L)), ride))
        val v = hz(2, 0, ride, 0, 0, 0, folded = 1)
        assertEquals("ride + the other thread", 2, v.now)
        assertEquals("both still count for the pulse", PulseLevel.PRESENT, v.pulse)
        assertEquals("2 things need you", v.centre)
    }

    @Test fun nowIsWhatIsInMotionNextIsWhatIsApproaching() {
        val shipped = live(listOf(msg("com.synthetic.shop", "ShopKart", "Shipped", "Your package with order #OD5550001 has shipped.", 60)))
        val out = live(listOf(msg("com.synthetic.shop", "ShopKart", "Out for delivery", "Your package with order #OD5550002 is out for delivery.", 30)))
        val ride = live(listOf(msg("com.ubercab", "Uber", "Ride update", "Your driver is arriving. Toyota KA01 2345 is 3 mins away.", 3)))
        assertFalse("a parcel in transit is approaching", Horizon.isNow(shipped.single()))
        assertTrue(Horizon.isNow(out.single()))
        assertTrue(Horizon.isNow(ride.single()))
    }

    @Test fun aRideBookedForLaterIsNextAndAnInvitationIsGentle() {
        val booked = live(listOf(msg("com.ubercab", "Uber", "Ride booked", "Your ride is booked for tomorrow at 6:00 AM. We'll assign a driver closer to the time.", 30)))
        booked.singleOrNull()?.let { assertFalse("booked for later: NEXT, ${it.stage}", Horizon.isNow(it)) }
        val invite = hz(0, 0, emptyList(), 0, 0, 0, invites = 1)
        assertEquals(1, invite.now)
        assertEquals(PulseLevel.STILL, invite.pulse)
        assertEquals("Nothing urgent.", invite.centre)
    }

    @Test fun theWordsNeverGrade() {
        val all = listOf(hz(0, 0, emptyList(), 0, 0, 0), hz(5, 2, emptyList(), 4, 3, 100), hz(0, 0, emptyList(), 2, 1, 0))
        val banned = Regex("(?i)score|points|streak|level|rank|good job|bad|behind|overdue for you|too many")
        all.forEach { v -> assertFalse(v.description, banned.containsMatchIn(v.description)) }
        assertEquals("7h 22m", Horizon.longest((7 * 60 + 22) * 60_000L))
        assertEquals("just now", Horizon.longest(20_000L))
    }
}
