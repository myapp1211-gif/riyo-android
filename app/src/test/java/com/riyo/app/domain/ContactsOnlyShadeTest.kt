package com.riyo.app.domain

import com.riyo.app.domain.engine.AwarenessItem
import com.riyo.app.domain.engine.AwarenessKind
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.ContactsOnly
import com.riyo.app.domain.engine.ContactsOnlyCopy
import com.riyo.app.domain.engine.ContactsOnlyState
import com.riyo.app.domain.engine.ShadeCopy
import com.riyo.app.domain.engine.ShadeLayout
import com.riyo.app.domain.engine.ShadeSummary
import com.riyo.app.domain.engine.ShadeTone
import com.riyo.app.domain.engine.ShadeView
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.service.ShadeRefresher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/**
 * A19-9 / A18: the mode line is an ADDITIONAL first line of the one quiet shade notification. It never changes what the
 * A18 gates decide, never says quiet/calm/silent, carries no count in the collapsed or lock-screen view, and is absent when off.
 */
class ContactsOnlyShadeTest {
    private val now = 1_800_000_000_000L
    private val zone = ZoneId.of("Asia/Kolkata")
    private val on = ContactsOnlyState.On(0L)
    private val notWorking = ContactsOnlyState.NotWorking(ContactsOnly.Why.RELAY_OFF)
    private fun person(key: String, who: String) = AwarenessItem(key, AwarenessKind.PERSON, who, "WhatsApp", "Message", now - 3_600_000L, 1, false)

    private fun view(items: List<AwarenessItem> = emptyList(), state: VisibilityState = VisibilityState.OBSERVING, hold: BlindPeriod? = null,
                     storage: Pair<String, String>? = null, hide: Boolean = false, mode: ContactsOnlyState = ContactsOnlyState.Off) =
        ShadeSummary.of(items, state, hold, storage, hide, now, mode, zone)

    // ---- C-41 / C-42 ----
    @Test fun c42_modeLineIsPresent_withNothingHeldAndNothingNeedingAwareness() {
        val v = view(mode = on)
        assertEquals("Contacts only is on", v.modeLine)
        assertTrue("stands alone: the reminder is permanent while the mode is on", v.standsAlone)
        assertEquals(ShadeTone.CALM, v.tone)
        assertEquals("Nothing needs your awareness", v.headline)
    }

    @Test fun c41_theModeLineIsTheFirstLine_collapsedAndExpanded() {
        val v = view(listOf(person("a", "Test Person A"), person("b", "Test Person B")), mode = on)
        val t = ShadeLayout.of(v, heldInRiyo = 0)
        assertEquals("Contacts only is on", t.title)
        assertEquals("the awareness headline follows, unchanged", v.headline, t.collapsedText)
        assertEquals("Contacts only is on", t.expandedTitle)
        assertEquals(v.headline, t.expandedLines.first())
        assertEquals(v.lines, t.expandedLines.drop(1).take(v.lines.size))
    }

    @Test fun c41_modeOff_theLayoutIsExactlyTheOldOne() {
        val v = view(listOf(person("a", "Test Person A")))
        val t = ShadeLayout.of(v, heldInRiyo = 7)
        assertEquals(v.headline, t.title)
        assertEquals(v.collapsedLine, t.collapsedText)
        assertEquals(v.lines + listOfNotNull(v.blindLine), t.expandedLines)
        assertEquals("Riyo", t.publicTitle)
        assertEquals(v.publicText, t.publicText)
        assertNull(v.modeLine)
    }

    // ---- C-43 ----
    @Test fun c43_modeLineNeverUsesBannedWords() {
        listOf(on, ContactsOnlyState.On(now + 3_600_000L), notWorking, ContactsOnlyState.NotWorking(ContactsOnly.Why.UNREADABLE)).forEach { s ->
            val line = ContactsOnlyCopy.modeLine(s, zone)!!
            assertEquals(line, emptyList<String>(), ContactsOnlyCopy.violations(line))
        }
    }

    // ---- C-44 ----
    @Test fun c44_notWorking_neverSitsBesideTheCalmHeadline() {
        val v = view(mode = notWorking)
        assertEquals("Contacts only is on but can't work right now", v.modeLine)
        assertNotEquals(ShadeTone.CALM, v.tone)
        assertNotEquals("Nothing needs your awareness", v.headline)
        assertTrue(v.standsAlone)
    }

    @Test fun c44_calmStillAppearsOnlyWhenA18GatesHold_whenTheModeWorks() {
        assertEquals(ShadeTone.CALM, view(mode = on).tone)
        val gap = BlindPeriod("g", now - 3 * 3_600_000L, now - 600_000L, "ended", true)
        assertNotEquals("24 hour hold-back unchanged", ShadeTone.CALM, view(hold = gap, mode = on).tone)
    }

    // ---- C-45 ----
    @Test fun c45_modeOff_isByteIdenticalToTheDefaultCall() {
        val items = listOf(person("a", "Test Person A"))
        val states = listOf(VisibilityState.OBSERVING, VisibilityState.NO_ACCESS, VisibilityState.DISCONNECTED, VisibilityState.PAUSED)
        for (s in states) for (i in listOf(emptyList(), items)) for (storage in listOf(null, "Storage problem" to "x")) {
            assertEquals(ShadeSummary.of(i, s, null, storage, false, now), ShadeSummary.of(i, s, null, storage, false, now, ContactsOnlyState.Off, zone))
        }
    }

    @Test fun c45_modeOn_differsOnlyByTheExtraFirstLine() {
        val items = listOf(person("a", "Test Person A"), person("b", "Test Person B"))
        for (s in listOf(VisibilityState.OBSERVING, VisibilityState.NO_ACCESS, VisibilityState.DISCONNECTED)) for (i in listOf(items, emptyList())) {
            val off = view(i, s)
            val with = view(i, s, mode = on)
            val stripped: ShadeView = with.copy(modeLine = null, modeUntil = null, standsAlone = off.standsAlone, identityKey = off.identityKey)
            assertEquals("$s", off, stripped)
        }
        assertEquals("0 Active Situations / the awareness count is unchanged", 2, view(items, mode = on).itemCount)
    }

    @Test fun c45_blindNow_theAccessPromptKeepsItsPlace_andIsNotDuplicated() {
        val v = view(state = VisibilityState.NO_ACCESS, mode = on)
        assertEquals(ShadeTone.BLIND, v.tone)
        assertTrue(v.tapOpensAccess)
        val t = ShadeLayout.of(v, 0)
        assertEquals(1, t.expandedLines.count { it == v.headline })
    }

    // ---- C-46 ----
    @Test fun c46_theKeysIncludeTheModeState_soAToggleRecomputes() {
        val off = view()
        val onV = view(mode = on)
        assertNotEquals(off.identityKey, onV.identityKey)
        assertNotEquals(onV.identityKey, view(mode = notWorking).identityKey)
        assertNotEquals(off.textKey, onV.textKey)
        val a = ShadeRefresher.stampOf("in", VisibilityState.OBSERVING, null, false, false, "NORMAL", now)
        val b = ShadeRefresher.stampOf("in", VisibilityState.OBSERVING, null, false, false, "NORMAL", now, contactsOnly = "On(0)")
        assertNotEquals(a, b)
        assertEquals("default is the old stamp", a, ShadeRefresher.stampOf("in", VisibilityState.OBSERVING, null, false, false, "NORMAL", now, contactsOnly = ""))
    }

    // ---- C-47 ----
    @Test fun c47_lockScreen_hasNoCountNameAppOrNumber() {
        val v = view(listOf(person("a", "Test Person A")), hide = false, mode = on)
        val t = ShadeLayout.of(v, heldInRiyo = 12)
        assertEquals("Contacts only is on", t.publicTitle)
        assertEquals(v.publicText, t.publicText)
        listOf(t.publicTitle, t.publicText).forEach {
            assertFalse(it, it.contains("Test Person A") || it.contains("WhatsApp") || it.contains("12") || it.contains("held", ignoreCase = true))
        }
        // The collapsed view carries no held count either.
        assertFalse(t.title.contains("held", true) || (t.collapsedText ?: "").contains("held", true))
    }

    // ---- C-48 ----
    @Test fun c48_theExpandedHeldLine_comesFromTheSameCounter_andOnlyWhenOnAndNonZero() {
        val v = view(listOf(person("a", "Test Person A")), mode = on)
        assertEquals("12 held in Riyo", ShadeLayout.of(v, heldInRiyo = 12).expandedLines.last())
        assertEquals("1 held in Riyo", ShadeLayout.of(v, heldInRiyo = 1).expandedLines.last())
        assertFalse(ShadeLayout.of(v, heldInRiyo = 0).expandedLines.any { it.contains("held") })
        assertFalse("off: never a held count", ShadeLayout.of(view(listOf(person("a", "Test Person A"))), heldInRiyo = 12).expandedLines.any { it.contains("held") })
        assertFalse("not working: no held line either (it would read as a claim)", ShadeLayout.of(view(mode = notWorking), heldInRiyo = 12).expandedLines.any { it.contains("held") })
        assertEquals(emptyList<String>(), ContactsOnlyCopy.violations(ContactsOnlyCopy.heldLine(12)))
    }

    // ---- A19-7(d): an expired mode is never shown as on ----
    @Test fun expiredMode_isDroppedAtRenderTime() {
        val v = view(mode = ContactsOnlyState.On(now + 60_000L))
        assertEquals(now + 60_000L, v.modeUntil)
        assertNotNull2(v.withoutExpiredMode(now + 59_999L).modeLine)
        val gone = v.withoutExpiredMode(now + 60_000L)
        assertNull(gone.modeLine)
        assertNull(gone.modeUntil)
        assertEquals("no until = never expires by time", "Contacts only is on", view(mode = on).withoutExpiredMode(now + 10L * 86_400_000L).modeLine)
    }

    private fun assertNotNull2(x: Any?) = assertTrue(x != null)

    // ---- Phase 2C conditions ----

    @Test fun c72_aToggleNeverLeavesAStaleCalmView() {
        val calmOff = view().copy(basis = ShadeRefresher.basisOf("in1", ShadeRefresher.modeKey(ContactsOnlyState.Off)))
        val nowBasis = ShadeRefresher.basisOf("in1", ShadeRefresher.modeKey(on))
        assertNotEquals("the mode is part of the basis the CALM view is trusted under", calmOff.basis, nowBasis)
        assertEquals(calmOff.basis, ShadeRefresher.basisOf("in1", ShadeRefresher.modeKey(ContactsOnlyState.Off)))
        assertNotEquals(ShadeRefresher.modeKey(on), ShadeRefresher.modeKey(ContactsOnlyState.On(5L)))
        assertNotEquals(ShadeRefresher.modeKey(on), ShadeRefresher.modeKey(notWorking))
        // The stale-view case: a view built with mode ON and its old line is not trusted once the mode is OFF.
        val calmOn = view(mode = on).copy(basis = ShadeRefresher.basisOf("in1", ShadeRefresher.modeKey(on)))
        assertNotEquals(calmOn.basis, ShadeRefresher.basisOf("in1", ShadeRefresher.modeKey(ContactsOnlyState.Off)))
    }

    @Test fun c73_standsAlone_isTrueInEveryToneWhileTheModeIsOn() {
        for (s in VisibilityState.entries) assertTrue("$s", view(state = s, mode = on).standsAlone)
        assertTrue(view(storage = "Storage problem" to "x", mode = on).standsAlone)
        assertTrue(view(listOf(person("a", "Test Person A")), mode = on).standsAlone)
        assertFalse("off: the calm view is still not posted on its own", view().standsAlone)
    }

    @Test fun c75_theCalmHeadline_neverAppearsExpandedWithTheModeOnAndHeld_withoutTheHeldLine() {
        val v = view(mode = on)
        assertEquals(ShadeTone.CALM, v.tone)
        for (held in listOf(1, 2, 12, 400)) {
            val lines = ShadeLayout.of(v, held).expandedLines
            assertTrue("calm headline shown", lines.contains(ShadeCopy.CALM_HEADLINE))
            assertTrue("held $held without the held line", lines.contains("$held held in Riyo"))
        }
        assertFalse(ShadeLayout.of(v, 5).title.contains("held") || (ShadeLayout.of(v, 5).collapsedText ?: "").contains("held"))
    }
}
