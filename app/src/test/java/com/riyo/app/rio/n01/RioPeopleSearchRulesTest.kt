package com.riyo.app.rio.n01

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.riyo.app.domain.people.Person
import com.riyo.app.rio.n03.N03Sample
import com.riyo.app.ui.people.RioSearch
import com.riyo.app.ui.people.RioSearchWords
import com.riyo.app.ui.people.searchPeople
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rio N-01, search on People: the rules on the mockups' sample (N01-1 to N01-4). Made-up names and labels only. */
class RioPeopleSearchRulesTest {
    private fun find(query: String, people: List<Person> = N03Sample.people) = searchPeople(people, N03Sample::labelsOf, query).map { it.name }

    // ------------------------------------------------------------------ words (approved by name 27 Nov 2026)

    @Test fun everyWord_isExactlyTheApprovedRow() {
        assertEquals("A-02", "Names and labels that match, A to Z.", RioSearchWords.RESULTS)
        assertEquals("A-03", "No one matches", RioSearchWords.NO_MATCH)
        assertEquals("A-04", "Search looks only at the names and labels you typed. Riyo doesn't guess or suggest anyone.", RioSearchWords.NO_MATCH_BODY)
        assertEquals("A-05, and A-005 spoken", "Clear search", RioSearchWords.CLEAR)
        assertEquals("A-22, and A-006 spoken", "Search by name or label", RioSearchWords.FIELD)
    }

    // ------------------------------------------------------------------ D-05 (a): from the start of any word

    @Test fun aMatch_startsAWord_only() {
        assertEquals(listOf(5..8), RioSearch.wordStarts("book club", "club"))
        assertEquals(listOf(0..3), RioSearch.wordStarts("book club", "book"))
        assertTrue("'ela' is inside a word", RioSearch.wordStarts("Bela", "ela").isEmpty())
        assertEquals("every word start", listOf(0..1, 3..4), RioSearch.wordStarts("Bo Bob", "bo"))
        assertEquals("after a mark that is not a letter", listOf(5..7), RioSearch.wordStarts("Mary-Jan", "jan"))
        assertEquals("a phrase", listOf(0..8), RioSearch.wordStarts("book club", "book club"))
    }

    @Test fun caseAndUnicodeForm_areIgnored_andTheQueryIsTrimmed() {
        assertEquals(listOf(0..1), RioSearch.wordStarts("Bela", "bE"))
        assertEquals(listOf(0..1), RioSearch.wordStarts("Bela", "  Be "))
        assertTrue("decomposed query, composed name", RioSearch.matches("José", "José"))
        assertTrue("composed query, decomposed name", RioSearch.matches("José", "José"))
    }

    @Test fun aBlankQuery_matchesNothing() {
        assertTrue(RioSearch.wordStarts("Bela", "").isEmpty())
        assertTrue(RioSearch.wordStarts("Bela", "   ").isEmpty())
        assertTrue(find("").isEmpty())
    }

    // ------------------------------------------------------------------ the sample, as drawn

    @Test fun n01_1_be_findsBelaAndBen() = assertEquals(listOf("Bela", "Ben"), find("Be"))

    @Test fun n01_4_book_andClub_findTheThreeBookClubPeople_AtoZ() {
        assertEquals(listOf("Arin", "Bela", "Juno"), find("book"))
        assertEquals(listOf("Arin", "Bela", "Juno"), find("club"))
        assertEquals("a label word anywhere in the list of labels", listOf("Devi", "Hira"), find("walking"))
    }

    @Test fun n01_3_ela_andZed_findNobody() {
        assertTrue(find("ela").isEmpty())
        assertTrue(find("Zed").isEmpty())
    }

    @Test fun d03_aHiddenPerson_isNeverFound_byNameOrLabel() {
        assertTrue(find("Pim").isEmpty())
        assertFalse("Pim's 'book club' never brings Pim", find("book").contains("Pim"))
    }

    @Test fun signedB4_onlyNamesAndLabels_areSearched_neverANote() {
        val zed = Person(id = 80, name = "Zed", note = "Bela from the book club", uid = "u-Zed")
        assertEquals("the note is never read", listOf("Bela", "Ben"), find("Be", N03Sample.people + zed))
        assertFalse(find("book", N03Sample.people + zed).contains("Zed"))
    }

    // ------------------------------------------------------------------ the marking: bold and underlined, never colour alone

    @Test fun theMatchedPart_isBoldAndUnderlined_only() {
        val m = RioSearch.marked("Bela", "Be")
        assertEquals("Bela", m.text)
        val s = m.spanStyles.single()
        assertEquals(0, s.start); assertEquals(2, s.end)
        assertEquals(FontWeight.Bold, s.item.fontWeight); assertEquals(TextDecoration.Underline, s.item.textDecoration)
        assertEquals("no colour is used to mark", androidx.compose.ui.graphics.Color.Unspecified, s.item.color)
        assertEquals(listOf(5 to 9), RioSearch.marked("book club", "club").spanStyles.map { it.start to it.end })
        assertTrue("a blank query marks nothing", RioSearch.marked("Bela", "").spanStyles.isEmpty())
        assertTrue("no match marks nothing", RioSearch.marked("Bela", "ela").spanStyles.isEmpty())
    }

    @Test fun deterministic() {
        assertEquals(find("b"), find("b"))
        assertEquals(find("b"), searchPeople(N03Sample.people.reversed(), N03Sample::labelsOf, "b").map { it.name })
    }
}
