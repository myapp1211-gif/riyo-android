package com.riyo.app.ui

import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.behaviour.DayType
import com.riyo.app.domain.behaviour.TodayVsUsual
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Home V3: the Attention Command Center state, built from the existing planner (synthetic data only). */
class HomeV3Test {
    private fun wa(from: String, text: String = "Synthetic message", minutesAgo: Long = 5, level: PriorityLevel = PriorityLevel.IMPORTANT) =
        note(level = level, space = Category.PERSONAL, minutesAgo = minutesAgo, title = from, text = text, app = "WhatsApp", pkg = "com.whatsapp", sender = from)

    private fun home(items: List<RiyoNotification>, mode: AttentionMode = AttentionMode.NORMAL, vs: TodayVsUsual? = null): HomeUiState {
        val snap = Dashboard.build(items, now, zone, mode = ModeContext(mode, now - 3_600_000))
        return HomeUiModel.build(snap, items, now, { "t" }, "Good morning", "Riyaz", mode, Protection.ON, vs)
    }

    private fun threads(s: HomeUiState) = s.urgent + s.waiting

    @Test fun fourMessagesFromOneSenderAreOneThread() {
        val s = home((1..4).map { wa("Asha", "message $it", minutesAgo = 10L - it) })
        assertEquals(1, threads(s).size)
        assertEquals("4 new messages", threads(s).single().summary.countLine)
    }

    @Test fun twoSendersAreTwoThreads() {
        val s = home(listOf(wa("Asha"), wa("Asha", minutesAgo = 6), wa("Ravi")))
        assertEquals(2, threads(s).size)
        assertEquals(setOf("2 new messages", "1 new message"), threads(s).map { it.summary.countLine }.toSet())
    }

    @Test fun collapsedHomeNeverCarriesMessageText() {
        val body = "Where are you? Call me."
        val otp = note(level = PriorityLevel.CRITICAL, title = "AX-BANK", sender = "AX-BANK", text = "482913 is your OTP", app = "Messages",
            event = Fixtures.event(com.riyo.app.domain.model.EventType.OTP))
        val debit = note(level = PriorityLevel.IMPORTANT, title = "AX-BANK", sender = "AX-BANK", text = "Rs 7,450.00 debited at SHOP https://x.test/r", app = "Messages",
            event = Fixtures.event(com.riyo.app.domain.model.EventType.DEBIT, amount = 7450.0))
        val s = home(listOf(wa("Mom", body), otp, debit))
        val shown = s.strings.joinToString("\n")
        listOf(body, "Where are you", "482913", "7,450", "SHOP", "https://", "x.test").forEach { assertFalse("Home shows \"$it\"", shown.contains(it)) }
        val t = threads(s).single { it.summary.appName == "WhatsApp" }
        assertEquals("Mom", t.summary.title)
        assertEquals("1 new message", t.summary.countLine)
    }

    @Test fun quietStateIsCalmAndHasNoFakeNumbers() {
        val s = home(emptyList())
        assertEquals(AttentionMood.QUIET, s.mood)
        assertEquals("Nothing needs your attention right now.", s.headline)
        assertTrue(s.urgent.isEmpty() && s.waiting.isEmpty())
        assertNull(s.held); assertNull(s.impact)
        assertFalse(s.strings.any { it.startsWith("0 ") })
    }

    @Test fun activeStateCountsOnlyWhatNeedsYouNow() {
        val s = home(listOf(note(level = PriorityLevel.CRITICAL, title = "Payment failed", text = "x", event = Fixtures.event(com.riyo.app.domain.model.EventType.PAYMENT_FAILED))))
        assertEquals(AttentionMood.ACTIVE, s.mood)
        assertEquals("1 thing needs you now.", s.headline)
    }

    @Test fun heldQuietlyIsRealOpenLowPriorityItemsOnly() {
        val low = (1..3).map { note(level = PriorityLevel.LOW, title = "Promo $it", text = "x", minutesAgo = 20L + it) }
        val handledLow = note(level = PriorityLevel.NOISE, title = "Old promo", text = "x", state = AttentionState.HANDLED)
        val s = home(low + handledLow)
        assertEquals(3, s.held!!.count)
        assertEquals(0, s.held!!.heldByMode)
    }

    @Test fun impactIsFactualAndTimeOnlyFromTheBaseline() {
        val low = (1..2).map { note(level = PriorityLevel.NOISE, title = "Promo $it", text = "x", minutesAgo = 20) }
        val s = home(low)
        assertEquals(2, s.impact!!.keptOutToday)
        assertNull(s.impact!!.belowUsualMs)                                          // no baseline → no time claim
        assertEquals("2 low-priority items stayed out of your attention today.", HomeUiModel.keptOutLine(2))
        val withBaseline = home(low, vs = TodayVsUsual(todayMs = 60 * 60_000L, usualByNowMs = 110 * 60_000L, days = 6, type = DayType.WEEKDAY))
        assertEquals(50 * 60_000L, withBaseline.impact!!.belowUsualMs)
        val line = HomeUiModel.belowUsualLine(50 * 60_000L, DayType.WEEKDAY)
        assertEquals("Your phone use is 50m below your usual weekday by this time.", line)
        listOf("saved", "reclaimed", "blocked").forEach { assertFalse(line.contains(it)) }
    }

    @Test fun quickActionsAreOnlyExistingModes() {
        assertEquals(listOf(AttentionMode.FOCUS, AttentionMode.SLEEP), home(emptyList()).actions.map { it.mode })
        val focus = home(emptyList(), mode = AttentionMode.FOCUS).actions.map { it.mode }
        assertFalse(AttentionMode.FOCUS in focus); assertTrue(AttentionMode.NORMAL in focus)
    }

    @Test fun protectionReflectsRiyosAbilityToHelp() {
        assertEquals(Protection.ON, HomeUiModel.protection(com.riyo.app.domain.engine.VisibilityState.OBSERVING))
        assertEquals(Protection.NO_ACCESS, HomeUiModel.protection(com.riyo.app.domain.engine.VisibilityState.NO_ACCESS))
        assertEquals(Protection.PAUSED, HomeUiModel.protection(com.riyo.app.domain.engine.VisibilityState.PAUSED))
        assertEquals("unknown is never healthy", Protection.MAY_MISS, HomeUiModel.protection(com.riyo.app.domain.engine.VisibilityState.UNKNOWN))
        assertEquals(Protection.MAY_MISS, HomeUiModel.protection(com.riyo.app.domain.engine.VisibilityState.DISCONNECTED))
    }
}
