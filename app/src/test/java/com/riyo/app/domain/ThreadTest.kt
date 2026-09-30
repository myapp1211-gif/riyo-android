package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg.group
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.ThreadResolver
import com.riyo.app.domain.engine.ThreadSummary
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Home renders THREADS: several notifications from one person / conversation in one app are one
 * card. Synthetic numbers and text only.
 */
class ThreadTest {
    private val wab = "com.whatsapp.w4b"
    private val personA = "+91 90000 00001"
    private val personB = "+91 90000 00002"

    private fun dm(from: String, text: String = "Synthetic message", minutesAgo: Long = 10, pkg: String = wab,
                   level: PriorityLevel = PriorityLevel.IMPORTANT, state: AttentionState = AttentionState.OPEN) =
        note(level = level, space = Category.PERSONAL, minutesAgo = minutesAgo, title = from, text = text,
            app = "WhatsApp Business", pkg = pkg, sender = from, state = state)

    private fun plan(items: List<RiyoNotification>) = AttentionPlanner.planWithGuard(items, now, zone)
    private fun time(t: Long) = "t${(now - t) / MIN}"

    // ------------------------------------------------------------------ ThreadResolver

    @Test fun sameSenderSameAppIsOneThread() {
        assertEquals(ThreadResolver.threadId(dm(personA, "one")), ThreadResolver.threadId(dm(personA, "two")))
    }

    @Test fun differentSendersAreDifferentThreads() {
        assertNotEquals(ThreadResolver.threadId(dm(personA)), ThreadResolver.threadId(dm(personB)))
    }

    @Test fun samePersonInAnotherAppIsAnotherThread() {
        assertNotEquals(ThreadResolver.threadId(dm(personA)), ThreadResolver.threadId(dm(personA, pkg = "com.whatsapp")))
    }

    @Test fun sameGroupIsOneThreadWhoeverWrites() {
        val a = run(group("Sales Team", "Client call at 4", from = "Ravi"))
        val b = run(group("Sales Team", "Sure", from = "Asha"))
        val other = run(group("Family", "Dinner at 8", from = "Ravi"))
        assertEquals(ThreadResolver.threadId(a), ThreadResolver.threadId(b))
        assertNotEquals(ThreadResolver.threadId(a), ThreadResolver.threadId(other))
    }

    @Test fun messageTextNeverDefinesTheThread() {
        val id = ThreadResolver.threadId(dm(personA, "a very particular synthetic sentence"))
        assertFalse(id.contains("particular"))
        assertEquals(id, ThreadResolver.threadId(dm(personA, "something else entirely")))
    }

    @Test fun anAppIsNeverOneThread() {
        val a = note(pkg = "com.example.shop", title = "Sale", text = "x")
        val b = note(pkg = "com.example.shop", title = "Sale", text = "x")
        assertNotEquals(ThreadResolver.threadId(a), ThreadResolver.threadId(b))
        assertFalse(ThreadResolver.isConversation(ThreadResolver.threadId(a)))
    }

    @Test fun codesAndMoneyStayOnTheirOwn() {
        val otp = note(sender = "AX-BANK", title = "AX-BANK", event = Fixtures.event(EventType.OTP))
        val otp2 = note(sender = "AX-BANK", title = "AX-BANK", event = Fixtures.event(EventType.OTP))
        assertNotEquals(ThreadResolver.threadId(otp), ThreadResolver.threadId(otp2))
    }

    // ------------------------------------------------------------------ Aggregation in Attention

    @Test fun fourMessagesFromOneSenderAreOneCard() {
        val items = (1..4).map { dm(personA, "message $it", minutesAgo = 20L - it) }
        val p = plan(items)
        assertEquals(1, p.all.size)
        val t = p.attentionThread(p.all.single())
        assertEquals(4, t.count)
        assertEquals(items.map { it.id }.toSet(), t.ids.toSet())
        assertEquals(4, p.allMembers.size)
    }

    @Test fun anotherSenderIsASecondCard() {
        val p = plan((1..4).map { dm(personA, minutesAgo = 20L - it) } + dm(personB))
        assertEquals(2, p.all.size)
        assertEquals(listOf(1, 4), p.all.map { p.attentionThread(it).count }.sorted())
    }

    @Test fun countAndLatestTimeAreReal() {
        val items = listOf(dm(personA, minutesAgo = 30), dm(personA, minutesAgo = 12), dm(personA, minutesAgo = 3))
        val t = plan(items).let { it.attentionThread(it.all.single()) }
        assertEquals(3, t.count)
        assertEquals(now - 3 * MIN, t.latestAt)
        assertEquals(now - 30 * MIN, t.firstAt)
        val s = ThreadSummary.of(t, now, ::time)
        assertEquals("3 new messages", s.countLine)
        assertEquals("t30 – t3", s.timeLine)
        assertEquals("+91 ••••• ••001", s.title)             // a number is masked on the card
        assertEquals("WhatsApp Business", s.appName)
    }

    @Test fun oneMessageSaysLatestActivity() {
        val t = plan(listOf(dm(personA, minutesAgo = 7))).let { it.attentionThread(it.all.single()) }
        val s = ThreadSummary.of(t, now, ::time)
        assertEquals("1 new message", s.countLine)
        assertEquals("Latest activity · t7", s.timeLine)
    }

    @Test fun threadTakesItsMostImportantMember() {
        val items = listOf(dm(personA, level = PriorityLevel.NORMAL, minutesAgo = 2), dm(personA, level = PriorityLevel.CRITICAL, minutesAgo = 20))
        val p = plan(items)
        val t = p.attentionThread(p.all.single())
        assertEquals(PriorityLevel.CRITICAL, t.level)
        assertEquals(PriorityLevel.CRITICAL, t.lead.level)
        assertEquals(2, t.count)
    }

    @Test fun handledDismissedAndExpiredMembersAreNotCounted() {
        val items = listOf(
            dm(personA, minutesAgo = 9), dm(personA, minutesAgo = 8),
            dm(personA, minutesAgo = 7, state = AttentionState.HANDLED),
            dm(personA, minutesAgo = 6, state = AttentionState.DISMISSED),
            dm(personA, minutesAgo = 5, state = AttentionState.EXPIRED),
        )
        val t = plan(items).let { it.attentionThread(it.all.single()) }
        assertEquals(2, t.count)
        assertTrue(t.members.all { it.state == AttentionState.OPEN })
    }

    @Test fun aFullyHandledThreadLeavesHome() {
        val p = plan((1..3).map { dm(personA, state = AttentionState.HANDLED) } + (1..2).map { dm(personB, state = AttentionState.DISMISSED) })
        assertTrue(p.all.isEmpty())
    }

    @Test fun nowLimitCountsThreadsNotMessages() {
        // Two people in each of 4 groups; the NOW limit applies to the 4 conversations, not 8 messages.
        val items = (1..4).flatMap { g -> listOf("Ravi", "Asha").map { run(group("Sales Team $g", "Client meeting moved to ${g + 1} PM.", from = it)) } }
        val p = plan(items)
        assertEquals(AttentionPlanner.NOW_LIMIT, p[AttentionBucket.NOW].size)
        assertEquals(4, p.all.size)                 // four conversations, nothing hidden
        assertEquals(4, p.all.map { ThreadResolver.threadId(it) }.toSet().size)
        assertEquals(1, p.movedToToday)
    }

    @Test fun safetyStaysInNowAndSeparate() {
        val otp = note(level = PriorityLevel.CRITICAL, sender = "AX-BANK", title = "AX-BANK", event = Fixtures.event(EventType.OTP), minutesAgo = 1)
        val chats = (1..4).flatMap { g -> (1..2).map { run(group("Sales Team $g", "Client meeting moved to ${g + 1} PM.")) } }
        val p = plan(chats + otp)
        assertTrue(otp in p[AttentionBucket.NOW])
        assertEquals(1, p.attentionThread(otp).count)
    }

    // ------------------------------------------------------------------ Privacy

    @Test fun collapsedThreadCardShowsNoMessageText() {
        val secret = "zq-synthetic-private-body"
        val items = (1..3).map { dm(personA, "$secret $it", minutesAgo = 10L - it) }
        val t = plan(items).let { it.attentionThread(it.all.single()) }
        val s = ThreadSummary.of(t, now, ::time)
        listOf(s.title, s.appName, s.countLine.orEmpty(), s.timeLine, s.levelLabel, s.why).forEach {
            assertFalse("\"$it\" shows message text", it.contains(secret))
        }
    }

    @Test fun nonChatThreadHasNoCountLine() {
        val shop = note(pkg = "com.example.shop", app = "Shop", title = "Order", text = "zq-body")
        val t = plan(listOf(shop)).let { it.attentionThread(it.all.single()) }
        val s = ThreadSummary.of(t, now, ::time)
        assertNull(s.countLine)
        assertFalse(s.title.contains("zq-body"))
    }
}
