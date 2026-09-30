package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.RuleBasedEventExtractor
import com.riyo.app.domain.engine.ScoringContext
import com.riyo.app.domain.engine.TextSignals
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** One-time codes: relevant for minutes, then only history. All codes here are made up. */
class OtpLifecycleTest {
    private val processor = NotificationProcessor(extractor = RuleBasedEventExtractor(zone))
    private var id = 1L

    private fun sms(title: String, text: String, minutesAgo: Long, ctx: ScoringContext = ScoringContext(hourOfDay = 10),
                    pkg: String = "com.google.android.apps.messaging"): RiyoNotification {
        val raw = RawNotification("otp$id", pkg, "Messages", title, text, postedAt = now - minutesAgo * MIN)
        val p = processor.process(raw, ctx)
        return RiyoNotification(id++, raw.key, raw.packageName, raw.appName, title, text, null, raw.postedAt,
            p.classification.category, p.priority.score, p.priority.level, p.priority.reasons,
            isRead = false, isPinned = false, feedback = 0, isDemo = false, event = p.event)
    }

    private val bankOtp = "482913 is your OTP for transaction of Rs 2,300 at FAKESHOP. Valid for 5 mins. Do not share."

    @Test fun newOtpIsRecognisedButNotPutInAttention() {
        val n = sms("VM-HDFCBK", bankOtp, minutesAgo = 0)
        assertEquals(EventType.OTP, n.event?.type)
        assertFalse(n.level.needsAttention)                                // capped: never IMPORTANT by itself
        assertEquals(AttentionState.OPEN, AttentionLifecycle.effectiveState(n, now))
        assertFalse(AttentionPlanner.isOpen(n, now))
    }

    @Test fun otpFromANonBankSenderIsAlsoAnOtp() {
        val n = sms("GOOGLE", "G-731405 is your Google verification code.", minutesAgo = 1)
        assertEquals(EventType.OTP, n.event?.type)
    }

    @Test fun activeOtpShowsItsCodeForTenMinutes() {
        val n = sms("VM-HDFCBK", bankOtp, minutesAgo = 5)
        assertEquals(AttentionState.OPEN, AttentionLifecycle.effectiveState(n, now))
        assertEquals(n.postedAt + 10 * MIN, AttentionLifecycle.expiresAt(n))
        assertTrue(AttentionLifecycle.displayText(n, now).contains("482913"))
    }

    @Test fun oldOtpExpiresAndItsCodeIsMasked() {
        val n = sms("VM-HDFCBK", bankOtp, minutesAgo = 11)
        assertEquals(AttentionState.EXPIRED, AttentionLifecycle.effectiveState(n, now))
        val shown = AttentionLifecycle.displayText(n, now)
        assertFalse(shown, shown.contains("482913"))
        assertTrue(shown, shown.contains("Rs 2,300"))                       // the amount is not a code
        assertTrue(shown.contains("••••"))
        assertEquals(bankOtp, n.text)                                       // stored text is untouched
    }

    @Test fun expiredOtpStaysInHistory() {
        val n = sms("VM-HDFCBK", bankOtp, minutesAgo = 90)
        val now = System.currentTimeMillis()
        assertEquals(listOf(n), com.riyo.app.domain.engine.History.select(listOf(n), com.riyo.app.domain.engine.HistoryFilter.ALL, "", now))   // still kept
        assertFalse(com.riyo.app.domain.engine.AttentionPlanner.isOpen(n, now))                                                      // but never in Attention
    }

    @Test fun pinnedOrPrioritizedOtpStillExpires() {
        val prioritize = Rule(scope = RuleScope.APP, action = RuleAction.PRIORITIZE,
            packageName = "com.google.android.apps.messaging", label = "Messages")
        val promoted = sms("VM-HDFCBK", bankOtp, minutesAgo = 2, ctx = ScoringContext(rules = listOf(prioritize), hourOfDay = 10))
        assertTrue(promoted.level.needsAttention)                           // the user's rule is respected…
        assertTrue(AttentionPlanner.isOpen(promoted, now))
        val later = promoted.copy(postedAt = now - 30 * MIN)
        assertFalse(AttentionPlanner.isOpen(later, now))                    // …but only while the code is alive
        assertFalse(AttentionPlanner.isOpen(later.copy(isPinned = true), now))
    }

    @Test fun hiddenContentIsNeverReadAsAnOtpOrEvent() {
        val s = TextSignals.extract("HDFC Bank", "Sensitive notification content hidden")
        assertTrue(s.contentHidden)
        assertFalse(s.isOtp || s.hasMoney || s.securityAlert)
        val n = sms("HDFC Bank", "Sensitive notification content hidden", minutesAgo = 1)
        assertNull(n.event)
        assertFalse(AttentionLifecycle.isOtp(n))
    }
}
