package com.riyo.app.domain

import com.riyo.app.domain.engine.AwarenessItem
import com.riyo.app.domain.engine.AwarenessKind
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.ShadeCopy
import com.riyo.app.domain.engine.ShadeSummary
import com.riyo.app.domain.engine.ShadeTone
import com.riyo.app.domain.engine.ShadeView
import com.riyo.app.domain.engine.Visibility
import com.riyo.app.domain.engine.VisibilityState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 0.57.2 shade (matrix 31-39): the pure view. Calm only when fully observed, never the held count, lock-screen text with no
 * name / app / number, current blindness an action, an ended gap never worded.
 */
class ShadeSummaryTest {
    private val now = 1_800_000_000_000L
    private val min = 60_000L
    private val hr = 60 * min

    private fun person(key: String, who: String, app: String = "WhatsApp", waited: Long = 8 * hr + 35 * min, redacted: Boolean = false) =
        AwarenessItem(key, AwarenessKind.PERSON, who, app, "Message", now - waited, 1, redacted)
    private fun due(key: String, kind: String = "Bill", app: String = "HDFC Bank") =
        AwarenessItem(key, AwarenessKind.DUE, app, app, kind, null, 1, false, kindOnly = true)

    private fun view(items: List<AwarenessItem> = emptyList(), state: VisibilityState = VisibilityState.OBSERVING, hold: BlindPeriod? = null,
                     storage: Pair<String, String>? = null, hide: Boolean = false) = ShadeSummary.of(items, state, hold, storage, hide, now)

    @Test fun oneThing() {
        val v = view(listOf(person("a", "Priya Rubrik")))
        assertEquals(ShadeTone.AWARE, v.tone)
        assertEquals("1 thing needs your awareness", v.headline)
        assertEquals("Priya Rubrik · waiting 8h 35m", v.collapsedLine)
        assertEquals(0, v.moreCollapsed); assertNull(v.subText)
    }

    @Test fun twoAndThree_topItemCollapsed_allExpanded() {
        val two = view(listOf(person("a", "Priya"), person("b", "Ravi")))
        assertEquals("2 things need your awareness", two.headline)
        assertEquals("Priya · waiting 8h 35m", two.collapsedLine)
        assertEquals("+1 more", two.subText)
        assertEquals(2, two.lines.size); assertEquals(0, two.moreExpanded)
        val three = view(listOf(person("a", "Priya"), person("b", "Ravi"), due("c")))
        assertEquals("3 things need your awareness", three.headline)
        assertEquals("+2 more", three.subText)
        assertEquals(3, three.lines.size); assertEquals(0, three.moreExpanded)
    }

    @Test fun moreThanThree_realCount_threeLines_plusNMore() {
        val v = view((1..7).map { person("k$it", "P$it") })
        assertEquals("7 things need your awareness", v.headline)
        assertEquals(3, v.lines.size)
        assertEquals(4, v.moreExpanded)
        assertEquals("+6 more", v.subText)
        assertEquals("+4 more", ShadeCopy.more(v.moreExpanded))
    }

    @Test fun calm_onlyWhenFullyObserved() {
        val v = view()
        assertEquals(ShadeTone.CALM, v.tone)
        assertEquals("Nothing needs your awareness", v.headline)
        assertEquals("Riyo is watching your notifications", v.collapsedLine)
        assertFalse(v.standsAlone)
    }

    /** Property test: over every state x gap x storage combination CALM iff fully observed and nothing needs you. */
    @Test fun calmIffFullyObserved_overAllCombinations() {
        val gaps = listOf(null,
            BlindPeriod(1, now - 5 * min, null, "x"),                                  // open
            BlindPeriod(2, now - 2 * hr, now - hr, "x"),                               // ended inside 24 h, 1 h long
            BlindPeriod(3, now - 3 * 24 * hr, now - 3 * 24 * hr + hr, "x"))             // old
        VisibilityState.values().forEach { st -> gaps.forEach { g -> listOf(null, "Storage" to "problem").forEach { sp ->
            val hold = Visibility.holdBack(listOfNotNull(g), now)
            val v = view(state = st, hold = hold, storage = sp)
            val fully = Visibility.fullyObservedNow(st, listOfNotNull(g), now, storageOk = sp == null)
            assertEquals("$st $g $sp", fully, v.tone == ShadeTone.CALM)
            if (v.tone == ShadeTone.CALM) assertTrue(Visibility.allClear(st, hold, true))
        } } }
    }

    @Test fun duringHoldBack_noNothingNeedsYouClaim() {
        val v = view(hold = BlindPeriod(2, now - 2 * hr, now - hr, "x"))
        assertEquals(ShadeTone.NO_CLAIM, v.tone)
        val all = (listOf(v.headline, v.publicText) + v.lines).joinToString(" ").lowercase()
        listOf("nothing needs", "all clear", "calm", "quiet", "peace", "could see", "couldn't").forEach { assertFalse(it, all.contains(it)) }
        assertEquals("Riyo", v.headline); assertEquals("Open Riyo", v.collapsedLine)
    }

    @Test fun endedGapIsNeverWordedInTheShade() {
        val ended = BlindPeriod(2, now - 3 * hr, now - 2 * hr, "x")
        val items = listOf(person("a", "Priya"))
        val v = view(items, hold = ended)
        val all = (listOf(v.headline, v.publicText, v.subText ?: "", v.blindLine ?: "") + v.lines).joinToString(" ").lowercase()
        listOf("gap", "couldn", "can't see", "parts of today", "missed", "unobserved").forEach { assertFalse(it, all.contains(it)) }
        assertNull(v.blindLine)
    }

    @Test fun blindNow_isTheApprovedAction_withTap() {
        val v = view(state = VisibilityState.NO_ACCESS, hold = BlindPeriod(1, now - hr, null, "x"))
        assertEquals(ShadeTone.BLIND, v.tone)
        assertEquals("Riyo needs notification access", v.headline)
        assertEquals("Turn it on to see what needs you.", v.collapsedLine)
        assertTrue(v.tapOpensAccess); assertTrue(v.standsAlone)
        val dis = view(state = VisibilityState.DISCONNECTED)
        assertEquals("Riyo needs to reconnect", dis.headline); assertTrue(dis.standsAlone)
    }

    @Test fun unknownOrShortUnbind_isNoClaim_noPrompt() {
        val v = view(state = VisibilityState.UNKNOWN)
        assertEquals(ShadeTone.NO_CLAIM, v.tone); assertFalse(v.tapOpensAccess); assertFalse(v.standsAlone)
    }

    @Test fun paused_isWordedButNeverStandsAlone() {
        val v = view(state = VisibilityState.PAUSED)
        assertEquals(ShadeTone.PAUSED, v.tone); assertEquals("Paused", v.headline); assertFalse(v.standsAlone)
    }

    @Test fun awareAndBlind_headlineStaysAwareness_blindIsSecondary() {
        val v = view(listOf(person("a", "Priya")), state = VisibilityState.NO_ACCESS)
        assertEquals("1 thing needs your awareness", v.headline)
        assertEquals("Riyo needs notification access", v.blindLine)
        assertEquals("Not watching", v.subText)
        val p = view(listOf(person("a", "Priya")), state = VisibilityState.PAUSED)
        assertEquals("Paused", p.subText)
    }

    @Test fun accessRestored_clearsTheBlindState() {
        val blind = view(state = VisibilityState.NO_ACCESS)
        val back = view(state = VisibilityState.OBSERVING)
        assertEquals(ShadeTone.BLIND, blind.tone)
        assertTrue(back.tone != ShadeTone.BLIND && !back.tapOpensAccess)
        assertTrue("identity changes, so the notification is updated", blind.identityKey != back.identityKey)
    }

    @Test fun hideNames_usesTheApp_andIsPartOfTheIdentity() {
        val hidden = view(listOf(person("a", "WhatsApp")), hide = true)
        assertEquals("WhatsApp · waiting 8h 35m", hidden.collapsedLine)
        assertTrue(hidden.identityKey != view(listOf(person("a", "WhatsApp")), hide = false).identityKey)
        val many = AwarenessItem("w", AwarenessKind.PEOPLE, "WhatsApp", "WhatsApp", null, now - (8 * hr + 35 * min), 3, false)
        assertEquals("3 people · longest 8h 35m", view(listOf(many)).collapsedLine)
    }

    @Test fun redactedItem_isNeverNamed_andFinancialItemsUseKindAndAppOnly() {
        val secret = view(listOf(person("a", "Priya", redacted = true)))
        assertEquals("Something needs your awareness", secret.collapsedLine)
        val bill = view(listOf(due("b")))
        assertEquals("Bill · HDFC Bank", bill.collapsedLine)
        val card = AwarenessItem("c", AwarenessKind.PERSON, "HDFC Bank", "HDFC Bank", "Card payment", now - hr, 1, false, kindOnly = true)
        assertEquals("Card payment · HDFC Bank", view(listOf(card)).collapsedLine)
    }

    @Test fun pluralsAndDurations() {
        assertEquals("1 thing needs your awareness", ShadeCopy.things(1))
        assertEquals("2 things need your awareness", ShadeCopy.things(2))
        assertEquals("new", ShadeCopy.waited(30_000)); assertEquals("42m", ShadeCopy.waited(42 * min))
        assertEquals("8h 35m", ShadeCopy.waited(8 * hr + 37 * min)); assertEquals("1d 6h", ShadeCopy.waited(30 * hr + 20 * min))
    }

    @Test fun longNamesAreCut_butTheDurationIsKept() {
        val line = ShadeCopy.line(person("a", "Bartholomew Montgomery-Featherstonehaugh III"), now)
        assertTrue(line, line.length <= ShadeCopy.MAX_LEN)
        assertTrue(line, line.endsWith(" · waiting 8h 35m"))
        assertTrue(line, line.contains("…"))
    }

    @Test fun publicVersion_hasNoNameNoAppNoNumber_inEveryTone() {
        val names = listOf("Priya", "WhatsApp", "HDFC")
        val views: List<ShadeView> = listOf(
            view(listOf(person("a", "Priya"), person("b", "Ravi"), due("c"))), view(), view(state = VisibilityState.NO_ACCESS),
            view(state = VisibilityState.PAUSED), view(state = VisibilityState.UNKNOWN), view(storage = "Riyo can't open its storage" to "x"),
            view(listOf(person("a", "Priya")), hide = true),
        )
        views.forEach { v ->
            names.forEach { assertFalse("${v.tone}: ${v.publicText}", v.publicText.contains(it)) }
            assertFalse("${v.tone}: ${v.publicText}", v.publicText.any { it.isDigit() })
        }
        assertEquals("Something needs your awareness", views[0].publicText)
        assertEquals("Nothing needs your awareness", views[1].publicText)
    }

    @Test fun theHeadlineIsNeverAHeldCount() {
        listOf(0, 1, 552).forEach { held ->
            // The held count is not an input at all: the same items give the same headline whatever is held.
            val v = view(listOf(person("a", "Priya")))
            assertFalse("held=$held", v.headline.contains("552") || v.headline.contains("waiting"))
        }
        assertFalse(view().headline.contains("waiting"))
    }

    @Test fun durationsAreNotPartOfTheIdentity_soTickingDoesNotChurn() {
        val a = view(listOf(person("a", "Priya", waited = 8 * hr)))
        val b = ShadeSummary.of(listOf(person("a", "Priya", waited = 8 * hr)), VisibilityState.OBSERVING, null, null, false, now + 40 * min)
        assertEquals(a.identityKey, b.identityKey)
        assertTrue(a.textKey != b.textKey)
    }
}
