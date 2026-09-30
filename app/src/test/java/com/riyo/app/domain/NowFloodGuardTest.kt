package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.HOUR
import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.event
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.AttentionBucket.LATER
import com.riyo.app.domain.engine.AttentionBucket.NOW
import com.riyo.app.domain.engine.AttentionBucket.TODAY
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.RuleBasedEventExtractor
import com.riyo.app.domain.engine.ScoringContext
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NowFloodGuardTest {
    private val processor = NotificationProcessor(extractor = RuleBasedEventExtractor(zone))

    private fun real(pkg: String, app: String, title: String, text: String, minutesAgo: Long): RiyoNotification {
        val raw = RawNotification("r$title$minutesAgo", pkg, app, title, text, postedAt = now - minutesAgo * MIN)
        val p = processor.process(raw, ScoringContext(hourOfDay = 10))
        return RiyoNotification(0, raw.key, pkg, app, title, text, null, raw.postedAt, p.classification.category,
            p.priority.score, p.priority.level, p.priority.reasons, isRead = false, isPinned = false, feedback = 0,
            isDemo = false, event = p.event)
    }

    private fun planOf(items: List<RiyoNotification>) = AttentionPlanner.planWithGuard(items, now, zone)

    @Test fun oneCriticalEventIsInNow() {
        val plan = planOf(listOf(note(level = PriorityLevel.CRITICAL, minutesAgo = 5)))
        assertEquals(1, plan[NOW].size)
        assertEquals(0, plan.movedToToday)
    }

    @Test fun fiveImportantNowCandidatesBecomeThreeNowAndTwoToday() {
        val changes = (1..5).map { note(event = event(EventType.MEETING_CHANGE), minutesAgo = it * 10L, space = Category.WORK) }
        val plan = planOf(changes)
        assertEquals(AttentionPlanner.NOW_LIMIT, plan[NOW].size)
        assertEquals(2, plan.movedToToday)
        assertEquals(5, plan.all.size)                                   // nothing hidden
        assertEquals(changes.sortedByDescending { it.postedAt }.take(3), plan[NOW])   // newest changes stay
        assertTrue(plan[TODAY].take(2).all { it in changes })            // overflow leads TODAY
    }

    @Test fun twentyNormalItemsNeverReachNow() {
        val normal = (1..20).map { note(level = PriorityLevel.NORMAL, minutesAgo = it.toLong()) }
        val plan = planOf(normal)
        assertTrue(plan.all.isEmpty())
    }

    @Test fun safetyEventsAreNeverDemoted() {
        val fraud = (1..4).map { note(event = event(EventType.SUSPICIOUS), level = PriorityLevel.CRITICAL, minutesAgo = it.toLong()) }
        val failed = note(event = event(EventType.PAYMENT_FAILED), minutesAgo = 3)
        val meetings = (1..3).map { note(event = event(EventType.MEETING_CHANGE), minutesAgo = 20L + it, space = Category.WORK) }
        val plan = planOf(fraud + failed + meetings)
        assertEquals(5, plan[NOW].size)                                  // all safety items, over the limit
        assertTrue((fraud + failed).all { it in plan[NOW] })
        assertTrue(meetings.none { it in plan[NOW] })                    // NOW is full of safety: others wait in TODAY
        assertEquals(3, plan.movedToToday)
    }

    @Test fun safetyComesFirstInsideNow() {
        val meeting = note(event = event(EventType.MEETING_CHANGE), minutesAgo = 1, space = Category.WORK)
        val login = note(title = "Security alert", text = "New login to your account from an unknown device", minutesAgo = 30,
            level = PriorityLevel.CRITICAL, space = Category.OTHER)
        val plan = planOf(listOf(meeting, login))
        assertEquals(login, plan[NOW].first())
    }

    @Test fun multipleFinancialNotificationsStayOrderedAndBounded() {
        val items = listOf(
            real("com.google.android.apps.messaging", "Messages", "AX-SBIINB", "Rs.45,000 debited from A/c XX4521. Not you? Call 1800", 5),
            real("com.google.android.apps.messaging", "Messages", "AX-HDFCBK", "Rs.62,000 debited from A/c XX7788 to FAKE STORE", 8),
            real("com.phonepe.app", "PhonePe", "Payment request", "RAHUL K has requested Rs 2,500", 10),
            real("com.phonepe.app", "PhonePe", "Payment request", "PRIYA S has requested Rs 900", 12),
            real("com.google.android.apps.messaging", "Messages", "AX-ICICIB", "Your payment of Rs 1,200 has failed.", 15),
            real("com.snapwork.hdfc", "HDFC Bank", "HDFC Bank", "Your credit card payment of ₹12,480 is due tomorrow.", 60),
        )
        val plan = planOf(items)
        val failed = items.first { it.event?.type == EventType.PAYMENT_FAILED }
        assertTrue(failed in plan[NOW])
        assertTrue(plan[NOW].size <= AttentionPlanner.NOW_LIMIT)
        assertEquals(items.count { it.level.needsAttention }, plan.all.size)   // every important item is still somewhere
    }

    @Test fun socialAndPromotionalFloodsStayOutOfAttention() {
        val social = (1..10).map { real("com.instagram.android", "Instagram", "Instagram", "user$it liked your photo.", it.toLong()) }
        val promo = (1..10).map { real("com.flipkart.android", "Flipkart", "Big Sale", "Flat 60% off on everything. Shop now!", it.toLong()) }
        val plan = planOf(social + promo)
        assertTrue(plan.all.isEmpty())
    }

    @Test fun laterStaysLater() {
        val bill = note(event = event(EventType.BILL_DUE, dueAt = now + 5 * 24 * HOUR), minutesAgo = 30)
        assertEquals(listOf(bill), planOf(listOf(bill))[LATER])
    }
}
