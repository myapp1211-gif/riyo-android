package com.riyo.app.domain.mio.recurring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mio MB-1 (signed M5 R6 RK-4; M5 section 9 test 7): the D8 note is replaced by the owner's P2-C-1 Rev 1 sentences, approved by
 * name (L2496 item 7; sha256 6afbdb3f8f57a9e05122cb3a442a0837f82c3595ac225396bb8be3a84ed43816, line 33), word for word, sentences
 * 1 to 4 only: the fifth appears only once the add-by-hand screens exist. Test 8 (no notification, Home line or badge) stays with
 * the existing scans (A22BoundaryScanTest, RecurringScansTest).
 */
class D8NoteTest {
    private val approved = listOf(
        "Riyo can only suggest what it has seen in alerts it still keeps.",
        "To match payments with your list, Riyo matches shop names after ignoring letter case and trimming or collapsing whitespace.",
        "Punctuation and company suffixes must match.",
        "Riyo has no list of well-known shop names and does not check who a shop is, so it may miss a payment or show the same shop twice when an alert writes its name differently.",
    )
    private val fifth = "A monthly subscription often needs you to add it, and you can add its payments by hand."

    /**
     * Restated at equal strength under the owner's standing build delegation (Master's pin P-20 of the MB-2 plan) (plan R5 section 4; RK-4 and the owner's D8 line: sentence 5 "only once the add-by-hand screens exist", which
     * MB-2 builds, E-14). Was theNoteIsSentencesOneToFourWordForWord: assertEquals(approved.joinToString(" "), ...).
     */
    @Test fun theNoteIsAllFiveSentencesWordForWord() {
        assertEquals((approved + fifth).joinToString(" "), RecurringStrings.UNLISTED_MERCHANT_NOTE)
    }

    /**
     * Restated at equal strength under the owner's standing build delegation (Master's pin P-20 of the MB-2 plan). Was theFifthSentenceIsWithheldUntilTheAddByHandScreensExist (assertFalse(...contains(fifth)),
     * assertFalse(...contains("add it")) and the negative control with the full text).
     */
    @Test fun theFifthSentenceIsShownOnlyBecauseTheAddByHandScreensExist() {
        assertTrue(RecurringStrings.UNLISTED_MERCHANT_NOTE.endsWith(fifth))
        // The condition of the fifth sentence: the add-by-hand screens exist and are reached from both sections (S-02 and S-04).
        val ui = listOf(java.io.File("src/main/java/com/riyo/app/ui/mio/recurring"), java.io.File("app/src/main/java/com/riyo/app/ui/mio/recurring")).first { it.isDirectory }
        val forms = java.io.File(ui, "RecurringForms.kt")
        assertTrue("the add-by-hand screens exist", forms.isFile && forms.readText().contains("fun AddByHandForm("))
        val screens = java.io.File(ui, "RecurringScreens.kt").readText()
        assertTrue("Subscriptions offers Add by hand", screens.substringAfter("fun SubscriptionsContent(").substringBefore("\nfun ").contains("onAddByHand"))
        assertTrue("AutoPay offers Add by hand", screens.substringAfter("fun AutopayContent(").substringBefore("\nfun ").contains("onAddByHand"))
        // Negative control: sentences 1 to 4 alone are a different string.
        assertTrue(approved.joinToString(" ") != RecurringStrings.UNLISTED_MERCHANT_NOTE)
    }

    @Test fun noOldD8SentenceRemains() {
        val old = listOf(
            "It compares shop names after ignoring capital letters, punctuation and words like Ltd, Pvt, India, UPI or Payments.",
            "Riyo has no list of well-known shop names, so it may miss a payment, show a shop twice, or treat two names that differ only in those words as one shop.",
            "capital letters", "words like Ltd", "treat two names",
        )
        old.forEach { assertFalse(it, RecurringStrings.UNLISTED_MERCHANT_NOTE.contains(it)) }
    }
}
