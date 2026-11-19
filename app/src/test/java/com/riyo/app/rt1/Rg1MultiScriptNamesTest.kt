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
 * name is synthetic. Names are written as Unicode escapes so the file's encoding cannot change them; the comment beside each
 * shows the name as written.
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
}
