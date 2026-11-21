package com.riyo.app.rt1

import com.riyo.app.domain.people.ContactEvent
import com.riyo.app.domain.people.LifeMoments
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.PersonNames
import com.riyo.app.domain.rio.RelationshipLabels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Normalizer
import java.time.LocalDate

/**
 * N1 (owner answers A, C, D, F and G): the shared name rule `PersonNames` (NFC, trim, then at most 40 UTF-16 units cut at
 * a whole character), the duplicate check (NFC on both sides, case ignored), the RIO label, and the unchanged "Not now" key.
 *
 * Pure JVM. Every name is synthetic. Characters whose form matters (a composed or a decomposed accent, a vowel sign, a
 * surrogate pair) are built from their code points, so no editor or file encoding can change them; the comment beside
 * each names the code points.
 */
class N1PersonNamesTest {
    private val today = LocalDate.of(2026, 10, 1)
    private fun cp(vararg c: Int) = buildString { c.forEach { appendCodePoint(it) } }
    private fun isNfc(s: String) = Normalizer.isNormalized(s, Normalizer.Form.NFC)

    private val composedJose = "Jos" + cp(0x00E9)        // e with acute as one character (U+00E9)
    private val decomposedJose = "Jose" + cp(0x0301)     // e, then the combining acute (U+0301)
    private val a39 = "a".repeat(39)
    private val kaAa = cp(0x0915, 0x093E)                // DEVANAGARI LETTER KA, then VOWEL SIGN AA (Mc)
    private val grin = cp(0x1F600)                       // an emoji outside the BMP: one surrogate pair
    private val extB = cp(0x20000)                       // a CJK letter outside the BMP (Lo): one surrogate pair

    // ------------------------------------------------------------------ the helper: NFC

    @Test fun aDecomposedName_isSavedComposed() {
        assertTrue("the inputs differ before normalising", composedJose != decomposedJose)
        assertEquals(composedJose, PersonNames.clean(decomposedJose))
        assertTrue(isNfc(PersonNames.clean(decomposedJose)))
    }

    @Test fun composedAndDecomposed_giveTheSameName() {
        assertEquals(PersonNames.clean(composedJose), PersonNames.clean(decomposedJose))
        assertEquals("a composed name is left as it is", composedJose, PersonNames.clean(composedJose))
    }

    @Test fun nfcRunsBeforeTheCut_soAnAccentThatFitsOnceComposedIsKept() {
        val input = a39 + "e" + cp(0x0301)                // 41 units decomposed, 40 once composed
        assertEquals(a39 + cp(0x00E9), PersonNames.clean(input))
        assertEquals("the earlier trim().take(40) dropped the accent", a39 + "e", input.trim().take(40))
    }

    // ------------------------------------------------------------------ the helper: within the limit

    @Test fun aNameWithinTheLimit_isOnlyTrimmed_asBefore() {
        listOf("Asha", "Mom and Dad", "D'Souza-Rao", "x".repeat(40), "आरती", "கார்த்திக்", "فاطمة", "a".repeat(38) + kaAa, "a".repeat(38) + extB)
            .forEach { n ->
                assertEquals("kept: $n", n, PersonNames.clean(n))
                assertEquals("the same as the earlier rule: $n", n.trim().take(40), PersonNames.clean(n))
            }
        assertEquals("Asha", PersonNames.clean("  Asha \t"))
        assertEquals("an ASCII name over the limit is cut where it was", "b".repeat(40), PersonNames.clean("b".repeat(55)))
    }

    // ------------------------------------------------------------------ the helper: the 40 cut (answer F)

    @Test fun theCut_neverSeparatesALetterFromItsMark() {
        val devanagari = a39 + kaAa                        // 41 units: the 41st is the vowel sign of the 40th
        assertEquals(a39, PersonNames.clean(devanagari))
        assertEquals("the earlier rule left the letter without its sign", a39 + cp(0x0915), devanagari.take(40))
        val latin = a39 + "q" + cp(0x0301)                 // q has no composed form with an acute, so NFC keeps the mark apart
        assertEquals(a39, PersonNames.clean(latin))
    }

    @Test fun theCut_neverSplitsASurrogatePair() {
        assertEquals(a39, PersonNames.clean(a39 + grin))
        assertEquals(a39, PersonNames.clean(a39 + extB))
        assertTrue("the earlier rule left half a pair", Character.isHighSurrogate((a39 + grin).take(40).last()))
        val r = PersonNames.clean("Asha " + extB.repeat(30))
        assertTrue(r.length <= 40)
        assertFalse("no lone surrogate at the end", Character.isHighSurrogate(r.last()))
    }

    @Test fun theCut_keepsAZeroWidthJoinerWithBothNeighbours() {
        val joined = "a".repeat(38) + "x" + cp(0x200D) + "y"   // 41 units; x, U+200D and y stay together
        assertEquals("a".repeat(38), PersonNames.clean(joined))
    }

    @Test fun aLetterWithMoreMarksThanTheLimit_isCutAtACodePoint_neverMidPair() {
        val r = PersonNames.clean("a" + cp(0x0301).repeat(45))  // NFC: U+00E1, then 44 combining acutes
        assertEquals(40, r.length)
        assertEquals(cp(0x00E1), r.substring(0, 1))
    }

    @Test fun theCutLeavesNoSpaceAtTheEnd_andCleaningTwiceChangesNothing() {
        val r = PersonNames.clean(a39 + " bcd")
        assertEquals(a39, r)
        listOf(a39 + " bcd", a39 + kaAa, a39 + grin, decomposedJose, "  Asha  ", "a".repeat(60)).forEach {
            assertEquals("idempotent: $it", PersonNames.clean(it), PersonNames.clean(PersonNames.clean(it)))
        }
    }

    @Test fun blank_isLeftToEachCaller() {
        assertEquals("", PersonNames.clean("   "))
        assertEquals("", PersonNames.clean(""))
        assertNull("a blank label is none, as before", RelationshipLabels.clean("   "))
        assertNull(RelationshipLabels.clean(null))
    }

    // ------------------------------------------------------------------ round 2 (L-1): the label field's cut while typing

    @Test fun theFieldsCut_keepsWholeCharacters_withoutNfcOrTrim() {
        val max = RelationshipLabels.MAX
        assertEquals("never half a surrogate pair", a39, PersonNames.cut(a39 + grin, max))
        assertEquals("never a letter without its sign", a39, PersonNames.cut(a39 + kaAa, max))
        assertEquals("text within the limit is left exactly as typed (no NFC)", " $decomposedJose ", PersonNames.cut(" $decomposedJose ", max))
        assertEquals("a space being typed at the end is kept", "Best ", PersonNames.cut("Best ", max))
        assertEquals("the same as the earlier take(MAX) for plain text", "b".repeat(55).take(max), PersonNames.cut("b".repeat(55), max))
    }

    // ------------------------------------------------------------------ the RIO label (answer E)

    @Test fun theRelationshipLabel_takesTheSameRule() {
        assertEquals(composedJose, RelationshipLabels.clean("  $decomposedJose  "))
        assertEquals(a39, RelationshipLabels.clean(a39 + kaAa))
        assertEquals("Mom", RelationshipLabels.clean("Mom"))
        assertEquals("Best Friend", RelationshipLabels.clean(" Best Friend "))
    }

    // ------------------------------------------------------------------ the duplicate check (answer C)

    @Test fun same_comparesNfcOnBothSides_stillIgnoringCase() {
        assertTrue(PersonNames.same(composedJose, decomposedJose))
        assertTrue(PersonNames.same(decomposedJose, composedJose))
        assertTrue("case still ignored", PersonNames.same("JOS" + cp(0x00C9), decomposedJose.lowercase()))
        assertTrue(PersonNames.same("Asha", "asha"))
        assertFalse(PersonNames.same("Asha", "Asha K"))
        assertFalse("canonical equivalence only, not accent folding", PersonNames.same("Jose", composedJose))
    }

    @Test fun aDecomposedContactMatchesAComposedStoredPerson_andTheReverse() {
        val composed = Person(id = 1, name = composedJose)
        val e = ContactEvent(decomposedJose.lowercase(), MomentKind.BIRTHDAY, 11, 14, null)
        assertEquals(1L, LifeMoments.candidates(listOf(e), listOf(composed), emptyList(), emptySet(), "s", today).single().personId)
        val decomposed = Person(id = 2, name = decomposedJose)
        val e2 = ContactEvent("JOS" + cp(0x00C9), MomentKind.BIRTHDAY, 11, 14, null)
        assertEquals(2L, LifeMoments.candidates(listOf(e2), listOf(decomposed), emptyList(), emptySet(), "s", today).single().personId)
        assertNull(LifeMoments.candidates(listOf(e.copy(name = "Rahul")), listOf(composed), emptyList(), emptySet(), "s", today).single().personId)
    }

    // ------------------------------------------------------------------ the "Not now" key (answer D)

    @Test fun theNotNowKey_isUnchanged_onTheNameAsThePhoneGivesIt() {
        val e = ContactEvent(" $decomposedJose ", MomentKind.BIRTHDAY, 11, 14, null)
        val c = LifeMoments.candidates(listOf(e), emptyList(), emptyList(), emptySet(), "s", today).single()
        assertEquals("the same key as before N1", "moment:" + LifeMoments.key("s", decomposedJose.lowercase(), "BIRTHDAY"), c.key)
        assertNotEquals("not moved to NFC", "moment:" + LifeMoments.key("s", composedJose.lowercase(), "BIRTHDAY"), c.key)
        assertTrue("an earlier Not now still holds",
            LifeMoments.candidates(listOf(e), emptyList(), emptyList(), setOf(c.key), "s", today).isEmpty())
        assertEquals("the offer shows the name as the phone gives it (the save cleans it)", decomposedJose, c.name)
    }
}
