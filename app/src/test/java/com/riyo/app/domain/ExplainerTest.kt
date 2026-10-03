package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.Explainer
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.RuleBasedEventExtractor
import com.riyo.app.domain.engine.ScoringContext
import com.riyo.app.domain.model.BehaviorSnapshot
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Why this is here" is generated from events and Reason codes, in plain words, with no scores. */
class ExplainerTest {
    private val processor = NotificationProcessor(extractor = RuleBasedEventExtractor(zone))

    private fun n(pkg: String, app: String, title: String, text: String, minutesAgo: Long = 5,
                  ctx: ScoringContext = ScoringContext(hourOfDay = 10), sender: String? = null): RiyoNotification {
        val raw = RawNotification("x$title", pkg, app, title, text, sender = sender, postedAt = now - minutesAgo * MIN)
        val p = processor.process(raw, ctx)
        return RiyoNotification(1, raw.key, pkg, app, title, text, sender, raw.postedAt, p.classification.category,
            p.priority.score, p.priority.level, p.priority.reasons, isRead = false, isPinned = false, feedback = 0,
            isDemo = false, event = p.event, reasonCodes = p.priority.codes)
    }

    private fun why(x: RiyoNotification) = Explainer.explain(x, now, zone)

    @Test fun cardPaymentDueTomorrow() {
        val w = why(n("com.snapwork.hdfc", "HDFC Bank", "HDFC Bank", "Your credit card payment of ₹12,480 is due tomorrow."))
        assertTrue(w.surfaced)
        assertEquals("Why Riyo surfaced this", w.heading)
        assertEquals("Payment due tomorrow", w.title)
        assertEquals("Financial event", w.because[0])
        assertTrue(w.because.toString(), "Deadline approaching" in w.because)
        assertTrue(w.because.toString(), w.because.any { it.startsWith("Requires action") })
    }

    @Test fun flightChanged() {
        val w = why(n("in.goindigo.android", "IndiGo", "Flight 6E-203 rescheduled", "Your flight is delayed. New departure 18:40 tomorrow."))
        assertEquals("Travel plan changed", w.title)
        assertTrue(w.because.toString(), "Travel plan changed" in w.because)
    }

    @Test fun suspiciousTransaction() {
        val w = why(n("com.google.android.apps.messaging", "Messages", "AX-SBIINB",
            "Suspicious transaction of Rs 9,999 on your card. If not done by you, call the bank."))
        assertEquals("Possible unauthorised activity", w.title)
        assertEquals("Possible security problem with your money", w.because.first())
    }

    @Test fun largeDebit() {
        val w = why(n("com.google.android.apps.messaging", "Messages", "AX-SBIINB", "Rs.45,000 debited from A/c XX4521. Not you? Call 1800"))
        assertEquals("Large amount left your account", w.because.first())
    }

    @Test fun promotionsAreExplainedAsQuiet() {
        val w = why(n("com.flipkart.android", "Flipkart", "Big Sale", "Flat 60% off. Shop now!"))
        assertFalse(w.surfaced)
        assertEquals("Why Riyo kept this quiet", w.heading)
        assertTrue(w.because.toString(), "Looks like a promotion" in w.because)
    }

    @Test fun otpIsExplainedAsShortLived() {
        val w = why(n("com.google.android.apps.messaging", "Messages", "GOOGLE", "G-731405 is your Google verification code."))
        assertEquals("One-time code", w.title)
        assertTrue(w.because.toString(), w.because.any { it.startsWith("One-time codes") })
    }

    @Test fun userChoicesAreNamed() {
        val mute = Rule(scope = RuleScope.APP, action = RuleAction.MUTE, packageName = "com.instagram.android", label = "Instagram")
        val muted = why(n("com.instagram.android", "Instagram", "rhea", "sent you a message", ctx = ScoringContext(rules = listOf(mute), hourOfDay = 10)))
        assertTrue(muted.because.toString(), "You muted this" in muted.because)

        val learned = why(n("com.instagram.android", "Instagram", "Instagram", "priya liked your photo",
            ctx = ScoringContext(appBehavior = BehaviorSnapshot(notUseful = 10, dismissed = 30), hourOfDay = 10)))
        assertTrue(learned.because.toString(), "You often mark these not important (inferred)" in learned.because)
    }

    @Test fun neverShowsScoresOrPoints() {
        val samples = listOf(
            n("com.snapwork.hdfc", "HDFC Bank", "HDFC Bank", "Your credit card payment of ₹12,480 is due tomorrow."),
            n("com.flipkart.android", "Flipkart", "Big Sale", "Flat 60% off. Shop now!"),
            n("com.Slack", "Slack", "#team", "Karan: Meeting moved to 4:30 PM today"),
            n("com.whatsapp", "WhatsApp", "Amma", "Call me when free", sender = "Amma"),
        )
        samples.map { why(it) }.forEach { w ->
            (w.because + w.title).forEach { line ->
                assertFalse(line, Regex("""[+-]\d|\d+/100|score|factor|base""", RegexOption.IGNORE_CASE).containsMatchIn(line))
            }
            assertTrue(w.because.size in 1..Explainer.MAX_REASONS)
        }
    }

    @Test fun codesAreRecordedAndStoredRoundTrip() {
        val x = n("com.google.android.apps.messaging", "Messages", "AX-SBIINB", "Rs.45,000 debited from A/c XX4521.")
        assertTrue(Reason.MONEY_OUT in x.reasonCodes && Reason.LARGE_AMOUNT in x.reasonCodes)
        assertEquals(x.reasonCodes, Reason.parse(Reason.store(x.reasonCodes)))
        assertEquals(emptySet<Reason>(), Reason.parse("NOT_A_CODE,"))
    }
}
