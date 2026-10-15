package com.riyo.app.ui.dio.home

import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.behaviour.Habit
import com.riyo.app.domain.behaviour.HabitKind
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionInputs
import com.riyo.app.domain.engine.AttentionThread
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.EventStage
import com.riyo.app.domain.engine.Glimpse
import com.riyo.app.domain.engine.GlimpseKind
import com.riyo.app.domain.engine.GlanceSummary
import com.riyo.app.domain.engine.HomeGlimpsesView
import com.riyo.app.domain.engine.LiveEvent
import com.riyo.app.domain.engine.PersonWaiting
import com.riyo.app.domain.engine.ThreadSummary
import com.riyo.app.domain.engine.Upcoming
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.ui.FlowKind
import com.riyo.app.ui.FlowObject
import com.riyo.app.ui.FlowZone
import com.riyo.app.ui.HomeFlow
import com.riyo.app.ui.HomeThread
import com.riyo.app.ui.HomeUiModel
import com.riyo.app.ui.Protection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek

/**
 * Calm Home (prototype, AM-4): Home keeps exactly the planner's NOW (and anything Home counts as needing you); NEXT/LATER
 * go to Dio; Home's count stays the widget's count. Synthetic data only.
 */
class CalmHomeModelTest {
    private val now = Fixtures.now
    private val day = 86_400_000L

    private fun home(n: RiyoNotification, bucket: AttentionBucket, id: String = "n:${n.id}"): HomeThread {
        val t = AttentionThread(id, n, listOf(n))
        return HomeThread(n, t, ThreadSummary.of(t, now, { "6:41 PM" }), bucket)
    }
    private fun ride(lead: Long, inMotion: Boolean) = LiveEvent("ride:$lead", EventKind.RIDE,
        if (inMotion) EventStage.RIDE_ARRIVING else EventStage.RIDE_BOOKED, emptyList(), null, false, false, "Uber", "com.ubercab", now - 3 * 60_000L, lead, 1)
    private fun due(n: RiyoNotification, at: Long) = Upcoming("due:${n.id}", "Bill", "Fri", at, at < now, n.appName, n.packageName, n.id, EventType.BILL_DUE)
    private fun person() = PersonWaiting("c:wa:Asha", 77, "Asha", "A", "WhatsApp", 3 * 3_600_000L, 0.6f, true)

    private fun bands(
        current: List<LiveEvent> = emptyList(), approaching: List<LiveEvent> = emptyList(), urgent: List<HomeThread> = emptyList(),
        waiting: List<HomeThread> = emptyList(), people: List<PersonWaiting> = emptyList(), upcoming: List<Upcoming> = emptyList(),
        invites: List<FlowObject> = emptyList(), routines: List<FlowObject> = emptyList(),
    ) = HomeFlow.of(current, approaching, urgent, waiting, people, upcoming, emptyList(), invites, routines, now = now, zone = zone)

    @Test fun nowIsExactlyHomesNow_inPlannerOrder() {
        val mom = Fixtures.note(level = PriorityLevel.IMPORTANT, title = "Mom", sender = "Mom", app = "WhatsApp", pkg = "com.whatsapp", text = "Call me")
        val moment = FlowObject("moment:1", FlowZone.NOW, FlowKind.INVITE, null, "Moments", "Asha's birthday", "Today", "", needsYou = false)
        val b = bands(current = listOf(ride(999, true)), urgent = listOf(home(mom, AttentionBucket.NOW, "c:wa:Mom")), people = listOf(person()), invites = listOf(moment))
        val calm = CalmHome.of(b)
        assertEquals(b[0].objects, calm.now)
        assertEquals(listOf(FlowKind.THREAD, FlowKind.EVENT, FlowKind.WAITING, FlowKind.INVITE), calm.now.map { it.kind })
        assertTrue(calm.inDio.isEmpty())
        assertFalse("never the message text", calm.now.any { it.title.contains("Call me") || it.detail?.contains("Call me") == true })
    }

    @Test fun nextAndLaterMoveToDio_routinesAreLeftOut() {
        val soon = Fixtures.note(level = PriorityLevel.IMPORTANT, app = "Airtel", pkg = "com.airtel")
        val far = Fixtures.note(level = PriorityLevel.IMPORTANT, app = "HDFC Bank", pkg = "com.hdfc")
        val old = Fixtures.note(level = PriorityLevel.IMPORTANT, app = "Gmail", pkg = "com.google.gm", minutesAgo = 30 * 60)
        val routine = HomeFlow.routines(listOf(Habit("weekly:in.swiggy.android:SUNDAY:20", "in.swiggy.android", HabitKind.WEEKLY, 20, DayOfWeek.SUNDAY, 2, 14) to "Swiggy"),
            now = now, zone = zone)
        val b = bands(approaching = listOf(ride(555, false)), upcoming = listOf(due(soon, now + 2 * 3_600_000L), due(far, now + 4 * day)),
            waiting = listOf(home(old, AttentionBucket.LATER)), routines = routine)
        val calm = CalmHome.of(b)
        assertTrue("nothing in NOW: the calm Home shows no NOW lines", calm.isEmpty)
        val ahead = (b[1].objects + b[2].objects).filter { it.kind != FlowKind.ROUTINE }
        assertEquals(ahead.map { it.key }.toSet(), calm.inDio.map { it.key }.toSet())
        assertTrue(calm.inDio.none { it.needsYou })
        assertEquals(routine.size, calm.routinesLeftOut)
        assertTrue("routines are Fio's predictions: never sent to Dio", calm.inDio.none { it.kind == FlowKind.ROUTINE })
        assertEquals("What's coming up and what's in progress is in Dio.", CalmHome.dioEntryLine(calm))
    }

    @Test fun anythingHomeCountsAsNeedingYou_staysOnHome_evenOutsideNow() {
        // A dated item without an OD-1 window, overdue: HomeFlow puts it in NEXT but counts it as needing you.
        val late = Fixtures.note(level = PriorityLevel.IMPORTANT, app = "Airtel", pkg = "com.airtel")
        val b = bands(upcoming = listOf(due(late, now - 3_600_000L)))
        assertTrue("precondition: a needs-you object outside NOW", b[1].objects.any { it.needsYou })
        val calm = CalmHome.of(b)
        assertEquals(HomeFlow.needsYou(b), calm.needsYou)
        assertEquals(listOf(late.id), calm.now.map { it.leadId })
        assertTrue("Dio never receives a needs-you object (V4:340)", calm.inDio.none { it.needsYou })
        assertEquals("Needs you now", calm.hint)
    }

    @Test fun capIsHomesCap() {
        val threads = (1..5).map { home(Fixtures.note(level = PriorityLevel.IMPORTANT, app = "App$it", pkg = "p$it"), AttentionBucket.NOW) }
        val calm = CalmHome.of(bands(urgent = threads))
        assertEquals(HomeFlow.CAP, calm.shown.size); assertEquals(2, calm.more)
    }

    @Test fun emptyHome_hasNoNow_andTheEntryStillLeadsToDio() {
        val calm = CalmHome.of(bands())
        assertTrue(calm.isEmpty); assertEquals(0, calm.needsYou); assertEquals("Now", calm.hint)
        assertEquals("Your digital world and today's signal are in Dio.", CalmHome.dioEntryLine(calm))
    }

    @Test fun linesOpenWhereHomeOpensThem() {
        val single = Fixtures.note(level = PriorityLevel.IMPORTANT, app = "HDFC Bank", pkg = "com.hdfc")
        val b = bands(urgent = listOf(home(single, AttentionBucket.NOW)), people = listOf(person()),
            invites = listOf(FlowObject("moment:3", FlowZone.NOW, FlowKind.INVITE, null, "Moments", "x", null, "", needsYou = false),
                FlowObject("lio:4", FlowZone.NOW, FlowKind.INVITE, null, "Lio", "Dinner", null, "", needsYou = false)))
        val t = CalmHome.of(b).now.map(CalmHome::target)
        assertEquals(listOf(CalmTarget.Item(single.id), CalmTarget.Waiting, CalmTarget.Moments, CalmTarget.Lio), t)
    }

    @Test fun lifeSignalKeepsPersonalGlimpses_dropsTheNotificationCount() {
        val v = HomeGlimpsesView(listOf(Glimpse(GlimpseKind.SPIO, "48", "48 notifications"), Glimpse(GlimpseKind.SRIO, "2h", "Screen time"),
            Glimpse(GlimpseKind.LIO, "1", "One to confirm")), observation = "You usually open Swiggy on Sundays.")
        val p = CalmHome.personalGlimpses(v)!!
        assertEquals(listOf(GlimpseKind.SRIO, GlimpseKind.LIO), p.glimpses.map { it.kind })
        assertEquals(v.observation, p.observation)
    }

    /** AC-A3 / AD-16: the count the widget says equals the needs-you threads the calm Home shows (one plan). */
    @Test fun widgetCountEqualsTheCalmHomesNeedsYouThreads() {
        val fraud = Fixtures.note(level = PriorityLevel.CRITICAL, title = "Bank", text = "Suspicious transaction", minutesAgo = 10,
            event = Fixtures.event(EventType.SUSPICIOUS))
        val other = Fixtures.note(level = PriorityLevel.NORMAL, title = "Newsletter", text = "Weekly digest", minutesAgo = 300)
        val items = listOf(fraud, other)
        val inputs = AttentionInputs()
        val snap = Dashboard.build(items, now, zone, mode = ModeContext.NORMAL, reminders = inputs.reminders, billLinks = inputs.billLinks, known = inputs.known)
        val ui = HomeUiModel.build(snap, items, now, { "t" }, "Good morning", "Riyaz", AttentionMode.NORMAL, Protection.ON, null,
            model = inputs.model, billLinks = inputs.billLinks)
        val calm = CalmHome.of(bands(urgent = ui.urgent, waiting = ui.waiting, upcoming = ui.upcoming))
        val widget = GlanceSummary.of(items, now, zone = zone, inputs = inputs).needYou
        assertEquals(widget, calm.now.count { it.kind == FlowKind.THREAD && it.needsYou })
        assertTrue(widget > 0)
    }

    // Freeze §18 + M6 stems, Dio-banned words (V4:340, #49/AD-15, W-16), D3, scores.
    private val banned = Regex("""(?i)\b(quiet|calm|busy|busier|quieter|peace|needs you|need you|waiting on you|nothing happened|awareness|escalat|score|streak|badge|\bAI\b)""")

    @Test fun newCopyAvoidsBannedWords() {
        CalmHome.newCopy.forEach { s -> assertFalse(s, banned.containsMatchIn(s)) }
        assertTrue(CalmHome.newCopy.none { Regex("""\d""").containsMatchIn(it.replace("2.6", "")) })
    }
}
