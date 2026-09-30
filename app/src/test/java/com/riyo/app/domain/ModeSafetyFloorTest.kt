package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.ModePolicy
import com.riyo.app.domain.engine.ModeTreatment
import com.riyo.app.domain.engine.ModeWhy
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.RuleBasedEventExtractor
import com.riyo.app.domain.engine.ScoringContext
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.ModeSettings
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import com.riyo.app.domain.model.SpaceTreatment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Safety floor > mode. No mode, and no mode adjustment, can quiet a protected event. */
class ModeSafetyFloorTest {
    private val processor = NotificationProcessor(extractor = RuleBasedEventExtractor(zone))
    private val sms = "com.google.android.apps.messaging"

    private fun real(title: String, text: String, rules: List<Rule> = emptyList()): RiyoNotification {
        val raw = RawNotification("s$title", sms, "Messages", title, text, postedAt = now - 5 * MIN)
        val p = processor.process(raw, ScoringContext(rules = rules, hourOfDay = 2))
        return RiyoNotification(1, raw.key, sms, "Messages", title, text, null, raw.postedAt, p.space.space, p.priority.score,
            p.priority.level, p.priority.reasons, isRead = false, isPinned = false, feedback = 0, isDemo = false, event = p.event,
            reasonCodes = p.priority.codes, systemCategory = p.classification.category, customSpaceId = p.space.customSpaceId)
    }

    private val fraud = real("AX-SBIINB", "Suspicious transaction of Rs 9,999 on your card XX1234. If not done by you, call the bank.")
    private val failed = real("AX-ICICIB", "Your payment of Rs 1,200 has failed.")
    private val login = real("SECURITY", "New login to your account from an unknown device. If this wasn't you, reset your password.")

    /** The strictest settings a user could choose: every Space kept quiet in every mode. */
    private val everythingQuiet = AttentionMode.entries.fold(ModeSettings()) { s, m ->
        (Category.entries.map { it.name } + "custom:vault").fold(s) { acc, id -> acc.with(m, id, SpaceTreatment.QUIET) }
    }

    @Test fun protectedEventsSurfaceInEveryModeEvenWithEverythingQuiet() {
        AttentionMode.entries.forEach { m ->
            listOf(fraud, failed, login).forEach { n ->
                val d = ModePolicy.decide(n, ModeContext(m, settings = everythingQuiet), now)
                assertEquals("${m.name} ${n.title}", ModeTreatment.SURFACE, d.treatment)
                if (m != AttentionMode.NORMAL) assertEquals(ModeWhy.SAFETY, d.why)
            }
        }
    }

    @Test fun protectedEventsStayInNowUnderSleepWithAMutedApp() {
        val mute = Rule(scope = RuleScope.APP, action = RuleAction.MUTE, packageName = sms, label = "Messages")
        val mutedFraud = real("AX-SBIINB", "Suspicious transaction of Rs 9,999 on your card XX1234. If not done by you, call the bank.", listOf(mute))
        val plan = AttentionPlanner.planWithGuard(listOf(mutedFraud, failed), now, zone, ModeContext(AttentionMode.SLEEP, settings = everythingQuiet))
        assertTrue(plan[AttentionBucket.NOW].containsAll(listOf(mutedFraud, failed)))
        assertTrue(plan.heldBack.isEmpty())
    }

    @Test fun protectedEventsInACustomSpaceAreStillProtected() {
        val inVault = fraud.copy(customSpaceId = "custom:vault")
        assertEquals(ModeTreatment.SURFACE,
            ModePolicy.decide(inVault, ModeContext(AttentionMode.FOCUS, settings = everythingQuiet), now).treatment)
    }
}
