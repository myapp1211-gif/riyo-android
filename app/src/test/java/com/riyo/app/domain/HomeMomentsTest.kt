package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.HOUR
import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.AttentionModel
import com.riyo.app.domain.engine.AttentionThread
import com.riyo.app.domain.engine.HomeMoments
import com.riyo.app.domain.engine.RitualKind
import com.riyo.app.domain.engine.ThreadResolver
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.ShadeReaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZonedDateTime

/** Phase 4H: the hero's moments come from real data only (Fixtures: Wed 30 Sep 2026, 10:00 IST). */
class HomeMomentsTest {
    private fun at(h: Int, m: Int = 0) = ZonedDateTime.of(2026, 9, 30, h, m, 0, 0, zone).toInstant().toEpochMilli()
    private fun meeting(h: Int, m: Int = 0, state: AttentionState = AttentionState.OPEN) =
        note(title = "Standup moved", text = "x", app = "Slack", pkg = "com.slack", state = state, event = Fixtures.event(EventType.MEETING_CHANGE, dueAt = at(h, m)))

    @Test fun dayMarksAreTodaysTimedOpenMomentsOnly() {
        val dateOnlyBill = note(title = "Bill", text = "x", event = Fixtures.event(EventType.BILL_DUE, dueAt = at(23, 59)))
        val tomorrow = note(title = "Appt", text = "x", event = Fixtures.event(EventType.APPOINTMENT, dueAt = at(15) + 24 * HOUR))
        val marks = HomeMoments.dayMarks(listOf(meeting(15), meeting(17, 30, AttentionState.HANDLED), dateOnlyBill, tomorrow), now, zone)
        assertEquals(1, marks.size)
        assertEquals("3 PM", marks.single().time); assertEquals("Meeting", marks.single().label); assertEquals(15f, marks.single().hour, 0.01f)
    }

    @Test fun clearUntilOnlyFromKnownMoments() {
        val marks = HomeMoments.dayMarks(listOf(meeting(15)), now, zone)
        assertEquals("You're clear until your 3 PM meeting.", HomeMoments.clearUntil(marks, false, now, zone))
        assertEquals("Nothing scheduled for the rest of today.", HomeMoments.clearUntil(emptyList(), false, now, zone))
        assertNull(HomeMoments.clearUntil(emptyList(), dueTodayUntimed = true, now = now, zone = zone))      // the brief says it instead
        assertEquals("Nothing scheduled for the rest of tonight.", HomeMoments.clearUntil(emptyList(), false, at(19), zone))
    }

    @Test fun theTideRisesWithWhatIsWaitingAndIsCalmWhenClear() {
        assertEquals(0f, HomeMoments.tide(0, 0), 0f)
        assertTrue(HomeMoments.tide(1, 0) > HomeMoments.tide(0, 2))
        assertTrue(HomeMoments.tide(3, 10) < 1f)
    }

    @Test fun peopleWaitingAreConversationsWithMaskedNamesAndRingsAtTheUsersPace() {
        val mom = note(level = PriorityLevel.IMPORTANT, space = Category.PERSONAL, title = "Mom", sender = "Mom", app = "WhatsApp", pkg = "com.whatsapp", minutesAgo = 60)
        val phone = note(level = PriorityLevel.IMPORTANT, space = Category.PERSONAL, title = "+91 98765 43210", sender = "+91 98765 43210", app = "WhatsApp", pkg = "com.whatsapp", minutesAgo = 20)
        val bank = note(level = PriorityLevel.IMPORTANT, title = "AX-BANK", sender = "AX-BANK", app = "Messages", event = Fixtures.event(EventType.DEBIT))
        fun t(n: com.riyo.app.domain.model.RiyoNotification) = AttentionThread(ThreadResolver.threadId(n), n, listOf(n))
        // The user usually opens Mom within 10 minutes → an hour's wait fills the ring.
        val history = (1..4).map {
            note(space = Category.PERSONAL, title = "Mom", sender = "Mom", app = "WhatsApp", pkg = "com.whatsapp", minutesAgo = 600L * it)
                .let { n -> n.copy(reaction = ShadeReaction.OPENED, reactedAt = n.postedAt + 10 * MIN) }
        }
        val people = HomeMoments.peopleWaiting(listOf(t(mom), t(phone), t(bank)), AttentionModel.learn(history, now), now)
        assertEquals(listOf("Mom", "+91 ••••• ••210"), people.map { it.name })
        assertEquals(1f, people.first().progress, 0f)
        assertFalse(people.any { it.name.contains("98765") })
    }

    @Test fun morningRitualOncePerDayWithRealNumbers() {
        val held = 14
        val r = HomeMoments.ritual(emptyList(), at(7), zone, lastSeenAt = at(7) - 10 * HOUR, seen = emptySet(), needYou = 0, held = held, keptOutToday = 0)!!
        assertEquals(RitualKind.MORNING, r.kind)
        assertEquals("While you slept: 14 held quietly, nothing urgent.", r.line)
        assertNull(HomeMoments.ritual(emptyList(), at(7), zone, at(7) - 10 * HOUR, setOf(r.key), 0, held, 0))      // shown once
        assertNull(HomeMoments.ritual(emptyList(), at(9), zone, lastSeenAt = at(8), seen = emptySet(), needYou = 0, held = held, keptOutToday = 0))   // not the first look
    }

    @Test fun eveningRitualSaysWhatHappenedAndNothingWhenNothingDid() {
        val handled = (1..3).map { note(title = "x", text = "x", state = AttentionState.HANDLED).copy(stateChangedAt = at(12)) }
        val r = HomeMoments.ritual(handled, at(21, 30), zone, at(20), emptySet(), 0, 0, keptOutToday = 32)!!
        assertEquals("You handled 3 today; 32 stayed out of your way.", r.line)
        assertNull(HomeMoments.ritual(emptyList(), at(21, 30), zone, at(20), emptySet(), 0, 0, 0))
    }
}
