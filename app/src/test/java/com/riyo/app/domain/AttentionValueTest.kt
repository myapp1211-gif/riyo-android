package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.DAY
import com.riyo.app.domain.Fixtures.HOUR
import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.engine.AttentionDecision
import com.riyo.app.domain.engine.AttentionModel
import com.riyo.app.domain.engine.AttentionValue
import com.riyo.app.domain.engine.ComingUp
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.LiveEvents
import com.riyo.app.domain.engine.Moment
import com.riyo.app.domain.engine.NoticedKind
import com.riyo.app.domain.engine.Noticing
import com.riyo.app.domain.engine.RelevanceModel
import com.riyo.app.domain.engine.ReplyPace
import com.riyo.app.domain.engine.SelfCheck
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 4B: attention value changes with the clock and with the person (synthetic data only). */
class AttentionValueTest {
    private fun wa(from: String, minutesAgo: Long, level: PriorityLevel = PriorityLevel.IMPORTANT) =
        note(level = level, space = Category.PERSONAL, minutesAgo = minutesAgo, title = from, text = "Synthetic", app = "WhatsApp", pkg = "com.whatsapp", sender = from)

    private fun openedQuickly(n: RiyoNotification, afterMin: Long = 3) = n.copy(reaction = ShadeReaction.OPENED, reactedAt = n.postedAt + afterMin * MIN)

    // ------------------------------------------------------------ urgency

    @Test fun dueUrgencyRisesAsTheDeadlineApproaches() {
        val in4days = AttentionValue.dueUrgency(now + 4 * DAY, now)
        val tomorrow = AttentionValue.dueUrgency(now + 20 * HOUR, now)
        val inHours = AttentionValue.dueUrgency(now + 2 * HOUR, now)
        assertTrue(in4days < 0.05)
        assertTrue(tomorrow in 0.7..0.85)
        assertTrue(inHours > 0.9)
        assertEquals(1.0, AttentionValue.dueUrgency(now - HOUR, now), 0.0)
    }

    @Test fun messagesFadeAtThisUsersPaceForTheSource() {
        val fastPace = AttentionValue.ageUrgency(0.75, 2 * HOUR, paceMs = 15 * MIN)
        val defaultPace = AttentionValue.ageUrgency(0.75, 2 * HOUR, paceMs = null)
        assertTrue("a source you open in minutes goes stale sooner", fastPace < defaultPace)
    }

    @Test fun safetyAlwaysWinsEvenInSleep() {
        val fraud = note(level = PriorityLevel.CRITICAL, title = "Bank", text = "x", event = Fixtures.event(EventType.SUSPICIOUS))
        val s = AttentionValue.score(fraud, now, moment = Moment(AttentionMode.SLEEP, protectedNow = true, recentChecks = 20))
        assertEquals(AttentionDecision.NOW, s.decision)
        assertEquals(1.0, s.value, 0.0)
    }

    @Test fun interruptionCostLowersNonUrgentItems() {
        val n = note(level = PriorityLevel.NORMAL, title = "Update", text = "x", minutesAgo = 5)
        val normal = AttentionValue.score(n, now).value
        val focus = AttentionValue.score(n, now, moment = Moment(AttentionMode.FOCUS)).value
        assertTrue(focus < normal)
    }

    @Test fun reasonsAreShortAndContentFree() {
        val bill = note(title = "BESCOM", text = "Pay Rs 1,240 at https://x.test", event = Fixtures.event(EventType.BILL_DUE, amount = 1240.0, dueAt = now + 20 * HOUR))
        val s = AttentionValue.score(bill, now)
        assertEquals("Due tomorrow", s.reason)
        listOf("1,240", "https", "BESCOM").forEach { assertFalse(s.reason.contains(it)) }
    }

    // ------------------------------------------------------------ relevance

    @Test fun relevanceIsLearnedFromWhatTheUserDid() {
        val asha = (1..6).map { openedQuickly(wa("Asha", minutesAgo = it * 300L)) }
        val promo = (1..8).map {
            note(level = PriorityLevel.NORMAL, title = "Sale", text = "x", app = "ShopX", pkg = "com.shopx", minutesAgo = it * 600L)
                .copy(reaction = ShadeReaction.DISMISSED, reactedAt = now - it * 600L * MIN + MIN)
        }
        val model = RelevanceModel.learn(asha + promo, now)
        val a = RelevanceModel.of(asha.first(), model)
        val p = RelevanceModel.of(promo.first(), model)
        assertTrue(a.high); assertTrue(p.low)
    }

    @Test fun newSourcesStayNeutral() {
        val model = RelevanceModel.learn(listOf(wa("New person", 5)), now)
        val r = RelevanceModel.of(wa("New person", 5), model)
        assertEquals(0.5, r.mean, 0.001)
        assertFalse(r.confident)
    }

    @Test fun oldEvidenceDecays() {
        val old = (1..6).map { openedQuickly(wa("Ravi", minutesAgo = 60 * 24 * 60L + it)) }     // ~60 days ago
        val fresh = (1..6).map { openedQuickly(wa("Ravi", minutesAgo = it * 60L)) }
        val e1 = RelevanceModel.of(old.first(), RelevanceModel.learn(old, now)).evidence
        val e2 = RelevanceModel.of(fresh.first(), RelevanceModel.learn(fresh, now)).evidence
        assertTrue(e1 < e2 / 5)
    }

    @Test fun replyPaceIsTheMedianTimeToOpen() {
        val items = listOf(2L, 5L, 9L).map { openedQuickly(wa("Asha", minutesAgo = 100), afterMin = it) }
        assertEquals(5 * MIN, ReplyPace.learn(items).values.single())
    }

    @Test fun aSourceYouAlwaysOpenQuicklyExplainsItself() {
        val history = (1..6).map { openedQuickly(wa("Asha", minutesAgo = 200L * it), afterMin = 4) }
        val model = AttentionModel.learn(history, now)
        val s = AttentionValue.score(wa("Asha", 2), now, model)
        assertEquals("You usually open these within 4 min", s.reason)
        assertEquals(AttentionDecision.NOW, s.decision)
    }

    // ------------------------------------------------------------ live layer

    @Test fun aParcelOnItsWayIsLiveWithItsStageOnThePath() {
        val amazon = "in.amazon.mShop.android.shopping"
        val shipped = run(Msg.app(amazon, "Amazon", "Shipped", "Order #402-5551234-7654321 has been shipped", 2 * 24 * 60))
        val out = run(Msg.app(amazon, "Amazon", "Arriving today", "Your package is out for delivery. Order #402-5551234-7654321", 60))
        val live = LiveEvents.of(listOf(shipped, out), now).single()
        assertEquals(EventKind.DELIVERY, live.kind)
        assertEquals("Out for delivery", live.stage.label)
        assertEquals(2, live.stepIndex)
        assertFalse(live.done)
        assertFalse(live.steps.any { it.contains("402") })
    }

    @Test fun aDeliveredParcelLeavesAfterAShortWhile() {
        val amazon = "in.amazon.mShop.android.shopping"
        val delivered = run(Msg.app(amazon, "Amazon", "Delivered", "Your package was delivered. Order #402-5551234-7654321", 10))
        assertTrue(LiveEvents.of(listOf(delivered), now).single().done)
        val later = run(Msg.app(amazon, "Amazon", "Delivered", "Your package was delivered. Order #402-5551234-7654321", 120))
        assertTrue(LiveEvents.of(listOf(later), now).isEmpty())
    }

    @Test fun comingUpListsOpenDuesInOrderWithoutAmounts() {
        val card = note(title = "HDFC", text = "x", app = "HDFC Bank", pkg = "com.hdfc", event = Fixtures.event(EventType.CARD_DUE, amount = 12480.0, dueAt = now + 2 * DAY))
        val emi = note(title = "EMI", text = "x", app = "Bajaj", pkg = "com.bajaj", event = Fixtures.event(EventType.EMI_DUE, dueAt = now + 5 * HOUR))
        val paid = note(title = "Bill", text = "x", app = "BESCOM", pkg = "com.bescom", state = AttentionState.HANDLED, event = Fixtures.event(EventType.BILL_DUE, dueAt = now + DAY))
        val up = ComingUp.of(listOf(card, emi, paid), now, zone)
        assertEquals(listOf("EMI", "Card payment"), up.map { it.label })
        assertEquals("Today", up.first().whenLine)
        assertFalse(up.any { it.label.contains("12") || it.whenLine.contains("12,480") })
    }

    // ------------------------------------------------------------ noticing + self-check

    @Test fun riyoProposesAlwaysThroughForSomeoneYouAlwaysOpen() {
        val history = (1..8).map { openedQuickly(wa("Asha", minutesAgo = 200L * it)) }
        val n = Noticing.of(history, AttentionModel.learn(history, now), emptyList(), emptySet(), now)!!
        assertEquals(NoticedKind.ALWAYS_THROUGH, n.kind)
        assertEquals("Asha", n.who)
        assertNull(Noticing.of(history, AttentionModel.learn(history, now), emptyList(), setOf(n.key), now))   // "Not now" sticks
    }

    @Test fun riyoProposesHoldingAnAppYouNeverOpen() {
        val promos = (1..8).map {
            note(level = PriorityLevel.NORMAL, title = "Deal", text = "x", app = "ShopX", pkg = "com.shopx", minutesAgo = it * 400L)
                .copy(reaction = ShadeReaction.DISMISSED, reactedAt = now - it * 400L * MIN + MIN)
        }
        val n = Noticing.of(promos, AttentionModel.learn(promos, now), emptyList(), emptySet(), now)
        assertNotNull(n); assertEquals(NoticedKind.HOLD_QUIETLY, n!!.kind)
    }

    @Test fun selfCheckIsHonestAndOnlyWithEnoughData() {
        val held = (1..12).map { note(level = PriorityLevel.NOISE, title = "Promo", text = "x", minutesAgo = it * 60L) }
        val looked = held.take(1).map { it.copy(reaction = ShadeReaction.OPENED, reactedAt = it.postedAt + MIN) }
        val c = SelfCheck.of(looked + held.drop(1), now)
        assertEquals(12, c.heldThisWeek); assertEquals(1, c.lookedFor)
        assertEquals("This week Riyo kept 12 low-priority items out of your way. You went looking for 1 of them.", c.line)
        assertNull(SelfCheck.of(held.take(3), now).line)
    }
}
