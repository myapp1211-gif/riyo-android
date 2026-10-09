package com.riyo.app.domain

import com.riyo.app.domain.engine.AskDetector
import com.riyo.app.domain.engine.ReachOutLexicon
import com.riyo.app.domain.engine.TextSignals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** DIO V1 lexicon v1 (owner decision DD-2, 2026-10-08). Synthetic text only. */
class ReachOutLexiconTest {
    private val reachOuts = listOf(
        "Call me", "Please call", "pls call when free", "Are you there?", "Where are you?", "Pick up", "Pick up the phone",
        "Call back", "Call karo", "call kar na", "Kahan ho", "Phone utha", "phone uthao", "Dad: call me now",
    )
    private val asksButNotReachOuts = listOf("Can you send the file?", "Please review the doc", "bhej do", "Are you free tomorrow?")
    private val neither = listOf("Hey", "Good morning", "ok", "Jaldi", "jaldi karo", "Pick up the groceries on your way", "Call ended", "Thanks!")

    @Test fun versionIsPinnedWithTheLists() = assertEquals(1, ReachOutLexicon.VERSION)

    @Test fun everyApprovedPhraseIsAReachOut() = reachOuts.forEach { assertTrue(it, ReachOutLexicon.isReachOut(it)) }

    @Test fun reachOutIsAStrictSubsetOfAsk() {
        (reachOuts + asksButNotReachOuts + neither).forEach { t -> if (ReachOutLexicon.isReachOut(t)) assertTrue("subset law: $t", AskDetector.isAsk(t)) }
        asksButNotReachOuts.forEach { assertTrue(it, AskDetector.isAsk(it)); assertFalse(it, ReachOutLexicon.isReachOut(it)) }
    }

    @Test fun jaldiIsUrgencyNotAReachOut() {
        assertTrue(TextSignals.extract("Dad", "Jaldi call karo").urgent)
        assertFalse(ReachOutLexicon.isReachOut("Jaldi"))
        assertFalse(ReachOutLexicon.isReachOut("jaldi karo"))
    }

    @Test fun everydayMessagesAreNotReachOuts() = neither.forEach { assertFalse(it, ReachOutLexicon.isReachOut(it)) }

    @Test fun textSignalCarriesTheFlag_fromTheBodyOnly() {
        assertTrue(TextSignals.extract("Dad", "Please call").reachOutAsk)
        assertFalse(TextSignals.extract("Dad", "Good morning").reachOutAsk)
        // The title is a name; "Call me" as a sender name must not read as a request.
        assertFalse(TextSignals.extract("Call me", "see you at 6").reachOutAsk)
    }

    @Test fun dueLexiconGainsRenewalTerms() {
        assertTrue(TextSignals.extract("ICICI Lombard", "Your policy renewal is on 12 Oct. Renew by 11 Oct to keep cover.").isBillOrDue)
        assertTrue(TextSignals.extract("Insurer", "Your motor policy expires on 14 Oct 2026").isBillOrDue)
        // Unchanged: a plain statement is routine, not due.
        assertFalse(TextSignals.extract("ICICI", "Your monthly statement is ready").isBillOrDue)
    }
}
