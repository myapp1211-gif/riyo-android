package com.riyo.app.ui

import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.Fixtures.DAY
import com.riyo.app.domain.Fixtures.HOUR
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg
import com.riyo.app.domain.engine.AttentionInputs
import com.riyo.app.domain.engine.AttentionModel
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.engine.GlanceHealth
import com.riyo.app.domain.engine.GlanceSummary
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.Reminder
import com.riyo.app.domain.model.ReminderKind
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * One count for "N things need you" (owner 2026-10-11): the widget and the calm summary say Home's headline count, from
 * the same inputs (reminders and snoozes, "Same bill?" answers, KNOWN, learning, demotion). Synthetic data only.
 */
class SharedAttentionCountTest {
    /** Home's headline count: the urgent threads, exactly as Home builds them. */
    private fun home(items: List<RiyoNotification>, at: Long, inputs: AttentionInputs = AttentionInputs()): Int {
        val snap = Dashboard.build(items, at, zone, mode = ModeContext.NORMAL, reminders = inputs.reminders,
            billLinks = inputs.billLinks, known = inputs.known)
        return HomeUiModel.build(snap, items, at, { "t" }, "Good morning", "Riyaz", AttentionMode.NORMAL, Protection.ON, null,
            model = inputs.model, billLinks = inputs.billLinks).urgent.size
    }

    /** The widget's and the calm summary's count (both read [GlanceSummary]). */
    private fun glance(items: List<RiyoNotification>, at: Long, inputs: AttentionInputs = AttentionInputs()) =
        GlanceSummary.of(items, at, zone = zone, inputs = inputs).needYou

    private fun same(items: List<RiyoNotification>, at: Long, inputs: AttentionInputs = AttentionInputs()): Int {
        val h = home(items, at, inputs)
        assertEquals("Home and the widget say the same count", h, glance(items, at, inputs))
        return h
    }

    private fun fraud(sender: String? = null, minutesAgo: Long = 10) = note(level = PriorityLevel.CRITICAL, title = "Bank",
        text = "Suspicious transaction", sender = sender, minutesAgo = minutesAgo, event = Fixtures.event(EventType.SUSPICIOUS))

    @Test fun aSnoozeHidesTheItemEverywhereUntilItsTime() {
        val item = fraud()
        val items = listOf(item)
        assertEquals(1, same(items, now))
        val snooze = AttentionInputs(reminders = mapOf(item.id to Reminder(1, item.id, null, now + HOUR, ReminderKind.SNOOZE)))
        assertEquals("snoozed: out of Attention on every surface", 0, same(items, now, snooze))
        assertEquals("its time came: back on every surface", 1, same(items, now + 2 * HOUR, snooze))
    }

    @Test fun aReminderThatIsDueCountsEverywhere() {
        val item = note(level = PriorityLevel.NORMAL, title = "Call back", text = "x", minutesAgo = 300)
        val remind = AttentionInputs(reminders = mapOf(item.id to Reminder(2, item.id, null, now - 1, ReminderKind.REMIND)))
        assertEquals("a due reminder you set is in NOW", 1, same(listOf(item), now, remind))
    }

    @Test fun aKnownPersonReachingOutCountsTheSameEverywhere() {
        val dm = note(level = PriorityLevel.NORMAL, space = Category.PERSONAL, title = "Asha", text = "can you call me", pkg = Msg.WHATSAPP,
            sender = "Asha", minutesAgo = 5).copy(reasonCodes = setOf(Reason.REACH_OUT_ASK))
        val unknown = same(listOf(dm), now)
        val known = same(listOf(dm), now, AttentionInputs(known = { true }))
        assertEquals("nobody known: not reach-eligible", 0, unknown)
        assertEquals("KNOWN (DIO V1 DD-2): in NOW on every surface", 1, known)
    }

    @Test fun aSourceTheUserLetsWaitIsDemotedEverywhere_butSafetyNeverIs() {
        // The user said "Not important" to this sender twice: confident, low relevance (Contract v4 explicit evidence).
        val history = (1..2).map {
            note(title = "Shop", text = "x", pkg = "com.shop", sender = "Shop", minutesAgo = it * 600L, feedback = -1, state = AttentionState.DISMISSED)
        }
        val sale = note(level = PriorityLevel.CRITICAL, title = "Shop", text = "Flash sale", pkg = "com.shop", sender = "Shop", minutesAgo = 5)
        val items = history + sale
        val learned = AttentionInputs(model = AttentionModel.learn(items, now))
        assertEquals("nothing learned: in NOW", 1, same(items, now))
        assertEquals("learned: the sale waits, on every surface", 0, same(items, now, learned))
        val s = GlanceSummary.of(items, now, zone = zone, inputs = learned)
        assertEquals("as on Home, the demoted item waits instead of disappearing", 1, s.waiting - GlanceSummary.of(items, now, zone = zone).waiting)

        // The same low-relevance sender with a security alert: safety is never demoted.
        val alert = fraud(sender = "Shop").copy(packageName = "com.shop")
        val withAlert = history + alert
        assertEquals("safety stays in NOW on every surface", 1, same(withAlert, now, AttentionInputs(model = AttentionModel.learn(withAlert, now))))
    }

    @Test fun timePassingChangesTheCountTheSameWayEverywhere() {
        val items = listOf(fraud(minutesAgo = 10))
        val before = same(items, now)
        val after = same(items, now + 3 * DAY)
        assertEquals(1, before)
        assertNotEquals("the alert left NOW as time passed", before, after)
    }

    @Test fun emptyOrUnavailableNeverClaimsAllClear() {
        val inputs = AttentionInputs(known = { true }, model = AttentionModel.learn(emptyList(), now))
        assertEquals(0, same(emptyList(), now, inputs))
        assertEquals("unknown health: says what is true, not All clear", GlanceHealth.UNKNOWN.title,
            GlanceSummary.of(emptyList(), now, zone = zone, inputs = inputs).title)
        val paused = GlanceHealth.of(VisibilityState.PAUSED, null, null)
        assertNotEquals("All clear", GlanceSummary.of(emptyList(), now, zone = zone, health = paused, inputs = inputs).title)
        val storage = GlanceHealth.of(VisibilityState.OBSERVING, null, "Storage problem" to "Riyo can't read its storage.")
        assertEquals("Storage problem", GlanceSummary.of(emptyList(), now, zone = zone, health = storage, inputs = inputs).title)
        val observing = GlanceHealth.of(VisibilityState.OBSERVING, null, null)
        assertEquals("All clear only when Riyo can vouch for it", "All clear",
            GlanceSummary.of(emptyList(), now, zone = zone, health = observing, inputs = inputs).title)
    }
}
