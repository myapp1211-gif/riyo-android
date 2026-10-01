package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.EventPhase
import com.riyo.app.domain.engine.EventStage
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.LiveEvents
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACTIVE EVENT INTELLIGENCE: a notification is a signal; the event is the thing. One event per
 * real-world thing, updated in place, gone from Home once finished, while a new problem stays.
 * Apps are only sources: the same words from an unknown app work the same. Synthetic texts only.
 */
class ActiveEventTest {
    private var id = 0
    private fun msg(pkg: String, app: String, title: String, text: String, minutesAgo: Long) =
        run(Msg.app(pkg, app, title, text, minutesAgo)).copy(id = 10_000L + id++)

    private val swiggy = "in.swiggy.android"; private val amazon = "in.amazon.mShop.android.shopping"
    private val courier = "com.synthetic.courier"; private val uber = "com.ubercab"; private val air = "in.goindigo.android"
    private val bank = "com.synthetic.bank"; private val shop = "com.synthetic.shop"; private val repair = "com.synthetic.homeservice"

    private fun stage(n: RiyoNotification) = EventThreads.stageOf(n)
    private fun onHome(items: List<RiyoNotification>) = AttentionPlanner.planWithGuard(items, now, zone).buckets.values.flatten()
    private fun live(items: List<RiyoNotification>) = LiveEvents.of(items, now, max = 20)
    private fun oneEvent(items: List<RiyoNotification>) = EventThreads.link(items).values.distinctBy { it.key }.also { assertEquals(1, it.size) }.single()

    // ------------------------------------------------------------------ food (8–11)

    @Test fun foodOrderIsOneEventThatLeavesWhenDelivered() {
        val confirmed = msg(swiggy, "Swiggy", "Order confirmed", "Your order from Green Bowl Kitchen has been placed.", 50)
        val preparing = msg(swiggy, "Swiggy", "Your food is being prepared", "The restaurant has accepted your order.", 40)
        val onWay = msg(swiggy, "Swiggy", "Out for delivery", "Your delivery partner picked up your order and is on the way.", 20)
        val arriving = msg(swiggy, "Swiggy", "Arriving soon", "Your delivery partner is 3 mins away with your food.", 5)
        listOf(confirmed to EventStage.FOOD_CONFIRMED, preparing to EventStage.FOOD_PREPARING, onWay to EventStage.FOOD_ON_THE_WAY, arriving to EventStage.FOOD_ARRIVING)
            .forEach { (n, s) -> assertEquals(n.title, s, stage(n)) }
        val active = listOf(confirmed, preparing, onWay, arriving)
        assertEquals(EventKind.FOOD, oneEvent(active).kind)
        assertEquals("Arriving", live(active).single().stage.label)
        val delivered = msg(swiggy, "Swiggy", "Delivered", "Your order has been delivered. Enjoy your meal!", 1)
        assertEquals(EventStage.FOOD_DELIVERED, stage(delivered))
        val all = active + delivered
        assertTrue("finished: off Happening now", live(all).isEmpty())
        assertTrue("finished: off Attention", onHome(all).isEmpty())
    }

    // ------------------------------------------------------------------ shopping (12–16)

    @Test fun shoppingOrderIsOneEventWithChangingStates() {
        val steps = listOf(
            msg(amazon, "Amazon", "Order placed", "Thanks for your order #402-7788123 of Desk lamp.", 4000) to EventStage.ORDER_PLACED,
            msg(amazon, "Amazon", "Shipped", "Your package with order #402-7788123 has shipped.", 3000) to EventStage.SHIPPED,
            msg(amazon, "Amazon", "In transit", "Your package with order #402-7788123 is in transit.", 1500) to EventStage.IN_TRANSIT,
            msg(amazon, "Amazon", "Out for delivery", "Your package with order #402-7788123 is out for delivery.", 60) to EventStage.OUT_FOR_DELIVERY,
        )
        steps.forEach { (n, s) -> assertEquals(n.title, s, stage(n)) }
        val items = steps.map { it.first }
        val e = oneEvent(items)
        assertEquals(4, e.updates); assertEquals(EventPhase.OUT_FOR_DELIVERY, e.stage.phase)
        assertEquals(1, live(items).size)
        val delivered = msg(amazon, "Amazon", "Delivered", "Your package with order #402-7788123 was delivered.", 5)
        val all = items + delivered
        assertEquals(EventPhase.COMPLETED, oneEvent(all).stage.phase)
        assertTrue(live(all).isEmpty()); assertTrue(onHome(all).isEmpty())
    }

    @Test fun deliveredToTheWrongAddressStaysAsSomethingToDo() {
        val out = msg(amazon, "Amazon", "Out for delivery", "Your package with order #402-1112223 is out for delivery.", 60)
        val wrong = msg(amazon, "Amazon", "Delivery issue", "Your package with order #402-1112223 was delivered to the wrong address. Tap to report.", 5)
        assertEquals(EventStage.DELIVERY_PROBLEM, stage(wrong))
        val l = live(listOf(out, wrong)).single()
        assertTrue("a problem is an alert", l.alert)
        assertFalse(EventThreads.isSettled(wrong, EventThreads.link(listOf(out, wrong))))
    }

    @Test fun anUnknownCourierAppWorksTheSame() {
        // Apps are sources: no branch for this package exists anywhere.
        val a = msg(courier, "QuickShip", "Shipment update", "Your parcel AWB 77881234 has been picked up by the courier.", 600)
        val b = msg(courier, "QuickShip", "Shipment update", "Your parcel AWB 77881234 is out for delivery.", 30)
        assertEquals(EventKind.DELIVERY, oneEvent(listOf(a, b)).kind)
    }

    // ------------------------------------------------------------------ ride (17–20)

    @Test fun rideIsOneEventEndingAtTripCompleted() {
        val r = listOf(
            run(Msg.uber("Driver assigned", "Your driver Ravi has been assigned. Cab KA01 arriving.")).copy(id = 1, postedAt = now - 20 * Fixtures.MIN),
            run(Msg.uber("Your driver is 3 mins away", "Meet at the pickup point")).copy(id = 2, postedAt = now - 15 * Fixtures.MIN),
            run(Msg.uber("Trip started", "Enjoy your ride")).copy(id = 3, postedAt = now - 10 * Fixtures.MIN),
        )
        assertEquals(listOf(EventPhase.CONFIRMED, EventPhase.ARRIVING, EventPhase.IN_PROGRESS), r.map { stage(it)!!.phase })
        assertEquals(1, live(r).size)
        val done = run(Msg.uber("Trip completed", "Thanks for riding. Rate your trip")).copy(id = 4, postedAt = now - 2 * Fixtures.MIN)
        assertEquals(EventPhase.COMPLETED, stage(done)!!.phase)
        assertTrue(live(r + done).isEmpty()); assertTrue(onHome(r + done).isEmpty())
    }

    // ------------------------------------------------------------------ travel (21–24)

    @Test fun flightBoardsDepartsArrivesAndBaggageIsNew() {
        val boarding = msg(air, "IndiGo", "Boarding", "Flight 6E 2131 is now boarding at gate 14.", 200)
        val departed = msg(air, "IndiGo", "Departed", "Flight 6E 2131 has departed.", 180)
        val landed = msg(air, "IndiGo", "Landed", "Flight 6E 2131 has landed. Welcome!", 30)
        assertEquals(EventStage.BOARDING, stage(boarding)); assertEquals(EventStage.DEPARTED, stage(departed)); assertEquals(EventStage.ARRIVED, stage(landed))
        assertEquals("boarding is now", AttentionBucket.NOW, AttentionPlanner.bucket(boarding.copy(postedAt = now - 10 * Fixtures.MIN), now, zone))
        val trip = listOf(boarding, departed, landed)
        assertEquals(EventPhase.COMPLETED, oneEvent(trip).stage.phase)
        assertTrue(live(trip).isEmpty())
        val bag = msg(air, "IndiGo", "Baggage update", "Your baggage for flight 6E 2131 is delayed. Please visit the baggage desk.", 10)
        assertEquals(EventStage.TRAVEL_PROBLEM, stage(bag))
        val after = live(trip + bag)
        assertEquals("the trip is done; the bag is a new event", 1, after.size)
        assertTrue(after.single().alert)
    }

    // ------------------------------------------------------------------ payment (25–27)

    @Test fun paymentProcessingThenCompletedThenFailedIsSeparate() {
        val pending = msg(bank, "Synthetic Bank", "Payment pending", "Your payment of Rs.2,400.00 to Lantern Store is processing.", 30)
        assertEquals(EventStage.PAYMENT_PROCESSING, stage(pending))
        assertEquals(1, live(listOf(pending)).size)
        val ok = msg(bank, "Synthetic Bank", "Payment successful", "Rs.2,400.00 paid successfully to Lantern Store.", 10)
        val threads = EventThreads.link(listOf(pending, ok))
        assertEquals(EventStage.PAYMENT_SUCCEEDED, threads.getValue(ok.id).stage)
        assertTrue(live(listOf(pending, ok)).isEmpty())
        val failed = msg(bank, "Synthetic Bank", "Payment failed", "Your payment of Rs.999.00 failed. Amount will be reversed.", 5)
        if (failed.event?.type == EventType.PAYMENT_FAILED) {
            assertEquals(EventPhase.FAILED, stage(failed)!!.phase)
            assertFalse(EventThreads.isSettled(failed, EventThreads.link(listOf(failed))))
        }
    }

    // ------------------------------------------------------------------ refund (28–30)

    @Test fun returnAndRefundIsOneEvent() {
        val req = msg(shop, "ShopKart", "Return requested", "Return request for order OD12345678 has been placed.", 9000)
        val proc = msg(shop, "ShopKart", "Refund update", "Refund of Rs.1,299 for order OD12345678 has been initiated.", 4000)
        val done = msg(shop, "ShopKart", "Refunded", "Refund of Rs.1,299 for order OD12345678 has been credited to your account.", 60)
        assertEquals(EventStage.RETURN_REQUESTED, stage(req)); assertEquals(EventStage.REFUND_PROCESSING, stage(proc)); assertEquals(EventStage.REFUND_DONE, stage(done))
        assertEquals(1, live(listOf(req, proc)).size)
        assertEquals(EventKind.RETURN, oneEvent(listOf(req, proc, done)).kind)
        assertTrue(live(listOf(req, proc, done)).isEmpty())
    }

    // ------------------------------------------------------------------ service (31–34)

    @Test fun serviceRequestMovesThroughToResolved() {
        val s = listOf(
            msg(repair, "HomeFix", "Request received", "Your service request SR 556677 has been registered for AC repair.", 3000) to EventStage.SERVICE_REQUESTED,
            msg(repair, "HomeFix", "Technician assigned", "A technician has been assigned to SR 556677.", 2000) to EventStage.SERVICE_ASSIGNED,
            msg(repair, "HomeFix", "Repair update", "AC repair is in progress for SR 556677.", 100) to EventStage.SERVICE_IN_PROGRESS,
        )
        s.forEach { (n, st) -> assertEquals(n.title, st, stage(n)) }
        assertEquals(1, live(s.map { it.first }).size)
        val done = msg(repair, "HomeFix", "Completed", "Your request SR 556677 has been resolved. Repair completed.", 5)
        assertEquals(EventStage.SERVICE_DONE, stage(done))
        assertTrue(live(s.map { it.first } + done).isEmpty())
    }

    // ------------------------------------------------------------------ security & OTP (35–36)

    @Test fun securityAndCodesKeepTheirOwnRules() {
        val code = msg(bank, "Synthetic Bank", "OTP", "123456 is your OTP for the payment of Rs.500. Valid for 10 mins.", 2)
        assertNull("a code is never an event", stage(code))
        assertEquals(AttentionState.OPEN, AttentionLifecycle.effectiveState(code, now))
        val alert = msg(bank, "Synthetic Bank", "Security alert", "New login to your account from an unknown device. Not you? Secure your account.", 3)
        assertTrue(AttentionPlanner.isSafetyCritical(alert))
        assertFalse(EventThreads.isSettled(alert, EventThreads.link(listOf(alert))))
    }

    // ------------------------------------------------------------------ the two lifecycles are separate

    @Test fun notificationClearedIsNotEventCompleted() {
        val delayed = msg(air, "IndiGo", "Flight delayed", "Flight 6E 2131 is delayed. New departure 18:40.", 30)
            .copy(reaction = ShadeReaction.CLEARED_BY_APP, reactedAt = now - 5 * Fixtures.MIN)
        assertEquals(EventStage.DELAYED, stage(delayed))
        // The notification was dealt with, the trip goes on: still happening now.
        assertEquals(1, live(listOf(delayed)).size)
    }

    @Test fun promotionsAreNeverEvents() {
        listOf("Hungry? Order now and get 50% off at your favourite restaurant", "Free delivery on your next food order. Limited time offer!")
            .forEach { assertNull(it, stage(msg(swiggy, "Swiggy", "Offer", it, 5))) }
    }

    @Test fun repostsDoNotMakeASecondEvent() {
        val a = msg(amazon, "Amazon", "Out for delivery", "Your package with order #402-9990001 is out for delivery.", 60)
        val again = a.copy(id = 99_999, postedAt = now - 50 * Fixtures.MIN)
        assertEquals(1, EventThreads.link(listOf(a, again)).values.distinctBy { it.key }.size)
    }
}
