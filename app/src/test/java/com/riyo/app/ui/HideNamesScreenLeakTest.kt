package com.riyo.app.ui

import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.RuleText
import com.riyo.app.domain.engine.WorthRow
import com.riyo.app.domain.engine.WorthVerdict
import com.riyo.app.ui.screens.prioritizeMenuLabel
import com.riyo.app.ui.screens.shownFor
import com.riyo.app.ui.screens.shownWho
import com.riyo.app.ui.screens.worthItSnackbar
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hide names leaks on the Home card menu and the Worth it screen (owner "fix both", 30 Oct). These are the functions the
 * two screens call for the strings they print. "Zorblat" is a probe name; the OFF controls prove the probe sees names.
 */
class HideNamesScreenLeakTest {
    @After fun tearDown() { PrivacyPresentationPolicy.hideNames = false }

    private val GROUP = "Zorblat Crew"
    private val PERSON = "Zorblat Test"

    private fun row(label: String, person: Boolean, verdict: WorthVerdict) =
        WorthRow("k", label, "WhatsApp", "com.whatsapp", person, 9, 4, verdict, null, 4, 3)

    /** Every string WorthItScreen prints for a row: title, fact, confidence, line, sub-line, and the three snackbars. */
    private fun worthStrings(r: WorthRow, hide: Boolean): List<String> {
        val s = r.shownFor(hide)
        return listOfNotNull(s.label, s.fact, s.confidence, s.line, if (s.isPerson) s.appName else "App",
            worthItSnackbar(r, " will be held quietly", hide), worthItSnackbar(r, " will always reach you", hide),
            worthItSnackbar(r, ": back to Riyo's own reading", hide))
    }

    @Test fun control_homeMenu_hideOff_namesGroupAndSender() {
        assertEquals("Prioritize $GROUP", prioritizeMenuLabel(false, GROUP, hide = false))
        assertEquals("Stop prioritizing $PERSON", prioritizeMenuLabel(true, PERSON, hide = false))
        assertTrue(shownWho(PERSON, hide = false).contains("Zorblat"))
    }

    @Test fun homeMenu_hideOn_noGroupOrSenderName() {
        for (on in listOf(true, false)) for (n in listOf(GROUP, PERSON)) {
            val s = prioritizeMenuLabel(on, n, hide = true)
            assertFalse(s, s.contains("Zorblat", ignoreCase = true))
            assertTrue(s, s.endsWith(RuleText.SOMEONE))
        }
        PrivacyPresentationPolicy.hideNames = true            // the default the screen uses
        assertFalse(prioritizeMenuLabel(false, GROUP).contains("Zorblat"))
        assertFalse(shownWho(PERSON).contains("Zorblat"))
    }

    @Test fun control_worthIt_hideOff_namesThePersonEverywhere() {
        val p = worthStrings(row("$PERSON (WhatsApp)", true, WorthVerdict.NOISY), hide = false)
        assertTrue(p.count { it.contains("Zorblat") } >= 5)   // title, fact, three snackbars
        val g = worthStrings(row(GROUP, true, WorthVerdict.ALWAYS), hide = false)
        assertTrue(g.any { it.contains("Zorblat") })
    }

    @Test fun worthIt_hideOn_noPersonOrGroupNameInAnyPrintedString() {
        for (v in listOf(WorthVerdict.NOISY, WorthVerdict.ALWAYS, WorthVerdict.NEUTRAL)) for (l in listOf("$PERSON (WhatsApp)", GROUP)) {
            val hit = worthStrings(row(l, true, v), hide = true).filter { it.contains("Zorblat", ignoreCase = true) }
            assertTrue("Hide names ON but a name appears in: $hit", hit.isEmpty())
        }
    }

    @Test fun worthIt_hideOn_appRowsKeepTheirAppName_andOriginalRowIsUntouched() {
        val app = row("WhatsApp", false, WorthVerdict.NOISY)
        assertEquals(app, app.shownFor(true))
        assertTrue(worthItSnackbar(app, " will be held quietly", true).startsWith("WhatsApp"))
        val p = row(PERSON, true, WorthVerdict.NOISY)
        p.shownFor(true)
        assertEquals(PERSON, p.label)                          // the row used for the rule/Undo is not rewritten
    }
}
