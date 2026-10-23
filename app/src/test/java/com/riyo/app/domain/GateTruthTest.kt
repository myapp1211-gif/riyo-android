package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.behaviour.DayRollup
import com.riyo.app.domain.engine.AttentionModel
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.DigestTimes
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.EventStage
import com.riyo.app.domain.engine.GlanceHealth
import com.riyo.app.domain.engine.GlanceSummary
import com.riyo.app.domain.engine.Horizon
import com.riyo.app.domain.engine.LiveEvent
import com.riyo.app.domain.engine.Noticing
import com.riyo.app.domain.engine.PriorityLearning
import com.riyo.app.domain.engine.LearningRow
import com.riyo.app.domain.engine.Relevance
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.model.BehaviorSnapshot
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.ShadeReaction
import com.riyo.app.ui.FlowBand
import com.riyo.app.ui.FlowKind
import com.riyo.app.ui.FlowObject
import com.riyo.app.ui.FlowZone
import com.riyo.app.ui.HomeFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 1 gate P0: F5 (no false all-clear outside the app), F6 (one needs-you truth), Invariant 8 surfaces. */
class GateTruthTest {
    private val nothingNeeds = Regex("(?i)nothing needs you")
    private val gap = BlindPeriod(1, now - 3_600_000L, now - 600_000L, "UNEXPLAINED", notified = false, noticeSeen = false, noticeDismissed = false, suppressed = false)

    // ------------------------------------------------------------ F5

    @Test fun f5_allClearOnlyWhenObservingStorageHealthyAndNoGap() {
        val empty = GlanceSummary(0, 0, 0, 0, 0)
        assertFalse("default: unknown, never an all-clear by omission", empty.title == "All clear")
        assertEquals("All clear", empty.copy(health = GlanceHealth.of(VisibilityState.OBSERVING, null, null)).title)
        VisibilityState.entries.filter { it != VisibilityState.OBSERVING }.forEach { s ->
            val t = empty.copy(health = GlanceHealth.of(s, null, null))
            assertFalse("$s", t.title == "All clear" || t.line.contains("No need to check")); assertFalse(t.quiet)
        }
        val recovering = empty.copy(health = GlanceHealth.of(VisibilityState.OBSERVING, gap, null))
        assertFalse("unresolved gap", recovering.title == "All clear"); assertEquals("A18: the NO-CLAIM title, no confession", "Riyo", recovering.title); assertEquals("Open Riyo", recovering.line)
        val storage = empty.copy(health = GlanceHealth.of(VisibilityState.OBSERVING, null, "Riyo couldn't encrypt your data" to "Riyo isn't reading notifications right now."))
        assertEquals("Riyo couldn't encrypt your data", storage.title)
        assertEquals("something needs you is still said", "1 thing needs you", GlanceSummary(1, 0, 0, 0, 0).title)
    }

    // ------------------------------------------------------------ F6: one truth, checked over every Home state

    private fun obj(needsYou: Boolean, zone: FlowZone = FlowZone.NOW) =
        FlowObject("k${Math.random()}", zone, FlowKind.THREAD, null, "x", "t", null, "", needsYou = needsYou)

    @Test fun f6_ifAnythingNeedsYou_homeNeverSaysNothingNeedsYou() {
        val arriving = LiveEvent("ride:1", EventKind.RIDE, EventStage.RIDE_ARRIVING, emptyList(), null, false, false, "Uber", "com.ubercab", now, 1, 1)
        var checked = 0
        for (urgent in 0..3) for (critical in 0..minOf(1, urgent)) for (live in listOf(emptyList(), listOf(arriving)))
        for (waiting in 0..2) for (next in 0..2) for (invites in 0..1) for (needsYou in 0..4) for (allowed in listOf(true, false)) {
            val v = Horizon.of(urgent, critical, live, waiting, next, 0, invites = invites, needsYou = needsYou, allClearAllowed = allowed)
            val said = "${v.centre} ${v.sub ?: ""}"
            if (needsYou > 0 || !allowed) assertFalse("needsYou=$needsYou allowed=$allowed urgent=$urgent waiting=$waiting live=${live.size}: $said", nothingNeeds.containsMatchIn(said))
            checked++
        }
        assertTrue(checked > 1000)
        // The band label reads the same truth.
        val needs = FlowBand(FlowZone.NOW, listOf(obj(false), obj(true)))
        val calm = FlowBand(FlowZone.NOW, listOf(obj(false)))
        assertEquals("Needs you now", HomeFlow.hint(needs)); assertEquals("Now", HomeFlow.hint(calm))
        assertEquals(1, HomeFlow.needsYou(listOf(needs, calm, FlowBand(FlowZone.NEXT, listOf(obj(false, FlowZone.NEXT))))))
    }

    @Test fun f6_theOnePlusCase_peopleWaitingNeedYou_noDenial() {
        val v = Horizon.of(0, 0, emptyList(), 5, 19, 0, needsYou = 1, allClearAllowed = true)
        assertEquals("5 people are waiting on you", v.centre)
        assertFalse(nothingNeeds.containsMatchIn(v.sub ?: ""))
    }

    // ------------------------------------------------------------ Invariant 8

    @Test fun inv8_learnedReasonsAreMarkedInferred() {
        val up = note().copy(reasonCodes = setOf(com.riyo.app.domain.model.Reason.LEARNED_UP))
        assertTrue(com.riyo.app.domain.engine.Explainer.explain(up, now).because.any { it.contains("(inferred)") })
    }

    @Test fun inv8_centreSuggestions_factualWithEvidence() {
        val p = PriorityLearning.suggestions(listOf(LearningRow("com.whatsapp", "WhatsApp", "Asha", BehaviorSnapshot(useful = 3, pinned = 1, notUseful = 0))), emptyList()).single()
        assertEquals("You marked messages from Asha useful or pinned them 4 times. Treat Asha as important?", p.question)
        assertEquals("Inferred from your own choices: 3 useful, 1 pinned, 0 not important.", p.evidence)

        val app = (1..8).map { note(space = Category.SHOPPING, title = "Deal", app = "ShopX", pkg = "com.shopx", minutesAgo = it * 60L).copy(feedback = -1) }
        val n = Noticing.of(app, AttentionModel(mapOf("a:com.shopx" to Relevance(0.1, 10.0)), emptyMap()), emptyList(), emptySet(), now)!!
        assertEquals("You marked 8 of ShopX's 8 notifications not important in the last two weeks. Hold them quietly? Real updates still come through.", n.line)
        assertTrue(n.evidence, n.evidence.startsWith("Inferred from the last two weeks: 8 notifications, 0 opened, 0 marked useful, 0 pinned, 8 not important"))
        assertFalse("never the old, now-false claim", n.line.contains("rarely open"))
    }

    @Test fun inv8_digestTimes_inferredOnlyWithMeasuredDays() {
        assertEquals("too little data: defaults, not 'when you usually…'", 0, DigestTimes.inferredDays(emptyList()))
        val day = java.time.LocalDate.of(2026, 10, 1)
        fun hours(vararg on: Int) = List(24) { h -> if (h in on) 5 else 0 }
        val busy = (0 until 6).map { i -> DayRollup(day.minusDays(i.toLong()), 50, 60, 20, 10, 30, 5, 1, 0, 9, 2, 6, emptyMap(), null, null, null, null, 0,
            null, null, null, null, hours(), hours(13, 20), hours(), hours(), hours(), null, null) }
        assertEquals(6, DigestTimes.inferredDays(busy))
    }

    // ------------------------------------------------------------ Approved 2026-10-03: text Android hid from Riyo

    @Test fun hiddenText_saidPlainly_andNeverTidiedOrHeldOnAGuess() {
        // What Riyo receives on the OnePlus 13R (Android 16) for a notification Android judged sensitive (device session 15).
        val hidden = note(level = com.riyo.app.domain.model.PriorityLevel.LOW, space = Category.OTHER, title = "Shell", text = "Sensitive notification content hidden")
        assertEquals("Android hid this notification's text from Riyo.", com.riyo.app.ui.screens.hiddenOr(hidden.title, hidden.text) { "unused" })
        assertEquals("ordinary text is shown as it is", "Dinner at 8?", com.riyo.app.ui.screens.hiddenOr("Asha", "Dinner at 8?") { "Dinner at 8?" })
        assertTrue("protected", com.riyo.app.domain.behaviour.HoldProtection.isProtected(hidden, null))
        assertEquals("never taken out of the shade", com.riyo.app.domain.engine.Disposition.RETAIN, com.riyo.app.domain.engine.ShadeTidy.decide(hidden, null, enabled = true))
        assertEquals("never taken out even after it is opened in Riyo", com.riyo.app.domain.engine.Disposition.RETAIN,
            com.riyo.app.domain.engine.ShadeTidy.decide(hidden, null, enabled = true, seenInRiyo = true))
        // The same low item with readable text is not protected by this rule.
        assertFalse(com.riyo.app.domain.behaviour.HoldProtection.isProtected(hidden.copy(title = "Deals", text = "50% off today only"), null))
    }

    @Suppress("unused") private val unused = ShadeReaction.NONE
}
