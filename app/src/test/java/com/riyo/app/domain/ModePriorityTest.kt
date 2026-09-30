package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.DAY
import com.riyo.app.domain.Fixtures.event
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.ModePolicy
import com.riyo.app.domain.engine.ModeTreatment
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same notification gets different attention treatment depending on the mode. */
class ModePriorityTest {
    private fun ctx(m: AttentionMode) = ModeContext(m)
    private fun t(n: RiyoNotification, m: AttentionMode) = ModePolicy.decide(n, ctx(m), now).treatment
    private fun where(n: RiyoNotification, m: AttentionMode): String {
        val plan = AttentionPlanner.planWithGuard(listOf(n), now, zone, ctx(m))
        return AttentionBucket.entries.firstOrNull { n in plan[it] }?.name ?: if (n in plan.heldBack) "QUIET" else "NONE"
    }

    private val work = note(space = Category.WORK, level = PriorityLevel.IMPORTANT, minutesAgo = 30)
    private val social = note(space = Category.SOCIAL, level = PriorityLevel.IMPORTANT, minutesAgo = 30)
    private val personal = note(space = Category.PERSONAL, level = PriorityLevel.IMPORTANT, minutesAgo = 30)
    private val money = note(space = Category.FINANCE, level = PriorityLevel.IMPORTANT, minutesAgo = 30,
        event = event(EventType.DEBIT, amount = 2_000.0))

    @Test fun normalIsTheUnchangedBaseline() {
        listOf(work, social, personal, money).forEach { n ->
            assertEquals(ModeTreatment.SURFACE, t(n, AttentionMode.NORMAL))
            assertEquals(AttentionPlanner.planWithGuard(listOf(n), now, zone).buckets,
                AttentionPlanner.planWithGuard(listOf(n), now, zone, ModeContext.NORMAL).buckets)
        }
    }

    @Test fun workModeKeepsWorkAndQuietsDistractions() {
        assertEquals("TODAY", where(work, AttentionMode.WORK))
        assertEquals("QUIET", where(social, AttentionMode.WORK))
        assertEquals("LATER", where(personal, AttentionMode.WORK))
        assertEquals("TODAY", where(money, AttentionMode.WORK))
    }

    @Test fun workModeBringsUsefulWorkRequestsForwardButNeverStraightToNow() {
        val request = note(space = Category.WORK, level = PriorityLevel.NORMAL, minutesAgo = 10,
            event = event(EventType.WORK_REQUEST)).copy(reasonCodes = setOf(Reason.WORK_REQUEST))
        assertEquals("NONE", where(request, AttentionMode.NORMAL))             // Normal: just "useful"
        assertEquals(ModeTreatment.BRING_FORWARD, t(request, AttentionMode.WORK))
        assertEquals("TODAY", where(request, AttentionMode.WORK))
    }

    @Test fun focusDefersWorkAndPersonalAndQuietsNoise() {
        assertEquals("LATER", where(work, AttentionMode.FOCUS))
        assertEquals("LATER", where(personal, AttentionMode.FOCUS))
        assertEquals("QUIET", where(social, AttentionMode.FOCUS))
        assertEquals("TODAY", where(money, AttentionMode.FOCUS))               // Money lets through in Focus
    }

    @Test fun sleepHoldsEverythingOrdinary() {
        listOf(work, social, personal, money).forEach { assertEquals("QUIET", where(it, AttentionMode.SLEEP)) }
    }

    @Test fun weekendDefersWorkOnly() {
        assertEquals("LATER", where(work, AttentionMode.WEEKEND))
        assertEquals("TODAY", where(social, AttentionMode.WEEKEND))
        assertEquals("TODAY", where(personal, AttentionMode.WEEKEND))
    }

    @Test fun timeSensitiveItemsSurfaceInEveryMode() {
        val dueSoon = note(space = Category.WORK, event = event(EventType.BILL_DUE, dueAt = now + 2 * 3_600_000L), minutesAgo = 10)
        val meetingMoved = note(space = Category.WORK, event = event(EventType.MEETING_CHANGE), minutesAgo = 20)
        AttentionMode.entries.forEach { m ->
            assertEquals(m.name, "NOW", where(dueSoon, m))
            assertEquals(m.name, "NOW", where(meetingMoved, m))
        }
        val dueNextWeek = note(space = Category.WORK, event = event(EventType.BILL_DUE, dueAt = now + 7 * DAY), minutesAgo = 10)
        assertEquals("QUIET", where(dueNextWeek, AttentionMode.SLEEP))           // not genuinely urgent
    }

    @Test fun lowValueItemsNeverEnterAttentionInAnyMode() {
        val noise = note(space = Category.SOCIAL, level = PriorityLevel.NOISE)
        AttentionMode.entries.forEach { assertEquals("NONE", if (where(noise, it) == "QUIET") "NONE" else where(noise, it)) }
        assertTrue(AttentionPlanner.planWithGuard(listOf(noise), now, zone, ctx(AttentionMode.FOCUS)).heldBack.isEmpty())
    }
}
