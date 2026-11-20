package com.riyo.app.rt1

import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.MomentParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Normalizer
import java.time.LocalDate

/**
 * RG-1 (RIO-05), owner direction "a, normalise to NFC": a name in Tell Riyo keeps letters of any script and their combining
 * marks, plus spaces, apostrophes, hyphens and full stops, and is held in NFC.
 *
 * Pure JVM, through the same public entry point as Rt1RioTest: `MomentParser.parse(input, today)` with a fixed today. Every
 * name is synthetic. The names are written as literal UTF-8 characters (the file is UTF-8 without a BOM), not as Unicode
 * escapes; the comment beside each repeats the name or says which code points it holds. The emoji in the round-2 tests
 * below are literal UTF-8 too, so their invisible marks (U+FE0F, U+20E3) do not show in most editors; the comment beside
 * each emoji names its code points.
 */
class Rg1MultiScriptNamesTest {
    private val today = LocalDate.of(2026, 9, 30)

    private fun personOf(input: String): String? {
        val r = MomentParser.parse(input, today)
        assertTrue("understood: $input, got $r", r is MomentParser.Parsed)
        val p = r as MomentParser.Parsed
        assertEquals(MomentKind.BIRTHDAY, p.kind)
        return p.person
    }

    private fun nfc(s: String) = Normalizer.normalize(s, Normalizer.Form.NFC)

    private fun assertKeptWhole(name: String, input: String) {
        val person = personOf(input)
        assertEquals("the name is kept whole", name, person)
        assertTrue("the name is in NFC", Normalizer.isNormalized(person!!, Normalizer.Form.NFC))
    }

    @Test fun latinWithAccents_keepTheirAccents() {
        val jose = "José"                               // José
        val zoe = "Zoë"                                 // Zoë
        assertKeptWhole(jose, "$jose's birthday is 3 March")
        assertKeptWhole(zoe, "$zoe's birthday is November 14")
    }

    @Test fun devanagari_isKeptWhole() {
        val aarti = "आरती"               // आरती (the last sign is a spacing combining mark)
        assertKeptWhole(aarti, "$aarti's birthday is 14 November")
    }

    @Test fun tamil_isKeptWhole() {
        val karthik = "கார்த்திக்"   // கார்த்திக் (with vowel signs and virama marks)
        assertKeptWhole(karthik, "$karthik's birthday is 2 February")
    }

    @Test fun arabic_isKeptWhole() {
        val fatima = "فاطمة"        // فاطمة
        assertKeptWhole(fatima, "$fatima's birthday is 21 June")
    }

    @Test fun anApostropheAndAHyphen_stayInsideTheName() {
        // Case is the parser's existing rule (lower case, first letter of each word raised), so only the letters and the
        // apostrophe and hyphen are pinned here; capitals after a hyphen or apostrophe are an open owner question.
        val person = personOf("D'Souza-Rao's birthday is 5 May")
        assertTrue("apostrophe and hyphen kept, got $person", person.equals("D'Souza-Rao", ignoreCase = true))
        assertTrue("starts with a capital, got $person", person!!.first() == 'D')
    }

    @Test fun composedAndDecomposedAccents_areTheSameNameAfterNfc() {
        val composed = "José"                           // e with acute as one character (U+00E9)
        val decomposed = "José"                        // e followed by the combining acute (U+0301)
        assertTrue("the inputs differ before normalising", composed != decomposed)
        val a = personOf("$composed's birthday is November 14")
        val b = personOf("$decomposed's birthday is November 14")
        assertEquals("the same name after NFC", a, b)
        assertEquals("held in the composed form", composed, a)
        assertEquals(nfc(decomposed), b)
    }

    // RG-1 round 2: a combining mark that does not follow a letter (U+FE0F VARIATION SELECTOR-16, U+20E3 COMBINING
    // ENCLOSING KEYCAP, left behind when the emoji's base symbol becomes a space) never leaks into a name or a title.
    private val heart = "❤️"           // heart emoji: U+2764 then U+FE0F
    private val plane = "✈️"           // airplane emoji: U+2708 then U+FE0F
    private val hashKeycap = "#️⃣"     // keycap number sign: '#', U+FE0F, U+20E3

    @Test fun anEmojiBeforeAName_leavesNoMarkInThePerson() {
        assertEquals("Mom", personOf("$heart Mom's birthday 3 March"))
    }

    @Test fun anEmojiBeforeTheKindWord_doesNotTakeThePersonFromBirthdayOf() {
        assertEquals("Priya", personOf("$heart birthday of Priya 3 March"))
    }

    @Test fun anEnclosingKeycapMark_leavesNoMarkInThePerson() {
        assertEquals("Asha", personOf("$hashKeycap Asha's birthday 3 March"))
    }

    @Test fun anEmojiBeforeATitle_leavesNoMarkInTheTitle() {
        val r = MomentParser.parse("$plane Goa trip 12 Dec", today)
        assertTrue("understood, got $r", r is MomentParser.Parsed)
        val p = r as MomentParser.Parsed
        assertEquals(MomentKind.CUSTOM, p.kind)
        val title = p.title!!
        assertTrue("no U+FE0F anywhere in the title, got $title", '️' !in title)
        assertTrue("the title starts with a letter, got $title", Character.isLetter(title.codePointAt(0)))
        assertEquals("Goa Trip", title)
    }

    // RG-1b: "birthday of X" (MomentParser `ofWho`) takes a name that starts with a letter of any script and goes on with
    // the characters cleanWho keeps, so it gives the same name as "X's birthday". cleanWho still cleans it and makes it NFC.
    @Test fun birthdayOf_anAccentedName_isKeptWhole_andMatchesThePossessiveForm() {
        val jose = "José"                               // José, e with acute as one character (U+00E9)
        assertKeptWhole(jose, "birthday of $jose 3 March")
        assertEquals("the same name both ways", personOf("$jose's birthday 3 March"), personOf("birthday of $jose 3 March"))
    }

    @Test fun birthdayOf_aDecomposedAccent_isHeldInTheComposedForm() {
        val composed = "José"                           // e with acute as one character (U+00E9)
        val decomposed = "Jose" + 0x0301.toChar()      // e, then the combining acute (U+0301), built from its code so no editor composes it
        assertTrue("the inputs differ before normalising", composed != decomposed)
        assertKeptWhole(composed, "birthday of $decomposed 3 March")
    }

    @Test fun birthdayOf_aDevanagariName_isKeptWhole_andMatchesThePossessiveForm() {
        val aarti = "आरती"               // आरती (the last sign is a spacing combining mark)
        assertKeptWhole(aarti, "birthday of $aarti 14 November")
        assertEquals("the same name both ways", personOf("$aarti's birthday 14 November"), personOf("birthday of $aarti 14 November"))
    }

    @Test fun birthdayOf_aTamilName_isKeptWhole_andMatchesThePossessiveForm() {
        val karthik = "கார்த்திக்"   // கார்த்திக் (with vowel signs and virama marks)
        assertKeptWhole(karthik, "birthday of $karthik 2 February")
        assertEquals("the same name both ways", personOf("$karthik's birthday 2 February"), personOf("birthday of $karthik 2 February"))
    }

    @Test fun birthdayOf_anEmojiBeforeTheKindWordOrAfterTheName_leavesNoMarkInTheName() {
        // The control: the same input as anEmojiBeforeTheKindWord_doesNotTakeThePersonFromBirthdayOf, repeated so this group
        // reads on its own. It passes before and after RG-1b.
        assertEquals("Priya", personOf("$heart birthday of Priya 3 March"))
        assertEquals("José", personOf("$heart birthday of José 3 March"))       // José with U+00E9
        assertEquals("José", personOf("birthday of José $heart 3 March"))       // José with U+00E9
    }
}
