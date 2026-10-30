package com.riyo.app.ui

import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.WorthRow
import com.riyo.app.domain.engine.WorthVerdict
import com.riyo.app.domain.model.CategorySource
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.ui.screens.MoveScope
import com.riyo.app.ui.screens.notImportantMessage
import com.riyo.app.ui.screens.spaceSourceLine
import com.riyo.app.ui.screens.spioPriorityDone
import com.riyo.app.ui.screens.spioPriorityLabel
import com.riyo.app.ui.screens.moveMessage
import com.riyo.app.ui.screens.priorityQuestionShown
import com.riyo.app.ui.screens.priorityRowDescription
import com.riyo.app.ui.screens.priorityRowName
import com.riyo.app.domain.engine.PrioritySuggestion
import com.riyo.app.ui.screens.prioritizeMenuLabel
import com.riyo.app.ui.screens.senderScopeLabel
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
            assertTrue(s, s.endsWith("A person"))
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

    @Test fun maskedStandIn_isExactly_APerson() {
        assertEquals("Prioritize A person", prioritizeMenuLabel(false, GROUP, hide = true))
        assertEquals("A person", shownWho(PERSON, hide = true))
        assertEquals("A person or group", row(PERSON, true, WorthVerdict.NOISY).shownFor(true).label)
        assertEquals("A person or group will be held quietly", worthItSnackbar(row(PERSON, true, WorthVerdict.NOISY), " will be held quietly", true))
    }

    private fun notif(sender: String?) = com.riyo.app.domain.model.RiyoNotification(
        id = 1L, key = "k", packageName = "com.whatsapp", appName = "WhatsApp", title = "t", text = "x", sender = sender,
        postedAt = 0L, category = com.riyo.app.domain.model.Category.PERSONAL, score = 50,
        level = com.riyo.app.domain.model.PriorityLevel.NORMAL, reasons = emptyList(), isRead = false, isPinned = false,
        feedback = 0, isDemo = false)

    @Test fun control_moveToSpace_hideOff_namesSender() {
        val n = notif("Zorblat Test")
        assertEquals("Zorblat Test will go to Work from now on", moveMessage(n, "Work", MoveScope.SENDER, hide = false))
        assertEquals("Future notifications from Zorblat Test", senderScopeLabel("Zorblat Test", hide = false))
    }

    @Test fun moveToSpace_hideOn_noRawSender_inSnackbarOrScopeOption() {
        val n = notif("Zorblat Test")
        val snack = moveMessage(n, "Work", MoveScope.SENDER, hide = true)
        val opt = senderScopeLabel("Zorblat Test", hide = true)
        assertFalse(snack, snack.contains("Zorblat", ignoreCase = true))
        assertFalse(opt, opt.contains("Zorblat", ignoreCase = true))
        assertEquals("A person will go to Work from now on", snack)
        assertEquals("Future notifications from A person", opt)
        PrivacyPresentationPolicy.hideNames = true            // the default both screens use
        assertFalse(moveMessage(n, "Work", MoveScope.SENDER).contains("Zorblat"))
        assertFalse(senderScopeLabel("Zorblat Test").contains("Zorblat"))
    }

    @Test fun moveToSpace_hideOn_otherScopesAndNullSenderUnchanged() {
        assertEquals("Moved to Work", moveMessage(notif("Zorblat Test"), "Work", MoveScope.THIS_ONLY, hide = true))
        assertEquals("WhatsApp will go to Work from now on", moveMessage(notif("Zorblat Test"), "Work", MoveScope.APP, hide = true))
        assertEquals("WhatsApp will go to Work from now on", moveMessage(notif(null), "Work", MoveScope.SENDER, hide = true))
    }

    // ---- fix5: Spio card menu, Space-source line, "rank lower" snackbar, group name OFF ----

    @Test fun spioMenu_hideOn_noSenderName_hideOffUnchanged() {
        assertEquals("Riyo priority for Zorblat Test", spioPriorityLabel("Zorblat Test", hide = false))
        assertEquals("Zorblat Test will always be surfaced", spioPriorityDone("Zorblat Test", hide = false))
        assertEquals("Riyo priority for A person", spioPriorityLabel("Zorblat Test", hide = true))
        assertEquals("A person will always be surfaced", spioPriorityDone("Zorblat Test", hide = true))
        PrivacyPresentationPolicy.hideNames = true
        assertFalse(spioPriorityLabel("Zorblat Test").contains("Zorblat"))
        assertFalse(spioPriorityDone("Zorblat Test").contains("Zorblat"))
    }

    private fun spaceRuleNotif() = notif("Zorblat Test").copy(categorySource = CategorySource.RULE)
    private fun senderSpaceRule(scope: RuleScope = RuleScope.SENDER) = Rule(
        scope = scope, action = RuleAction.MOVE_TO_SPACE, packageName = "com.whatsapp",
        sender = if (scope == RuleScope.SENDER) "Zorblat Test" else null,
        label = if (scope == RuleScope.SENDER) "Zorblat Test (WhatsApp)" else "WhatsApp")

    @Test fun spaceSourceLine_senderRule_leaksNameWhenOff_maskedWhenOn() {
        val n = spaceRuleNotif(); val r = senderSpaceRule()
        val off = spaceSourceLine(n, r, hide = false)
        assertTrue(off, off.contains("Zorblat"))                       // proves the label carries the name
        val on = spaceSourceLine(n, r, hide = true)
        assertFalse(on, on.contains("Zorblat", ignoreCase = true))
        assertTrue(on, on.contains("always move A person here"))      // sentence keeps its text
        PrivacyPresentationPolicy.hideNames = true
        assertFalse(spaceSourceLine(n, r).contains("Zorblat"))
    }

    @Test fun spaceSourceLine_appRule_keepsAppName_onAndOff() {
        val n = spaceRuleNotif(); val r = senderSpaceRule(RuleScope.APP)
        assertTrue(spaceSourceLine(n, r, hide = true).contains("always move WhatsApp here"))
        assertTrue(spaceSourceLine(n, r, hide = false).contains("always move WhatsApp here"))
        assertTrue(spaceSourceLine(n, null, hide = true).contains("always move WhatsApp here"))
    }

    @Test fun rankLower_hideOn_noSenderKeepsAppName_senderMasked_offUnchanged() {
        assertEquals("Got it. Riyo will rank WhatsApp lower over time", notImportantMessage(null, "WhatsApp", hide = true))
        assertEquals("Got it. Riyo will rank A person lower over time", notImportantMessage("Zorblat", "WhatsApp", hide = true))
        assertEquals("Got it. Riyo will rank Zorblat lower over time", notImportantMessage("Zorblat", "WhatsApp", hide = false))
        assertEquals("Got it. Riyo will rank WhatsApp lower over time", notImportantMessage(null, "WhatsApp", hide = false))
    }

    @Test fun groupName_hideOff_isExactlyTheRawName() {
        assertEquals("Prioritize 555 123 4567 Crew", prioritizeMenuLabel(false, "555 123 4567 Crew", hide = false, group = true))
        assertEquals("Prioritize this conversation", prioritizeMenuLabel(false, "555 123 4567 Crew", hide = true, group = true))
    }

    private fun prio(isConv: Boolean) = PrioritySuggestion("com.whatsapp", "WhatsApp", "k", "Zorblat Test", isConv, useful = 2, pinned = 1)

    @Test fun centrePriorityQuestion_hideOn_noName_hideOff_unchanged() {
        for (conv in listOf(true, false)) {
            val p = prio(conv)
            assertEquals(p.question, priorityQuestionShown(p, hide = false))
            assertTrue(priorityQuestionShown(p, hide = false).contains("Zorblat"))
            val on = priorityQuestionShown(p, hide = true)
            assertFalse(on, on.contains("Zorblat", ignoreCase = true))
            assertTrue(on, on.contains("A person") || on.contains("this conversation"))
        }
        assertEquals("You marked messages from A person useful or pinned them 3 times. Treat A person as important?", priorityQuestionShown(prio(false), hide = true))
        assertEquals("You marked messages in this conversation useful or pinned them 3 times. Treat this conversation as important?", priorityQuestionShown(prio(true), hide = true))
    }

    @Test fun settingsPriorityRow_hideOn_noName_hideOff_unchanged() {
        assertEquals("Zorblat Test", priorityRowName("Zorblat Test", hide = false))
        assertEquals("Zorblat Test is a priority", priorityRowDescription("Zorblat Test", hide = false))
        assertEquals("A person", priorityRowName("Zorblat Test", hide = true))
        assertEquals("A person is a priority", priorityRowDescription("Zorblat Test", hide = true))
    }

    @Test fun profilePeopleRow_hideOn_noName_hideOff_unchanged() {
        assertEquals("555 123 4567", priorityRowName("555 123 4567", hide = false))
        assertEquals("A person", priorityRowName("555 123 4567", hide = true))
        PrivacyPresentationPolicy.hideNames = true
        assertFalse(priorityRowName("Zorblat Test").contains("Zorblat"))
    }

    // ---- directive C (30 Oct): exact whole-sentence checks for the four approved "A person" surfaces ----

    @Test fun directiveC_detailsSpaceLine_exactSentence_onAndOff() {
        val n = spaceRuleNotif(); val r = senderSpaceRule()
        val on = spaceSourceLine(n, r, SpaceCatalog.EMPTY, hide = true)
        assertTrue(on, on.startsWith("Moved to ") && on.endsWith(" because you asked Riyo to always move A person here."))
        assertFalse(on, on.contains("Zorblat") || on.contains("WhatsApp"))
        val off = spaceSourceLine(n, r, SpaceCatalog.EMPTY, hide = false)
        assertTrue(off, off.endsWith("always move Zorblat Test (WhatsApp) here."))
    }

    @Test fun directiveC_centreQuestionEvidenceAndAccept_neverNameThePerson() {
        for (conv in listOf(true, false)) {
            val p = prio(conv)
            assertFalse(p.evidence, p.evidence.contains("Zorblat"))             // provenance line printed with the card
            assertEquals("A person", priorityRowName(p.name, hide = true))      // name part used by accept/decline text
        }
        assertEquals("You marked messages from Zorblat Test useful or pinned them 3 times. Treat Zorblat Test as important?", priorityQuestionShown(prio(false), hide = false))
        assertEquals("You marked messages in Zorblat Test useful or pinned them 3 times. Treat this conversation as important?", priorityQuestionShown(prio(true), hide = false))
    }

    @Test fun directiveC_spioAndRankLower_blankOrNullSender_neverNamesAnyone() {
        // the Spio menu item is only shown when sender != null; the helpers still never invent a name
        assertEquals("Riyo priority for A person", spioPriorityLabel("", hide = true))
        assertEquals("Got it. Riyo will rank A person lower over time", notImportantMessage("Zorblat Test", "Zorblat Test App", hide = true))
        assertFalse(notImportantMessage("Zorblat Test", "WhatsApp", hide = true).contains("Zorblat"))
    }

    // ---- owner wording amendments 30 Oct (OWNER-WORDING-DECISIONS-1030): W-01, W-06, W-08, W-10 ----

    @Test fun w01_spaceLine_conversationSenderApp_onAndOff() {
        val n = spaceRuleNotif()
        val conv = Rule(scope = RuleScope.CONVERSATION, action = RuleAction.MOVE_TO_SPACE, packageName = "com.whatsapp",
            sender = "Zorblat Crew", label = "Zorblat Crew (WhatsApp)")
        val onConv = spaceSourceLine(n, conv, SpaceCatalog.EMPTY, hide = true)
        assertTrue(onConv, onConv.endsWith(" because you asked Riyo to always move this conversation here.") && !onConv.contains("Zorblat"))
        val onSender = spaceSourceLine(n, senderSpaceRule(), SpaceCatalog.EMPTY, hide = true)
        assertTrue(onSender, onSender.endsWith(" because you asked Riyo to always move A person here."))
        val onApp = spaceSourceLine(n, senderSpaceRule(RuleScope.APP), SpaceCatalog.EMPTY, hide = true)
        assertTrue(onApp, onApp.endsWith(" because you asked Riyo to always move WhatsApp here."))
        assertTrue(spaceSourceLine(n, conv, SpaceCatalog.EMPTY, hide = false).endsWith("always move Zorblat Crew (WhatsApp) here."))
        assertTrue(spaceSourceLine(n, senderSpaceRule(), SpaceCatalog.EMPTY, hide = false).endsWith("always move Zorblat Test (WhatsApp) here."))
    }

    @Test fun w06_priorityQuestion_personVsConversation_onAndOff_exact() {
        assertEquals("You marked messages in this conversation useful or pinned them 3 times. Treat this conversation as important?",
            priorityQuestionShown(prio(true), hide = true))
        assertEquals("You marked messages from A person useful or pinned them 3 times. Treat A person as important?",
            priorityQuestionShown(prio(false), hide = true))
        assertEquals("You marked messages in this conversation useful or pinned them 1 time. Treat this conversation as important?",
            priorityQuestionShown(PrioritySuggestion("com.whatsapp", "WhatsApp", "k", "Zorblat Crew", true, useful = 1), hide = true))
        assertEquals("You marked messages in Zorblat Test useful or pinned them 3 times. Treat this conversation as important?",
            priorityQuestionShown(prio(true), hide = false))
        assertEquals("You marked messages from Zorblat Test useful or pinned them 3 times. Treat Zorblat Test as important?",
            priorityQuestionShown(prio(false), hide = false))
    }

    @Test fun w08_homeMenu_groupLineVsSenderLine_distinguishable_onAndOff() {
        assertEquals("Prioritize this conversation", prioritizeMenuLabel(false, GROUP, hide = true, group = true))
        assertEquals("Stop prioritizing this conversation", prioritizeMenuLabel(true, GROUP, hide = true, group = true))
        assertEquals("Prioritize A person", prioritizeMenuLabel(false, PERSON, hide = true))
        assertEquals("Stop prioritizing A person", prioritizeMenuLabel(true, PERSON, hide = true))
        for (on in listOf(true, false))
            assertTrue(prioritizeMenuLabel(on, GROUP, hide = true, group = true) != prioritizeMenuLabel(on, PERSON, hide = true))
        assertEquals("Prioritize $GROUP", prioritizeMenuLabel(false, GROUP, hide = false, group = true))
        assertEquals("Stop prioritizing $PERSON", prioritizeMenuLabel(true, PERSON, hide = false))
    }

    @Test fun w10_worthIt_personAndGroupRows_exactStrings_onAndOff() {
        for (l in listOf("$PERSON (WhatsApp)", GROUP)) {
            val r = row(l, true, WorthVerdict.NOISY)
            val s = r.shownFor(true)
            assertEquals("A person or group", s.label)
            assertEquals("You marked 4 items from A person or group as not important", s.fact)
            assertEquals("A person or group will be held quietly", worthItSnackbar(r, " will be held quietly", true))
            assertEquals("A person or group will always reach you", worthItSnackbar(r, " will always reach you", true))
            assertEquals("A person or group: back to Riyo's own reading", worthItSnackbar(r, ": back to Riyo's own reading", true))
            assertEquals(l, r.label)                                   // row used for rule/Undo is not rewritten
            assertEquals("$l will be held quietly", worthItSnackbar(r, " will be held quietly", false))
            assertEquals("You marked 4 items from $l as not important", r.shownFor(false).fact)
        }
        val one = WorthRow("k", GROUP, "WhatsApp", "com.whatsapp", true, 9, 4, WorthVerdict.NOISY, null, 1, 3)
        assertEquals("You marked 1 item from A person or group as not important", one.shownFor(true).fact)
    }
}
