package com.riyo.app.rt1

import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.MomentParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Normalizer
import java.time.LocalDate

/**
 * N1-Q1 (owner direction "the Devanagari and Tamil particle rows as drafted, Arabic none, whole words only"): in Tell
 * Riyo, the Devanagari words का की के को मेरा मेरी मेरे and the Tamil words என் எனது என்னுடைய உடைய are dropped from the
 * person only when one stands alone as a whole space-separated word. Nothing is cut from inside a word, Arabic is
 * untouched, and the Latin list behaves as before. Round 2 (owner, OQ-1): person names only; a moment's own title keeps
 * these words exactly as before N1.
 *
 * Pure JVM, through `MomentParser.parse(input, today)` with a fixed today, as in Rg1MultiScriptNamesTest. The names are
 * literal UTF-8 characters (the file is UTF-8 without a BOM); every name is synthetic or a common kinship word.
 */
class N1ParticlesTest {
    private val today = LocalDate.of(2026, 9, 30)

    private fun personOf(input: String): String? {
        val r = MomentParser.parse(input, today)
        assertTrue("understood: $input, got $r", r is MomentParser.Parsed)
        val p = r as MomentParser.Parsed
        assertEquals(MomentKind.BIRTHDAY, p.kind)
        p.person?.let { assertTrue("the name is in NFC", Normalizer.isNormalized(it, Normalizer.Form.NFC)) }
        return p.person
    }

    private val maa = "माँ"           // माँ: MA, VOWEL SIGN AA, CANDRABINDU
    private val amma = "அம்மா"        // அம்மா

    // ------------------------------------------------------------------ Devanagari

    @Test fun maaKaBirthday_givesMaa() {
        assertEquals(maa, personOf("माँ का birthday 5 March"))
    }

    @Test fun eachDevanagariParticle_standingAlone_isDropped() {
        listOf("का", "की", "के", "को").forEach { p -> assertEquals("after the name: $p", maa, personOf("$maa $p birthday 5 March")) }
        listOf("मेरा", "मेरी", "मेरे").forEach { p -> assertEquals("before the name: $p", maa, personOf("$p $maa birthday 5 March")) }
        assertEquals("both together", maa, personOf("मेरी $maa का birthday 5 March"))
    }

    @Test fun devanagari_onlyAParticle_leavesNoPerson() {
        assertNull(personOf("मेरा birthday 5 March"))
    }

    // ------------------------------------------------------------------ Tamil

    @Test fun eachTamilParticle_standingAlone_isDropped() {
        listOf("என்", "எனது", "என்னுடைய").forEach { p -> assertEquals("before the name: $p", amma, personOf("$p $amma birthday 5 March")) }
        assertEquals("after the name", amma, personOf("$amma உடைய birthday 5 March"))
    }

    // ------------------------------------------------------------------ never inside a word

    @Test fun aParticleInsideAWord_isKeptWhole_inEveryScript() {
        assertEquals("starts with की", "कीर्ति", personOf("कीर्ति का birthday 5 March"))
        assertEquals("ends with का", "रेणुका", personOf("रेणुका का birthday 5 March"))
        assertEquals("starts with मेरा", "मेराज", personOf("मेराज birthday 5 March"))
        assertEquals("starts with உடைய", "உடையப்பன்", personOf("உடையப்பன் birthday 5 March"))
        assertEquals("an attached Tamil ending stays as typed", "அம்மாவின்", personOf("அம்மாவின் birthday 5 March"))
    }

    // ------------------------------------------------------------------ Arabic: none

    @Test fun arabic_nothingIsDropped() {
        assertEquals("أمي", personOf("أمي birthday 5 March"))
        assertEquals("فاطمة من", personOf("فاطمة من birthday 5 March"))
    }

    // ------------------------------------------------------------------ round 2 (OQ-1): person paths only, titles as before

    private fun titleOf(input: String): String? {
        val r = MomentParser.parse(input, today)
        assertTrue("understood: $input, got $r", r is MomentParser.Parsed)
        val p = r as MomentParser.Parsed
        assertEquals(MomentKind.CUSTOM, p.kind)
        assertNull("no person in a moment of your own", p.person)
        return p.title
    }

    @Test fun birthdayOf_dropsTheParticles_too() {
        assertEquals("the ofWho person path", maa, personOf("birthday of मेरी $maa 5 March"))
        assertEquals(maa, personOf("birthday of $maa का 5 March"))
    }

    @Test fun aMomentsOwnTitle_keepsEveryWord_asBeforeN1() {
        // The results at the base 18734fc0, before the particle list existed.
        assertEquals("शादी की सालगिरह", titleOf("शादी की सालगिरह 5 March"))
        assertEquals("दादी की पूजा", titleOf("दादी की पूजा 12 Dec"))
        assertEquals("என் பயணம்", titleOf("என் பயணம் 12 Dec"))
    }

    @Test fun aShortTitleWithAParticle_isStillUnderstood_asBeforeN1() {
        assertEquals("the title stays above the 3-unit floor", "पा की", titleOf("पा की 12 Dec"))
    }

    // ------------------------------------------------------------------ round 2 (L-4): punctuation, pinned as built

    @Test fun punctuation_aParticleBeforeACommaOrDanda_isDropped_andOneJoinedByAFullStopOrHyphenIsKept() {
        assertEquals("a comma becomes a space first", maa, personOf("$maa का, birthday 5 March"))
        assertEquals("a danda (U+0964) becomes a space first", maa, personOf("$maa का। birthday 5 March"))
        assertEquals("a full stop at the very end is trimmed first", maa, personOf("$maa का. birthday 5 March"))
        assertEquals("a full stop inside the text stays on the word, so it is not a particle", "का. $maa", personOf("का. $maa birthday 5 March"))
        assertEquals("a hyphen joins one word", "$maa-का", personOf("$maa-का birthday 5 March"))
    }

    // ------------------------------------------------------------------ Latin: unchanged

    @Test fun theLatinList_behavesAsBefore() {
        assertEquals("Dad", personOf("Dad ka birthday 3 March"))
        assertEquals("Mom", personOf("Mom's birthday is November 14"))
        assertEquals("Priya", personOf("birthday of Priya on 2nd Feb"))
        assertEquals("ka inside a word is kept", "Kavya", personOf("Kavya's birthday 5 May"))
        assertNull("my alone leaves no person", personOf("my birthday 5 March"))
        assertEquals("Mom and Dad", personOf("Mom and Dad's birthday 3 May"))
    }
}
