package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.Disposition
import com.riyo.app.domain.engine.EventFreshness
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.EventStage
import com.riyo.app.domain.engine.EventStatus
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.LiveEvents
import com.riyo.app.domain.engine.ShadeTidy
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "Happening now" is current reality: a notification is evidence, never proof. Completion closes an
 * event from any source that names it, silence makes it STALE (never COMPLETED), finished events never
 * come back, and tidying the shade never changes what is true. Synthetic texts only.
 */
class StaleEventTest {
    private var id = 0L
    private val sms = "com.google.android.apps.messaging"; private val food = "in.swiggy.android"; private val shop = "com.synthetic.shop"
    private fun msg(pkg: String, app: String, title: String, text: String, minutesAgo: Long): RiyoNotification =
        run(Msg.app(pkg, app, title, text, minutesAgo)).copy(id = 20_000L + id++)
    private fun live(items: List<RiyoNotification>, at: Long = now) = LiveEvents.of(items, at, max = 20)
    private fun home(items: List<RiyoNotification>, at: Long = now) = AttentionPlanner.planWithGuard(items, at, zone).buckets.values.flatten()

    // ------------------------------------------------------------------ §28 the exact critical test

    @Test fun arrivingThenDeliveredFromAnotherSourceCompletesTheSameEvent() {
        val arriving = msg(sms, "Messages", "Swiggy", "Your food order #SW55120 is arriving. Your delivery partner is 2 mins away.", 12)
        assertEquals(EventStage.FOOD_ARRIVING, EventThreads.stageOf(arriving))
        assertEquals("Arriving", live(listOf(arriving)).single().stage.label)
        val delivered = msg(food, "Swiggy", "Delivered", "Your food order #SW55120 has been delivered. Enjoy your meal!", 2)
        val both = listOf(arriving, delivered)
        val t = EventThreads.link(both).values.distinctBy { it.key }.single()
        assertEquals("one event across the SMS and the app", 2, t.updates)
        assertEquals(EventStatus.COMPLETED, EventFreshness.status(t, now))
        assertTrue("off Happening now", live(both).isEmpty())
        assertTrue("off Attention", home(both).none { it.id == arriving.id })
        // The old "arriving" processed again (a late SMS): still finished, nothing comes back.
        val echo = msg(sms, "Messages", "Swiggy", "Your food order #SW55120 is arriving.", 1)
        assertTrue(live(both + echo).isEmpty())
        assertEquals(EventStatus.COMPLETED, EventFreshness.status(EventThreads.link(both + echo).getValue(echo.id), now))
    }

    @Test fun withoutAnOrderIdTheOneOpenMealOrderStillCloses() {
        val arriving = msg(sms, "Messages", "Order update", "Your food is arriving, your delivery partner is near.", 20)
        val delivered = msg(food, "Swiggy", "Delivered", "Your order has been delivered. Enjoy your meal!", 3)
        assertTrue(live(listOf(arriving, delivered)).isEmpty())
    }

    // ------------------------------------------------------------------ §29 missed completion → STALE, never COMPLETED

    @Test fun silenceMakesItStaleNotCompleted() {
        val arriving = msg(sms, "Messages", "Swiggy", "Your food order #SW77 is arriving. Your delivery partner is 3 mins away.", 10)
        assertEquals(1, live(listOf(arriving)).size)
        val later = now + 2 * 60 * MIN                                     // 2 h with no further word
        val t = EventThreads.link(listOf(arriving)).values.single()
        assertEquals(EventStatus.STALE, EventFreshness.status(t, later))
        assertNotEquals(EventStatus.COMPLETED, EventFreshness.status(t, later))
        assertTrue("stale: off Happening now", live(listOf(arriving), later).isEmpty())
        assertTrue("stale: off Attention", home(listOf(arriving), later).isEmpty())
        // Freshness depends on the stage: a parcel shipped yesterday is still current.
        val shipped = msg(shop, "ShopKart", "Shipped", "Your package with order #OD4455667 has shipped.", 20 * 60)
        assertEquals(1, live(listOf(shipped)).size)
    }

    // ------------------------------------------------------------------ §30 promotions

    @Test fun promotionsNeverCreateEvents() {
        listOf(
            "Dream it, unbox at sunrise!" to "Place your order tonight, delivered right by 6–9 AM!",
            "Fresh drops, delivered" to "New season styles delivered to your door. Shop now!",
            "Hungry?" to "Order now and get your favourite meal delivered in 20 mins. Limited time offer!",
        ).forEach { (t, x) ->
            val n = msg("com.myntra.android", "Myntra", t, x, 5)
            assertNull("$t / $x", EventThreads.stageOf(n))
            assertTrue(live(listOf(n)).isEmpty())
        }
    }

    // ------------------------------------------------------------------ §31 multiple orders

    @Test fun differentOrdersStaySeparate() {
        val a = msg(shop, "ShopKart", "Out for delivery", "Your package with order #OD1110001 is out for delivery.", 60)
        val b = msg(shop, "ShopKart", "Out for delivery", "Your package with order #OD2220002 is out for delivery.", 50)
        assertEquals(2, live(listOf(a, b)).size)
        val aDone = msg(shop, "ShopKart", "Delivered", "Your package with order #OD1110001 was delivered.", 5)
        val after = live(listOf(a, b, aDone))
        assertEquals("order B remains", 1, after.size)
        assertEquals(b.id, EventThreads.link(listOf(a, b, aDone)).getValue(b.id).latest.id)
    }

    @Test fun cancelledAndFailedDoNotComeBack() {
        val booked = msg("in.goindigo.android", "IndiGo", "Booking confirmed", "Your flight 6E 2131 booking is confirmed. PNR AB12CD.", 300)
        val cancelled = msg("in.goindigo.android", "IndiGo", "Cancelled", "Your flight 6E 2131 (PNR AB12CD) has been cancelled.", 200)
        val late = msg("in.goindigo.android", "IndiGo", "Check-in", "Web check-in is now open for flight 6E 2131, PNR AB12CD.", 100)
        val t = EventThreads.link(listOf(booked, cancelled, late))
        assertEquals(EventStage.TRAVEL_CANCELLED, t.getValue(late.id).stage)
        assertEquals(EventStatus.CANCELLED, EventFreshness.status(t.getValue(late.id), now))
    }

    @Test fun aNewOrderAfterAFinishedOneIsANewEvent() {
        val d1 = msg(food, "Swiggy", "Delivered", "Your order has been delivered. Enjoy your meal!", 120)
        val next = msg(food, "Swiggy", "Order confirmed", "Your order from Green Bowl Kitchen has been placed.", 10)
        assertEquals(1, live(listOf(d1, next)).size)
        assertEquals(EventKind.FOOD, live(listOf(d1, next)).single().kind)
    }

    // ------------------------------------------------------------------ notification lifecycle ≠ event lifecycle

    @Test fun notificationRemovalNeverCompletesAnEvent() {
        val out = msg(shop, "ShopKart", "Out for delivery", "Your package with order #OD9990009 is out for delivery.", 30)
        listOf(ShadeReaction.DISMISSED, ShadeReaction.CLEARED_BY_APP, ShadeReaction.CLEARED_BY_RIYO).forEach { r ->
            val removed = out.copy(reaction = r, reactedAt = now - MIN)
            assertEquals(r.name, 1, live(listOf(removed)).size)
        }
        // Riyo's own tidying is never read as you handling it.
        val tidied = out.copy(reaction = ShadeReaction.CLEARED_BY_RIYO, reactedAt = now - MIN)
        assertEquals(AttentionLifecycle.Basis.NONE, AttentionLifecycle.basis(tidied, now))
    }

    // ------------------------------------------------------------------ shade tidying policy (§22–§26)

    @Test fun tidyingIsOffByDefaultAndSafetyAlwaysWins() {
        val out = msg(shop, "ShopKart", "Out for delivery", "Your package with order #OD8880008 is out for delivery.", 30)
        val done = msg(shop, "ShopKart", "Delivered", "Your package with order #OD8880008 was delivered.", 2)
        val t = EventThreads.link(listOf(out, done))
        assertEquals("off: never", Disposition.RETAIN, ShadeTidy.decide(done, t[done.id], enabled = false))
        assertEquals("finished event: may go", Disposition.DISMISS, ShadeTidy.decide(done, t[done.id], enabled = true))
        assertEquals(Disposition.DISMISS, ShadeTidy.decide(out, t[out.id], enabled = true))
        assertEquals("still active: stays", Disposition.RETAIN, ShadeTidy.decide(out, EventThreads.link(listOf(out))[out.id], enabled = true))

        val otp = msg("com.synthetic.bank", "Synthetic Bank", "OTP", "123456 is your OTP. Valid for 10 mins.", 1)
        val fraud = msg("com.synthetic.bank", "Synthetic Bank", "Security alert", "New login to your account from an unknown device. Not you? Secure your account.", 1)
        val debit = msg("com.synthetic.bank", "Synthetic Bank", "Debited", "Rs.4,500.00 debited from A/c XX12 for UPI payment.", 1)
        val mom = run(Msg.whatsapp("Mom", "Call me now, it's urgent")).copy(id = 999)
        val unknown = msg("com.synthetic.app", "Something", "Update", "There is something new for you", 1).copy(level = PriorityLevel.NORMAL)
        listOf(otp, fraud, debit, mom, unknown).forEach { assertEquals(it.title, Disposition.RETAIN, ShadeTidy.decide(it, null, enabled = true)) }

        val wrong = msg(shop, "ShopKart", "Delivery issue", "Your package with order #OD7770007 was delivered to the wrong address.", 1)
        assertEquals("needs action: stays", Disposition.RETAIN, ShadeTidy.decide(wrong, EventThreads.link(listOf(wrong))[wrong.id], enabled = true))

        val promo = msg("com.myntra.android", "Myntra", "Sale", "Flat 60% off on top brands. Shop now!", 3).copy(level = PriorityLevel.NOISE)
        assertEquals("confident noise: may go", Disposition.DISMISS, ShadeTidy.decide(promo, null, enabled = true))
        val handled = mom.copy(state = AttentionState.HANDLED)
        assertEquals("you marked it handled", Disposition.DISMISS, ShadeTidy.decide(handled.copy(level = PriorityLevel.NORMAL), null, enabled = true))
    }
}
