package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.DAY
import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.event
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.SourceDisposition
import com.riyo.app.domain.engine.SourceRemoval
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P0 fix F-B1 (ledger OWNER-P0-ANSWERS-1012, amending V4 Decision 2):
 *  (a) the source app clearing its notification (SOURCE_CLEARED_BY_APP) leaves the Home flow like a tap: stays OPEN,
 *      never HANDLED, labelled "Removed by App"; the obligation guard still keeps obligations on Home;
 *  (b) a one-time code leaves the Home flow once its source notification is removed by the user or the app;
 *  (c) bills and other dated obligations stay until their due date; bulk clears and app visits are unchanged.
 * Synthetic items only.
 */
class P0SourceDispositionRuleTest {
    private fun RiyoNotification.removed(r: ShadeReaction) = copy(reaction = r, reactedAt = now - MIN)
    private fun onHome(n: RiyoNotification) = AttentionPlanner.plan(listOf(n), now, Fixtures.zone).isNotEmpty()

    @Test fun a_appCleared_leavesHomeFlow_staysOpen_labelledRemovedByApp() {
        val n = note(space = Category.PERSONAL).removed(ShadeReaction.CLEARED_BY_APP)
        assertTrue(SourceDisposition.SOURCE_CLEARED_BY_APP.leavesHome)
        assertTrue(AttentionLifecycle.leavesHomeFlow(n))
        assertFalse("not on Home", onHome(n))
        assertEquals(AttentionState.OPEN, AttentionLifecycle.effectiveState(n, now))
        assertEquals(AttentionLifecycle.Basis.NONE, AttentionLifecycle.basis(n, now))
        assertEquals("Removed by App", AttentionLifecycle.disposition(n).label)
        assertFalse("learning unchanged: only a tap teaches", SourceRemoval.teaches(ShadeReaction.CLEARED_BY_APP))
    }

    @Test fun a_unchanged_bulkAndRiyosTidyStayOnHome_visitLeaves() {
        assertTrue("bulk clear: no change (pending the phone experiment)", onHome(note(space = Category.PERSONAL).removed(ShadeReaction.CLEARED_IN_BULK)))
        assertTrue("app visit: leaves the Home flow (fix 3)", !onHome(note(space = Category.PERSONAL).removed(ShadeReaction.SEEN_IN_APP)))
        assertTrue("Riyo's own tidy: no change", onHome(note(space = Category.PERSONAL).removed(ShadeReaction.CLEARED_BY_RIYO)))
    }

    @Test fun a_obligationsStayOnHomeAfterAnAppClear() {
        val bill = note(event = event(EventType.BILL_DUE, dueAt = now + 3 * DAY)).removed(ShadeReaction.CLEARED_BY_APP)
        val card = note(event = event(EventType.CARD_DUE, amount = 5400.0, dueAt = now + 2 * DAY)).removed(ShadeReaction.CLEARED_BY_APP)
        val upi = note(event = event(EventType.UPI_REQUEST)).removed(ShadeReaction.CLEARED_BY_APP)
        val fraud = note(level = PriorityLevel.CRITICAL, event = event(EventType.SUSPICIOUS)).removed(ShadeReaction.CLEARED_BY_APP)
        val failed = note(level = PriorityLevel.CRITICAL, event = event(EventType.PAYMENT_FAILED)).removed(ShadeReaction.CLEARED_BY_APP)
        val login = note(level = PriorityLevel.CRITICAL, title = "New login to your account", text = "Was this you? Secure your account").removed(ShadeReaction.CLEARED_BY_APP)
        val floor = note(space = Category.PERSONAL).copy(reasonCodes = setOf(Reason.SAFETY_FLOOR)).removed(ShadeReaction.CLEARED_BY_APP)
        val pinned = note(space = Category.PERSONAL, pinned = true).removed(ShadeReaction.CLEARED_BY_APP)
        val ask = note(space = Category.PERSONAL, title = "Asha", sender = "Asha", text = "Can you send the file?").removed(ShadeReaction.CLEARED_BY_APP)
        listOf(bill, card, upi, fraud, failed, login, floor, pinned, ask).forEach { n ->
            assertFalse("${n.title}/${n.event?.type}: kept on Home", AttentionLifecycle.leavesHomeFlow(n))
            assertTrue("${n.title}/${n.event?.type}: on Home", onHome(n))
        }
    }

    @Test fun c_billStaysUntilItsDueDate() {
        val due = now + 3 * DAY
        val bill = note(event = event(EventType.BILL_DUE, dueAt = due)).removed(ShadeReaction.CLEARED_BY_APP)
        assertTrue(AttentionPlanner.isOpen(bill, due - 60 * MIN))
        assertEquals(AttentionState.OPEN, AttentionLifecycle.effectiveState(bill, due))
    }

    @Test fun b_codeLeavesHomeOnceItsNotificationIsRemoved() {
        listOf(ShadeReaction.OPENED, ShadeReaction.DISMISSED, ShadeReaction.CLEARED_BY_APP, ShadeReaction.CLEARED_IN_BULK, ShadeReaction.RELAY_DISMISSED).forEach { r ->
            val code = note(level = PriorityLevel.CRITICAL, event = event(EventType.OTP), minutesAgo = 2)
                .copy(reasonCodes = setOf(Reason.SAFETY_FLOOR)).removed(r)
            assertTrue("$r: a code leaves Home", AttentionLifecycle.leavesHomeFlow(code))
            assertFalse("$r", onHome(code))
            assertEquals("$r: still OPEN, never HANDLED", AttentionState.OPEN, AttentionLifecycle.effectiveState(code, now))
        }
    }

    @Test fun b_codeStillInTheShade_staysOnHomeUntilItsExpiry() {
        val code = note(level = PriorityLevel.CRITICAL, event = event(EventType.OTP), minutesAgo = 2)
        assertFalse(AttentionLifecycle.leavesHomeFlow(code))
        assertTrue(onHome(code))
        val old = note(level = PriorityLevel.CRITICAL, event = event(EventType.OTP), minutesAgo = 11)
        assertEquals("the 10-minute expiry still applies", AttentionState.EXPIRED, AttentionLifecycle.effectiveState(old, now))
        // Not the user's or the app's removal: unchanged.
        assertTrue("fix 3: a visit to its app takes a code out too", AttentionLifecycle.leavesHomeFlow(code.removed(ShadeReaction.SEEN_IN_APP)))
        listOf(ShadeReaction.CLEARED_BY_RIYO, ShadeReaction.RELAYED_BY_RIYO).forEach { r ->
            assertFalse("$r", AttentionLifecycle.leavesHomeFlow(code.removed(r)))
        }
    }

    @Test fun b_aPinnedCodeStaysYourDecisionWins() {
        val code = note(level = PriorityLevel.CRITICAL, event = event(EventType.OTP), minutesAgo = 2, pinned = true).removed(ShadeReaction.OPENED)
        assertFalse(AttentionLifecycle.leavesHomeFlow(code))
    }

    @Test fun noRemovalEverHandles() {
        ShadeReaction.entries.forEach { r ->
            listOf(note(space = Category.PERSONAL), note(event = event(EventType.OTP), minutesAgo = 2), note(event = event(EventType.BILL_DUE, dueAt = now + DAY))).forEach { n ->
                val s = AttentionLifecycle.effectiveState(n.removed(r), now)
                assertEquals("$r", AttentionState.OPEN, s)
            }
        }
    }
}
