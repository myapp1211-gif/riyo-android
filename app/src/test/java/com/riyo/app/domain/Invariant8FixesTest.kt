package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.event
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.behaviour.Habit
import com.riyo.app.domain.behaviour.HabitKind
import com.riyo.app.domain.engine.ClaimWords
import com.riyo.app.domain.engine.DecisionTracer
import com.riyo.app.domain.engine.Explainer
import com.riyo.app.domain.engine.Obligations
import com.riyo.app.domain.engine.TraceLayer
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.ui.HomeFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Invariant 8 audit fixes (approved 2026-10-04, docs/INVARIANT8_AUDIT.md): every fixed claim carries provenance and confidence. */
class Invariant8FixesTest {
    private val zone: ZoneId = ZoneId.of("Asia/Kolkata")

    // #1
    @Test fun hiddenText_isNotRated() {
        val hidden = note(level = PriorityLevel.LOW, title = "Shell", text = "Sensitive notification content hidden")
        assertEquals("Not rated: Android hid its text", ClaimWords.levelLabel(hidden))
        assertEquals("Low", ClaimWords.levelLabel(hidden.copy(title = "Deals", text = "50% off")))
    }

    // #2
    @Test fun decisionTrace_learnedSteps_areLabelledInferred() {
        for (code in listOf(Reason.LEARNED_UP, Reason.LEARNED_DOWN)) {
            val n = note().copy(reasonCodes = setOf(code))
            val learning = DecisionTracer.trace(n, listOf(n), emptyList(), now, inputs = com.riyo.app.domain.engine.AttentionInputs.NONE).steps.filter { it.layer == TraceLayer.LEARNING }
            assertTrue("$code: ${learning.map { it.text }}", learning.isNotEmpty() && learning.all { it.text.contains("(inferred") })
        }
    }

    // #3, #5
    @Test fun strengthWords_followTheEvidence() {
        assertEquals("rough estimate", ClaimWords.strength(3))
        assertEquals("medium confidence", ClaimWords.strength(5))
        assertEquals("steady", ClaimWords.strength(12))
        assertEquals("Rough estimate · from 4 similar days of yours", ClaimWords.forecastBasis(4))
    }

    // #4
    @Test fun homeRoutine_carriesItsEvidence() {
        val friday = LocalDate.of(2026, 10, 8).atTime(LocalTime.of(9, 0)).atZone(zone).toInstant().toEpochMilli()   // a Thursday
        val swiggy = Habit("weekly:in.swiggy.android:FRIDAY:20", "in.swiggy.android", HabitKind.WEEKLY, 20, DayOfWeek.FRIDAY, 3, 28)
        val o = HomeFlow.routines(listOf(swiggy to "Swiggy"), now = friday, zone = zone).single()
        assertTrue(o.predicted)
        assertEquals("Seen on 3 Fridays in the last 28 days measured", o.detail)
    }

    // #6
    @Test fun mergedBill_saysWhyItWasMerged() {
        val due = LocalDate.of(2026, 10, 10).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
        fun alert(pkg: String, app: String, title: String, text: String) =
            note(title = title, text = text, pkg = pkg, app = app, event = event(EventType.CARD_DUE, amount = 12345.0, dueAt = due))
        val byDigits = listOf(alert("com.idfcfirstbank.optimus", "IDFC FIRST", "Credit card statement", "Total due on your card ending 4321"),
            alert("com.phonepe.app", "PhonePe", "IDFC FIRST Credit Card bill due", "Rs 12,345 due for card XX4321"))
        assertEquals("matched by card ending", Obligations.Index(byDigits, zone).matchedBy(byDigits[1]))
        val byIssuer = listOf(alert("net.one97.paytm", "Paytm", "IDFC card bill", "Rs 12,345 due on 10 Oct"),
            alert("com.phonepe.app", "PhonePe", "IDFC FIRST Credit Card bill due", "Rs 12,345 due on 10 Oct"))
        assertEquals("same issuer and date", Obligations.Index(byIssuer, zone).matchedBy(byIssuer[1]))
        assertNull("nothing merged from another app", Obligations.Index(byIssuer.take(1), zone).matchedBy(byIssuer[0]))
    }

    // #8
    @Test fun phonePausedNotice_claimsOnlyWhatAndroidKept() {
        val p = BlindPeriod(1, now - 3_600_000L, now - 600_000L, "UNEXPLAINED")
        val notice = Visibility.noticeText(p) { "x" }
        assertEquals("Riyo couldn't confirm which notifications Android delivered between x and x. Some notifications may be missing.", notice)
        assertFalse(notice.contains("caught up"))
        assertFalse(notice.contains("phone paused"))
        assertEquals("Riyo couldn't confirm what happened" to "Some notifications from that time may be missing.", Visibility.recovered(p))
    }

    // #9
    @Test fun repeatedNoise_saysTheWindow_notNever() {
        val n = note(level = PriorityLevel.NOISE).copy(reasonCodes = setOf(Reason.REPEATED_TEMPLATE))   // said when Riyo kept it quiet
        val lines = Explainer.explain(n, now).let { it.because + it.title }
        assertTrue(lines.toString(), lines.any { it.contains("haven't acted on it in the last 2 weeks") })
        assertFalse(lines.toString(), lines.any { Regex("(?i)\\bnever act").containsMatchIn(it) })
    }
}
