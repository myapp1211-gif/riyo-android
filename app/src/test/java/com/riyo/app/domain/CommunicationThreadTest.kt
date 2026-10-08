package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.engine.CommunicationThreads
import com.riyo.app.domain.engine.Instances
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.ScoringContext
import com.riyo.app.domain.engine.ThreadState
import com.riyo.app.domain.engine.Transition
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DIO V1 Communication Thread and E2 persistence (owner decision DD-1: N = 3 distinct messages, W = 15 min, direct chat,
 * KNOWN HUMAN, no disposition). Derived from rows only. Synthetic people and text.
 */
class CommunicationThreadTest {
    private val wa = Msg.WHATSAPP

    private fun dm(minutesAgo: Long, text: String, from: String = "Dad", pkg: String = wa, state: AttentionState = AttentionState.OPEN,
                   reaction: ShadeReaction = ShadeReaction.NONE, codes: Set<Reason> = emptySet()): RiyoNotification =
        note(level = PriorityLevel.NORMAL, space = Category.PERSONAL, minutesAgo = minutesAgo, title = from, text = text, app = "WhatsApp",
            pkg = pkg, sender = from, state = state).copy(reaction = reaction, reasonCodes = codes)

    private fun known(vararg rows: RiyoNotification) = CommunicationThreads.persistentFrom(rows.toList().sortedBy { it.postedAt }, known = true)
    private fun ids(known: Boolean, vararg rows: RiyoNotification) = CommunicationThreads.persistentIds(rows.toList()) { known }
    private fun state(known: Boolean, vararg rows: RiyoNotification) = CommunicationThreads.derive(rows.toList(), now) { known }.single().state

    // ------------------------------------------------------------------ DD-1 contract values

    @Test fun contractValuesArePinned() {
        assertEquals(3, CommunicationThreads.PERSISTENCE_N)
        assertEquals(15 * MIN, CommunicationThreads.PERSISTENCE_W_MS)
    }

    @Test fun threeDistinctMessagesWithinFifteenMinutes_arePersistent() {
        val a = dm(10, "Hey"); val b = dm(6, "Are you busy?"); val c = dm(1, "Please call")
        assertEquals(c.id, known(a, b, c)?.id)
        assertEquals(setOf(c.id), ids(true, a, b, c))
        assertEquals(ThreadState.PERSISTENT, state(true, a, b, c))
    }

    @Test fun twoMessages_areNotPersistent() {
        val a = dm(10, "Hey"); val b = dm(1, "Please call")
        assertNull(known(a, b))
        assertEquals(ThreadState.ACTIVE, state(true, a, b))
    }

    @Test fun threeMessagesOverSixteenMinutes_areNotPersistent_butASlidingWindowStillCounts() {
        val a = dm(16, "Hey"); val b = dm(8, "There?"); val c = dm(0, "Call me")
        assertNull("16 minutes apart", known(a, b, c))
        val d = dm(20, "Hey"); val e = dm(10, "There?"); val f = dm(4, "Call me"); val g = dm(0, "Please")
        assertEquals("d→f is 16 min, but e, f and g fall inside one 15-minute window", g.id, known(d, e, f, g)?.id)
    }

    @Test fun dispositionResetsTheCount() {
        val a = dm(12, "Hey"); val b = dm(10, "There?", reaction = ShadeReaction.OPENED)
        val c = dm(6, "Call me"); val d = dm(3, "Please call")
        assertNull("only two messages since the user opened the chat", known(a, b, c, d))
        val e = dm(1, "Where are you")
        assertEquals(e.id, known(a, b, c, d, e)?.id)
        // Handled or Not important resets too.
        assertNull(known(dm(9, "a"), dm(7, "b", state = AttentionState.HANDLED), dm(4, "c"), dm(2, "d")))
        // Riyo's own relay or tidy removal is not the user's disposition.
        assertNotNull(known(dm(9, "a", reaction = ShadeReaction.RELAYED_BY_RIYO), dm(7, "b"), dm(4, "c")))
    }

    @Test fun unknownBusinessAppSystemAndGroups_areNeverPersistent() {
        val a = dm(10, "Hey"); val b = dm(6, "There?"); val c = dm(1, "Call me")
        assertNull("unknown sender", CommunicationThreads.persistentFrom(listOf(a, b, c), known = false))
        assertTrue(ids(false, a, b, c).isEmpty())
        val biz = listOf(dm(10, "Order placed", from = "Domino's Pizza India"), dm(6, "Preparing", from = "Domino's Pizza India"), dm(1, "Out for delivery", from = "Domino's Pizza India"))
        assertNull("business sender", CommunicationThreads.persistentFrom(biz, known = true))
        val app = listOf(dm(10, "a", from = "Spotlight", pkg = "com.example.app"), dm(6, "b", from = "Spotlight", pkg = "com.example.app"), dm(1, "c", from = "Spotlight", pkg = "com.example.app"))
            .map { it.copy(sender = null) }
        assertNull("no conversation at all", CommunicationThreads.persistentFrom(app, known = true))
        val sys = listOf(dm(10, "a", pkg = "android"), dm(6, "b", pkg = "android"), dm(1, "c", pkg = "android"))
        assertNull("system sender", CommunicationThreads.persistentFrom(sys, known = true))
        val group = listOf(dm(10, "a"), dm(6, "b"), dm(1, "c")).map { it.copy(isGroupConversation = true, title = "Family") }
        assertNull("a group, whatever its volume", CommunicationThreads.persistentFrom(group, known = true))
        assertEquals(ThreadState.ACTIVE, CommunicationThreads.derive(group, now) { true }.single().state)
    }

    @Test fun duplicatesNeverCountTwice() {
        assertNull(known(dm(10, "Call me"), dm(6, "call me"), dm(1, "Call me ")))
        assertNull(known(dm(10, "Hey"), dm(6, "Hey"), dm(1, "Call me")))
        assertNotNull(known(dm(10, "Hey"), dm(6, "Hey"), dm(3, "Call me"), dm(1, "Please")))
    }

    @Test fun becomesPersistent_onlyAtTheCompletingMessage() {
        val a = dm(10, "Hey"); val b = dm(6, "There?"); val c = dm(1, "Call me"); val d = dm(0, "Please")
        assertFalse(CommunicationThreads.becomesPersistent(listOf(a), b, known = true))
        assertTrue(CommunicationThreads.becomesPersistent(listOf(a, b), c, known = true))
        assertFalse("already persistent: no second transition", CommunicationThreads.becomesPersistent(listOf(a, b, c), d, known = true))
        assertFalse(CommunicationThreads.becomesPersistent(listOf(a, b), c, known = false))
    }

    // ------------------------------------------------------------------ Decision 4 (f) and once per instance

    @Test fun persistenceIsACategoryFTransition_thenInPlace() {
        val a = dm(10, "Hey"); val b = dm(6, "There?"); val c = dm(1, "Call me"); val d = dm(0, "Please")
        assertEquals(Transition.NEW, Instances.decide(null, a, now))
        assertEquals(Transition.IN_PLACE, Instances.decide(a, b, now))
        assertEquals("the completing message starts a new instance", Transition.MEANINGFUL,
            Instances.decide(b, c, now, persistent = CommunicationThreads.becomesPersistent(listOf(a, b), c, known = true)))
        assertEquals("later messages update in place: one alert per instance", Transition.IN_PLACE,
            Instances.decide(c, d, now, persistent = CommunicationThreads.becomesPersistent(listOf(a, b, c), d, known = true)))
    }

    // ------------------------------------------------------------------ states

    @Test fun statesFollowTheOwnerList() {
        assertEquals(ThreadState.NEW, state(true, dm(1, "Hey")))
        assertEquals(ThreadState.ACTIVE, state(true, dm(5, "Hey"), dm(1, "There?")))
        assertEquals(ThreadState.REACHED, state(true, dm(5, "Hey"), dm(1, "Call me", reaction = ShadeReaction.RELAYED_BY_RIYO, codes = setOf(Reason.REACH_OUT_ASK))))
        assertEquals(ThreadState.SETTLED, state(true, dm(5, "Hey", state = AttentionState.HANDLED), dm(1, "Call me", state = AttentionState.HANDLED)))
        assertEquals(ThreadState.LAPSED, state(true, dm(50 * 60, "Hey"), dm(49 * 60, "There?")))
        assertEquals("the owner's six states, no others", setOf("NEW", "ACTIVE", "PERSISTENT", "REACHED", "SETTLED", "LAPSED"), ThreadState.entries.map { it.name }.toSet())
    }

    @Test fun threadIsDerivedAndReproducible() {
        val rows = listOf(dm(10, "Hey"), dm(6, "There?"), dm(1, "Call me"))
        val once = CommunicationThreads.derive(rows, now) { true }
        val again = CommunicationThreads.derive(rows.reversed(), now) { true }
        assertEquals(once.single().state, again.single().state)
        assertEquals(once.single().members.map { it.id }, again.single().members.map { it.id })
        assertTrue(once.single().signals.contains(Reason.THREAD_PERSISTENT))
    }

    @Test fun threadPersistentIsNeverStoredOnARow() {
        val p = NotificationProcessor()
        listOf("Call me", "Are you there?", "Hey", "URGENT call me now", "Please call back").forEach { text ->
            val codes = p.process(RawNotification("k", wa, "WhatsApp", "Dad", text, sender = "Dad", androidCategory = "msg", postedAt = now), ScoringContext()).priority.codes
            assertFalse(text, Reason.THREAD_PERSISTENT in codes)
            assertFalse(Reason.store(codes).contains("THREAD_PERSISTENT"))
        }
    }
}
