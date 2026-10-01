package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.engine.EventStage
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.LiveEvents
import com.riyo.app.domain.engine.TextSignals
import com.riyo.app.domain.model.EventType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Field bug (0.21.1): a shopping app's ad that merely says "delivered" showed as "Delivered" in
 * Happening now although nothing was ordered. Delivery needs real order evidence. Synthetic texts.
 */
class DeliveryPromoTest {
    private val myntra = "com.myntra.android"
    private fun shop(title: String, text: String, minutesAgo: Long = 10) = run(Msg.app(myntra, "Myntra", title, text, minutesAgo))

    private val ads = listOf(
        "Fresh drops, delivered" to "New season styles delivered to your door. Shop now!",
        "Get it delivered in 2 hours" to "Express delivery on 10,000+ styles near you",
        "Free delivery today" to "Your favourites are back in stock",
        "Delivered with love" to "Flat 60% off on top brands. Hurry!",
        "Your wishlist, delivered" to "Prices dropped on items you liked",
    )

    @Test fun adsThatSayDeliveredAreNotDeliveries() {
        ads.forEach { (t, x) ->
            assertFalse("$t / $x", TextSignals.extract(t, x).deliveryUpdate)
            val n = shop(t, x)
            assertNotEquals("$t / $x", EventType.DELIVERY, n.event?.type)
            assertEquals("$t / $x", null, EventThreads.stageOf(n))
        }
        assertTrue("nothing live from ads", LiveEvents.of(ads.map { (t, x) -> shop(t, x) }, now).isEmpty())
    }

    @Test fun realShipmentsStillTrack() {
        val shipped = shop("Your order has been shipped", "Order #MY12345678 is on its way", 120)
        val out = shop("Out for delivery", "Your package with order #MY12345678 is out for delivery", 30)
        val done = shop("Delivered", "Your order #MY12345678 has been delivered", 5)
        assertEquals(EventType.DELIVERY, done.event?.type)
        assertEquals(EventStage.DELIVERED, EventThreads.stageOf(done))
        assertEquals(EventStage.OUT_FOR_DELIVERY, EventThreads.stageOf(out))
        val live = LiveEvents.of(listOf(shipped, out, done), now)
        assertTrue("delivered: the order is finished, so it leaves Home", live.isEmpty())
        assertEquals(EventStage.DELIVERED, EventThreads.link(listOf(shipped, out, done)).getValue(done.id).stage)
    }

    @Test fun ridersAndCouriersStillCount() {
        assertTrue(TextSignals.extract("Your rider is on the way", "Arriving in 10 min").deliveryUpdate)
        assertTrue(TextSignals.extract("Out for delivery", "Our delivery partner will reach you soon").deliveryUpdate)
    }
}
