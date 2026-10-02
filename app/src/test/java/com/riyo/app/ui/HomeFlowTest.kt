package com.riyo.app.ui

import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.behaviour.Habit
import com.riyo.app.domain.behaviour.HabitKind
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionThread
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.EventStage
import com.riyo.app.domain.engine.LiveEvent
import com.riyo.app.domain.engine.ThreadSummary
import com.riyo.app.domain.engine.Upcoming
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.ZoneId

/** Home's Attention Flow (F*): placement only, from what the domain already decided. Synthetic data. */
class HomeFlowTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = Fixtures.now
    private val day = 86_400_000L

    private fun home(n: RiyoNotification, bucket: AttentionBucket, members: List<RiyoNotification> = listOf(n), id: String = "n:${n.id}"): HomeThread {
        val t = AttentionThread(id, n, members)
        return HomeThread(n, t, ThreadSummary.of(t, now, { "6:41 PM" }), bucket)
    }
    private fun ride(lead: Long, pkg: String = "com.ubercab", now: Boolean = true) = LiveEvent("ride:$lead", EventKind.RIDE,
        if (now) EventStage.RIDE_ARRIVING else EventStage.RIDE_BOOKED, emptyList(), null, false, false, "Uber", pkg, this.now - 3 * 60_000L, lead, 1)
    private fun due(n: RiyoNotification, at: Long, label: String = "Bill") =
        Upcoming("due:${n.id}", label, "Fri", at, at < now, n.appName, n.packageName, n.id, EventType.BILL_DUE)
    private fun flow(
        current: List<LiveEvent> = emptyList(), approaching: List<LiveEvent> = emptyList(), urgent: List<HomeThread> = emptyList(),
        waiting: List<HomeThread> = emptyList(), upcoming: List<Upcoming> = emptyList(), routines: List<FlowObject> = emptyList(),
    ) = HomeFlow.of(current, approaching, urgent, waiting, emptyList(), upcoming, emptyList(), routines = routines, now = now, zone = zone)

    @Test fun f1_nowHoldsWhatNeedsYou_andEventsInMotion_withTheSourceApp() {
        val mom = Fixtures.note(level = PriorityLevel.IMPORTANT, title = "Mom", sender = "Mom", app = "WhatsApp", pkg = "com.whatsapp", text = "Call me")
        val bands = flow(current = listOf(ride(999)), urgent = listOf(home(mom, AttentionBucket.NOW, id = "c:wa:Mom")))
        val now = bands[0].objects
        assertEquals(listOf(FlowKind.THREAD, FlowKind.EVENT), now.map { it.kind })
        assertEquals("com.whatsapp", now[0].packageName); assertEquals("WhatsApp", now[0].appName)
        assertEquals("com.ubercab", now[1].packageName); assertEquals("Driver arriving", now[1].title)
        assertFalse("never the message text", now.any { it.title.contains("Call me") || it.detail?.contains("Call me") == true })
    }

    @Test fun f2_atMostThreeShown_theRestAreMore() {
        val threads = (1..5).map { home(Fixtures.note(level = PriorityLevel.IMPORTANT, app = "App$it", pkg = "p$it"), AttentionBucket.NOW) }
        val b = flow(urgent = threads)[0]
        assertEquals(5, b.objects.size); assertEquals(3, b.shown.size); assertEquals(2, b.more)
    }

    @Test fun f3_laterIsOnlyFutureThings_neverOffers() {
        val bill = Fixtures.note(level = PriorityLevel.IMPORTANT, app = "HDFC Bank", pkg = "com.hdfc")
        val soon = Fixtures.note(level = PriorityLevel.IMPORTANT, app = "Airtel", pkg = "com.airtel")
        val old = Fixtures.note(level = PriorityLevel.IMPORTANT, app = "Gmail", pkg = "com.google.gm", minutesAgo = 30 * 60)
        val bands = flow(upcoming = listOf(due(bill, now + 4 * day), due(soon, now + 2 * 3_600_000L)),
            waiting = listOf(home(old, AttentionBucket.LATER)))
        assertEquals("due in 4 days → LATER", listOf("com.hdfc"), bands[2].objects.map { it.packageName })
        assertTrue("due today → NEXT", bands[1].objects.any { it.packageName == "com.airtel" })
        assertTrue("an older open thing with no date stays NEXT, never LATER", bands[1].objects.any { it.packageName == "com.google.gm" })
        assertTrue("LATER holds only dates, dated threads and routines", bands[2].objects.all { it.kind in setOf(FlowKind.DUE, FlowKind.THREAD, FlowKind.ROUTINE) })
    }

    @Test fun f4_oneRealThingIsOneObject() {
        val rideNote = Fixtures.note(level = PriorityLevel.IMPORTANT, app = "Uber", pkg = "com.ubercab")
        val bill = Fixtures.note(level = PriorityLevel.IMPORTANT, app = "HDFC Bank", pkg = "com.hdfc", event = Fixtures.event(EventType.BILL_DUE, dueAt = now + 4 * day))
        val bands = flow(current = listOf(ride(rideNote.id)), urgent = listOf(home(rideNote, AttentionBucket.NOW)),
            upcoming = listOf(due(bill, now + 4 * day)), waiting = listOf(home(bill, AttentionBucket.LATER)))
        assertEquals("the ride thread folds into the ride", 1, bands[0].objects.size)
        assertEquals("the bill is shown once", 1, bands.flatMap { it.objects }.count { it.leadId == bill.id })
    }

    @Test fun f5_aRoutineIsANoticedPattern_neverACommitment() {
        val sunday = Habit("weekly:in.swiggy.android:SUNDAY:20", "in.swiggy.android", HabitKind.WEEKLY, 20, DayOfWeek.SUNDAY, 2, 14)
        val daily = Habit("daily:com.game", "com.game", HabitKind.DAILY, 22, null, 12, 14)
        val r = HomeFlow.routines(listOf(sunday to "Swiggy", daily to "Game"), now = now, zone = zone)
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).dayOfWeek
        if (today == DayOfWeek.SUNDAY) assertTrue("today's pattern is Home's observation, not LATER", r.isEmpty())
        else {
            assertEquals(1, r.size)
            val o = r.single()
            assertTrue(o.predicted); assertEquals(FlowKind.ROUTINE, o.kind); assertEquals(FlowZone.LATER, o.zone)
            assertEquals("in.swiggy.android", o.packageName); assertEquals("Swiggy, usually around 8 PM", o.title)
        }
        assertTrue("a daily habit is never 'further ahead'", r.none { it.packageName == "com.game" })
    }

    @Test fun f6_nothing_isQuiet() {
        assertTrue(flow().all { it.objects.isEmpty() })
    }

    @Test fun f7_safetyFirstInNow() {
        val chat = Fixtures.note(level = PriorityLevel.IMPORTANT, app = "WhatsApp", pkg = "com.whatsapp", sender = "Asha", title = "Asha")
        val fraud = Fixtures.note(level = PriorityLevel.CRITICAL, app = "HDFC Bank", pkg = "com.hdfc", event = Fixtures.event(EventType.SUSPICIOUS))
        val b = flow(urgent = listOf(home(chat, AttentionBucket.NOW), home(fraud, AttentionBucket.NOW)))[0]
        assertEquals("com.hdfc", b.objects.first().packageName)
    }
}
