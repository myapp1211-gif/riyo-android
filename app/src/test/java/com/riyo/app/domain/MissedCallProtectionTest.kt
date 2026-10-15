package com.riyo.app.domain

import com.riyo.app.domain.engine.RelayContext
import com.riyo.app.domain.engine.RelayKind
import com.riyo.app.domain.engine.RelayPolicy
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ExtractedEvent
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * DIO V1 E-16 (N-25, A13; A11, AC-N25, AC-N19): "Relay missed calls" lets a missed call be relayed, never a protected item
 * whose title happens to match "missed … call". Ringing or ongoing calls never leave the phone. Synthetic notifications only.
 */
class MissedCallProtectionTest {
    private val now = 1_800_000_000_000L
    private val wa = "com.whatsapp"

    private fun n(
        title: String = "Missed voice call", text: String = "Dad", pinned: Boolean = false, event: EventType? = null,
        codes: Set<Reason> = emptySet(),
    ) = RiyoNotification(1, "k1", wa, "WhatsApp", title, text, "Dad", now - 30_000L, Category.PERSONAL, 50, PriorityLevel.NORMAL, emptyList(),
        isRead = false, isPinned = pinned, feedback = 0, isDemo = false, event = event?.let { ExtractedEvent(it, it.label) }, reasonCodes = codes)

    private fun ctx(missedCalls: Boolean = true, cat: String? = "missed_call", ongoing: Boolean = false) =
        RelayContext(setOf(wa), missedCalls, true, AttentionMode.NORMAL, emptyList(), cat, ongoing, now = now)

    private fun kind(n: RiyoNotification, c: RelayContext = ctx()) = RelayPolicy.decide(n, c).kind

    // (a) pinned / ongoing
    @Test fun a_pinnedMissedCall_staysOnThePhone_withTheOptInOn() {
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(pinned = true)))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(pinned = true), ctx(cat = "call")))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(pinned = true), ctx(cat = "msg")))
    }

    @Test fun a_ongoingMissedCall_staysOnThePhone_withTheOptInOn() =
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(ongoing = true)))

    // (b) Android hid the words
    @Test fun b_hiddenTextTitledMissedCall_staysOnThePhone_withTheOptInOn() {
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(text = "Contents hidden")))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(text = "Sensitive notification content hidden"), ctx(cat = "msg")))
    }

    // (c) money, including a failed payment (N-12)
    @Test fun c_financialTitledMissedCall_staysOnThePhone_withTheOptInOn() {
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(text = "Your UPI payment of Rs 500 failed", event = EventType.PAYMENT_FAILED, codes = setOf(Reason.SAFETY_FLOOR))))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(text = "Rs 5,000 debited from your account ending 1234", event = EventType.DEBIT), ctx(cat = "msg")))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(text = "Unusual sign-in attempt", event = EventType.SUSPICIOUS, codes = setOf(Reason.SAFETY_FLOOR))))
    }

    // (d) a code, extracted or only matched by the belt-and-braces pattern
    @Test fun d_codeTitledMissedCall_staysOnThePhone_withTheOptInOn() {
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(text = "Your verification code is 482913")))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(text = "Use 482913 to sign in", event = EventType.OTP), ctx(cat = "msg")))
    }

    /** HoldProtection's other categories (alarm, reminder, event) stay protected too (A11). */
    @Test fun protectedCategoryTitledMissedCall_staysOnThePhone_withTheOptInOn() {
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(title = "Missed call from Ravi: call back"), ctx(cat = "reminder")))
    }

    // (e) a plain missed call with the opt-in on: relayed as today
    @Test fun e_plainMissedCall_isRelayed_withTheOptInOn() {
        assertEquals(RelayKind.BUNDLE, kind(n()))
        assertEquals("a dialer's missed call in Android's call category", RelayKind.BUNDLE, kind(n(title = "Missed call", text = "Ravi"), ctx(cat = "call")))
        assertEquals(RelayKind.BUNDLE, kind(n(), ctx(cat = "msg")))
        assertEquals(RelayKind.BUNDLE, kind(n(), ctx(cat = null)))
    }

    // (f) opt-in off: never relayed
    @Test fun f_missedCall_staysOnThePhone_withTheOptInOff() {
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(missedCalls = false)))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(title = "Missed call", text = "Ravi"), ctx(missedCalls = false, cat = "call")))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(missedCalls = false, cat = "msg")))
    }

    // (g) a ringing or ongoing call never leaves the phone, whatever the setting
    @Test fun g_ringingOrOngoingCall_isNeverRelayed() {
        listOf(true, false).forEach { on ->
            assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(title = "Incoming voice call"), ctx(missedCalls = on, cat = "call")))
            assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(title = "Ongoing voice call"), ctx(missedCalls = on, cat = "call", ongoing = true)))
            assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(title = "Dad", text = "Incoming voice call"), ctx(missedCalls = on, cat = "call")))
        }
    }
}
