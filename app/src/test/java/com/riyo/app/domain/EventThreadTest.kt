package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg.UBER
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.EventStage
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.History
import com.riyo.app.domain.engine.HistoryFilter
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Several notifications, one real-world event: the event's current state is what gets attention. */
class EventThreadTest {
    private val amazon = "in.amazon.mShop.android.shopping"
    private val indigo = "in.goindigo.android"
    private val sms = "com.google.android.apps.messaging"

    private fun uber(title: String, minutesAgo: Long) = run(Msg.app(UBER, "Uber", title, "", minutesAgo))
    private fun amazon(title: String, text: String, minutesAgo: Long) = run(Msg.app(amazon, "Amazon", title, text, minutesAgo))
    private fun flight(title: String, text: String, minutesAgo: Long) = run(Msg.app(indigo, "IndiGo", title, text, minutesAgo))
    private fun plan(items: List<com.riyo.app.domain.model.RiyoNotification>) = AttentionPlanner.planWithGuard(items, now, zone)

    // ---------------------------------------------------------------- Uber

    private val promo = uber("20% off your next ride", 60)
    private val booked = uber("Your Uber is booked", 40)
    private val assigned = uber("Your driver has been assigned", 30)
    private val arriving = uber("Your driver is 2 minutes away", 3)

    @Test fun rideUpdatesAreOneEvent() {
        val threads = EventThreads.link(listOf(promo, booked, assigned, arriving))
        assertNull(threads[promo.id])                                              // a promotion is not part of the ride
        val ride = threads.getValue(arriving.id)
        assertEquals(EventKind.RIDE, ride.kind)
        assertEquals(listOf(booked, assigned, arriving), ride.items)
        assertEquals(EventStage.RIDE_ARRIVING, ride.stage)
        assertEquals(ride, threads[booked.id])
    }

    @Test fun onlyTheCurrentStateIsInAttention() {
        val p = plan(listOf(promo, booked, assigned, arriving))
        assertTrue(assigned.needsAttention)                                        // important on its own...
        assertEquals(listOf(arriving), p.all)                                      // ...but the ride has moved on
        assertEquals(AttentionBucket.NOW, p.buckets.entries.single().key)
        assertEquals(3, p.threadOf(arriving)!!.updates)
        assertEquals(1, p.superseded)
    }

    @Test fun completedRideLeavesAttentionButStaysInHistory() {
        val completed = uber("Trip completed. ₹428.", 1)
        val all = listOf(booked, assigned, arriving, completed)
        val ride = EventThreads.link(all).getValue(completed.id)
        assertTrue(ride.isComplete)
        assertTrue(plan(all).all.isEmpty())
        assertEquals(4, History.select(all, HistoryFilter.ALL, "", now).size)     // nothing deleted
        // Superseding is not a lifecycle state: the older update is still OPEN.
        assertEquals(AttentionState.OPEN, AttentionLifecycle.effectiveState(arriving, now))
    }

    @Test fun aNewRideAfterACompletedOneIsANewEvent() {
        val done = uber("Trip completed. ₹200.", 90)
        val next = uber("Your driver has been assigned", 10)
        val threads = EventThreads.link(listOf(uber("Your Uber is booked", 120), done, next))
        assertNotEquals(threads.getValue(done.id).key, threads.getValue(next.id).key)
        assertEquals(listOf(next), plan(listOf(done, next)).all)
    }

    // ---------------------------------------------------------------- Amazon

    @Test fun parcelFromPlacedToDelivered() {
        val placed = amazon("Order placed", "Thanks for your order #402-5551234-7654321", 3 * 24 * 60)
        val shipped = amazon("Shipped", "Order #402-5551234-7654321 has been shipped", 2 * 24 * 60)
        val out = amazon("Arriving today", "Your package is out for delivery. Order #402-5551234-7654321", 180)
        val threads = EventThreads.link(listOf(placed, shipped, out))
        val parcel = threads.getValue(out.id)
        assertEquals(EventKind.DELIVERY, parcel.kind)
        assertEquals(listOf(EventStage.ORDER_PLACED, EventStage.SHIPPED, EventStage.OUT_FOR_DELIVERY), parcel.stages)
        assertEquals("Package delivery · Out for delivery · 3 updates", parcel.summary)

        val delivered = amazon("Delivered", "Your package was delivered. Order #402-5551234-7654321", 5)
        val done = EventThreads.link(listOf(placed, shipped, out, delivered)).getValue(delivered.id)
        assertEquals(EventStage.DELIVERED, done.stage)
        assertTrue(done.isComplete)
    }

    @Test fun twoOrdersAreNotMerged() {
        val a = amazon("Shipped", "Order #402-1111111-0000001 has been shipped", 60)
        val b = amazon("Shipped", "Order #402-2222222-0000002 has been shipped", 50)
        val threads = EventThreads.link(listOf(a, b))
        assertNotEquals(threads.getValue(a.id).key, threads.getValue(b.id).key)
        // An update without an order number can't be placed between two open orders: it stays on its own.
        val vague = amazon("Arriving today", "Your package is out for delivery", 10)
        val withVague = EventThreads.link(listOf(a, b, vague))
        assertEquals(1, withVague.getValue(vague.id).updates)
    }

    // ---------------------------------------------------------------- Flight

    @Test fun flightUpdatesLinkByPnrAndFlightNumber() {
        val booking = flight("Booking confirmed", "PNR K7LM2Q, 6E 2134 BLR to DEL", 2 * 24 * 60)
        val gate = flight("Gate changed", "6E 2134 now departs from gate 14", 40)
        val boarding = flight("Now boarding", "6E 2134 is now boarding at gate 14", 5)
        val other = flight("Booking confirmed", "PNR Q9XY7Z, 6E 501 DEL to BOM", 30)
        val threads = EventThreads.link(listOf(booking, gate, boarding, other))
        val trip = threads.getValue(boarding.id)
        assertEquals(listOf(EventStage.TRAVEL_BOOKED, EventStage.GATE_CHANGED, EventStage.BOARDING), trip.stages)
        assertEquals(1, threads.getValue(other.id).updates)
        assertTrue(boarding in plan(listOf(booking, gate, boarding)).all)
        assertFalse(gate in plan(listOf(booking, gate, boarding)).all)
    }

    // ---------------------------------------------------------------- Payments & protection

    @Test fun failedPaymentIsNeverSupersededByARefund() {
        val failed = run(Msg.app(sms, "Messages", "AX-HDFCBK", "Your payment of Rs 1,200 has failed.", 60))
        val refund = run(Msg.app(sms, "Messages", "AX-HDFCBK", "Refund of Rs 1,200 for your failed transaction has been credited.", 10))
        val threads = EventThreads.link(listOf(failed, refund))
        assertEquals(EventKind.PAYMENT, threads.getValue(refund.id).kind)
        assertEquals(2, threads.getValue(refund.id).updates)
        assertFalse(EventThreads.isSuperseded(failed, threads))
        assertTrue(failed in plan(listOf(failed, refund)).all)                     // the user decides, not Riyo
    }

    @Test fun pinnedOlderUpdatesStay() {
        val pinned = assigned.copy(isPinned = true)
        assertTrue(pinned in plan(listOf(booked, pinned, arriving)).all)
    }

    @Test fun unrecognisedItemsAreNeverMerged() {
        val a = Fixtures.note(space = Category.SHOPPING, pkg = amazon, title = "Title", text = "Text")
        val b = Fixtures.note(space = Category.SHOPPING, pkg = amazon, title = "Title", text = "Text")
        assertTrue(EventThreads.link(listOf(a, b)).isEmpty())
    }

    // ---------------------------------------------------------------- Counts elsewhere agree

    @Test fun spacesCountTheEventOnce() {
        val all = listOf(booked, assigned, arriving)
        val travel = Dashboard.summarizeSpaces(all, now, zone).single { it.space == Category.TRAVEL_DELIVERY }
        assertEquals(1, travel.needsAttention)
    }

    /** Device session 11: one memo is shared by every link in a reconnect catch-up. It must never change a thread. */
    @Test fun linkWithASharedMemo_isIdenticalToWithout() {
        val items = listOf(
            uber("Your Uber is booked", 200), uber("Your driver is arriving", 190), uber("Trip completed", 150),
            amazon("Shipped", "Your package with order #402-1112223 has shipped.", 3_000),
            amazon("Out for delivery", "Your package with order #402-1112223 is out for delivery.", 120),
            amazon("Delivered", "Your package with order #402-1112223 was delivered.", 10),
            flight("Check-in open", "Web check-in is open for 6E 2134, PNR ABC123.", 900),
            flight("Gate changed", "6E 2134 PNR ABC123: gate changed to 14.", 60),
            run(Msg.app("com.synthetic.news", "News", "Headlines", "Markets close higher.", 30)),
        )
        val memo = EventThreads.LinkMemo()
        // The catch-up links overlapping slices of the same rows, one per shade item; compare every slice.
        for (from in items.indices) {
            val slice = items.drop(from)
            assertEquals("slice from $from", EventThreads.link(slice), EventThreads.link(slice, memo))
        }
        assertEquals("and again with a warm memo", EventThreads.link(items), EventThreads.link(items, memo))
    }
}
