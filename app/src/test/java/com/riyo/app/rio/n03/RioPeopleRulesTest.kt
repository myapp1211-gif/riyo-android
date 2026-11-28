package com.riyo.app.rio.n03

import com.riyo.app.domain.people.Person
import com.riyo.app.ui.people.RioPeople
import com.riyo.app.ui.people.RioPeopleWords
import com.riyo.app.ui.people.RioDatesWords
import com.riyo.app.ui.people.draftLabelSpoken
import com.riyo.app.ui.people.draftLabels
import com.riyo.app.ui.people.personRowSpoken
import com.riyo.app.ui.people.removeLabelSpoken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sample of mockups_rio_n01_n03_r2_1127 (N03-1, N03-2, N01-1 to N01-4). Made-up names and labels only. */
internal object N03Sample {
    private var next = 0L
    private fun p(name: String, hidden: Boolean = false) = Person(id = ++next, name = name, uid = "u-$name", hidden = hidden)
    val arin = p("Arin"); val bela = p("Bela"); val ben = p("Ben"); val cato = p("Cato"); val devi = p("Devi"); val elio = p("Elio")
    val fern = p("Fern"); val gale = p("Gale"); val hira = p("Hira"); val ivo = p("Ivo"); val juno = p("Juno")
    /** Hidden (N03-2): never listed, never searched, never counted, never named. */
    val pim = p("Pim", hidden = true)
    /** Stored order is not the shown order. */
    val people = listOf(juno, pim, arin, ivo, ben, bela, hira, cato, gale, devi, fern, elio)
    val labels: Map<String, List<String>> = mapOf(
        "u-Arin" to listOf("college friend", "book club"), "u-Bela" to listOf("sister", "book club"), "u-Ben" to listOf("neighbour"),
        "u-Cato" to listOf("cousin"), "u-Devi" to listOf("neighbour", "walking"), "u-Elio" to listOf("work"), "u-Fern" to listOf("college friend"),
        "u-Gale" to listOf("aunt"), "u-Hira" to listOf("school friend", "neighbour", "walking"), "u-Juno" to listOf("work", "book club"),
        "u-Pim" to listOf("book club"),
    )
    fun labelsOf(p: Person): List<String> = labels[p.uid].orEmpty()
}

class RioPeopleRulesTest {

    // ------------------------------------------------------------------ words (WORDING_SHEET_R2 group A, approved by name 27 Nov 2026)

    @Test fun everyWord_isExactlyTheApprovedRow() {
        assertEquals("A-01", "See all", RioDatesWords.SEE_ALL)
        assertEquals("A-21", "People", RioPeopleWords.TITLE)
        assertEquals("A-24", "People are listed A to Z. Labels are shown in the order you added them.", RioPeopleWords.CAPTION)
        assertEquals("A-25", "Add someone", RioPeopleWords.ADD_SOMEONE)
        assertEquals("A-26", "No one here yet", RioPeopleWords.EMPTY_TITLE)
        assertEquals("A-27", "People you add, or remember with Tell Riyo or Riyo found, show here, A to Z.", RioPeopleWords.EMPTY_BODY)
        assertEquals("A-28", listOf("Step 1 of 3", "Step 2 of 3", "Step 3 of 3"), (1..3).map { RioPeopleWords.step(it) })
        assertEquals("A-29", "Their name", RioPeopleWords.NAME_HEADING)
        assertEquals("A-30", "The name you use for them. Riyo doesn't look them up or link them to a contact.", RioPeopleWords.NAME_LINE)
        assertEquals("A-31", "Name", RioPeopleWords.NAME_FIELD)
        assertEquals("A-32", "Up to 40 characters.", RioPeopleWords.NAME_CAP)
        assertEquals("A-33", "Next", RioPeopleWords.NEXT)
        assertEquals("A-34", "Optional. Up to 3 labels, in your words, in the order you add them. Only you see them.", RioPeopleWords.LABELS_LINE)
        assertEquals("A-35", "Skip", RioPeopleWords.SKIP)
        assertEquals("A-36", "A day to remember", RioPeopleWords.DAY_HEADING)
        assertEquals("A-37", "Optional. A birthday, an anniversary or another day.", RioPeopleWords.DAY_LINE)
        assertEquals("A-38", "A birthday shows its day and month only.", RioPeopleWords.DAY_BIRTHDAY)
        assertEquals("A-39", "Add Lumi to People?", RioPeopleWords.check("Lumi"))
        assertEquals("A-40", "Labels", RioPeopleWords.CHECK_LABELS)
        assertEquals("A-41", "Day", RioPeopleWords.CHECK_DAY)
        assertEquals("A-42", "Riyo adds no one by itself. You can change or remove any of this later on their page.", RioPeopleWords.CHECK_LINE)
        assertEquals("A-43", "Back", RioPeopleWords.BACK)
        assertEquals("A-44", "Add Lumi", RioPeopleWords.add("Lumi"))
        assertEquals("A-45", "Lumi is in People now.", RioPeopleWords.added("Lumi"))
        assertEquals("A-46", "Someone called Juno is already in People.", RioPeopleWords.sameName("Juno"))
        assertEquals("A-47", "You can open their page, or add another person with the same name.", RioPeopleWords.SAME_NAME_LINE)
        assertEquals("A-48", "Open Juno's page", RioPeopleWords.openPage("Juno"))
        assertEquals("A-49", "Add another Juno", RioPeopleWords.addAnother("Juno"))
        assertEquals("A-50", "Leave without adding Lumi?", RioPeopleWords.leave("Lumi"))
        assertEquals("A-51", "What you typed here isn't kept.", RioPeopleWords.LEAVE_LINE)
        assertEquals("A-52", "Keep going", RioPeopleWords.KEEP_GOING)
        assertEquals("A-53", "Leave", RioPeopleWords.LEAVE)
        assertEquals("the owner's step 2 button (L2498)", "Add", RioPeopleWords.ADD)
    }

    // ------------------------------------------------------------------ spoken labels (ACCESSIBILITY_R2, approved by name 27 Nov 2026)

    @Test fun everySpokenLabel_isExactlyTheApprovedRow_andItsExamples() {
        assertEquals("A-001", "See all people", RioPeopleWords.SEE_ALL_PEOPLE_SPOKEN)
        // A-004, its three examples word for word, and the no-label form.
        assertEquals("Arin, college friend, book club. Opens Arin's page.", personRowSpoken("Arin", listOf("college friend", "book club")))
        assertEquals("Bela, sister, book club. Opens Bela's page.", personRowSpoken("Bela", listOf("sister", "book club")))
        assertEquals("Ben, neighbour. Opens Ben's page.", personRowSpoken("Ben", listOf("neighbour")))
        assertEquals("D-15 a: the name only", "Ivo. Opens Ivo's page.", personRowSpoken("Ivo", emptyList()))
        assertEquals("A-007", "Back", RioPeopleWords.BACK_SPOKEN)
        assertEquals("A-008", "Add someone", RioPeopleWords.ADD_SOMEONE)
        assertEquals("A-019", "Name", RioPeopleWords.NAME_FIELD)
        assertEquals("A-020", "Leave Add someone", RioPeopleWords.CLOSE_SPOKEN)
        assertEquals("A-021", "Who they are to you, school friend", draftLabelSpoken("school friend"))
        assertEquals("A-022", "Remove label school friend", removeLabelSpoken("school friend"))
        assertEquals("A-024", "A day to remember, for example birthday 14 November", RioPeopleWords.DAY_FIELD_SPOKEN)
        assertEquals("A-025", "Leave without adding Lumi?", RioPeopleWords.leave("Lumi"))
    }

    @Test fun aRowsSpokenLabel_keepsTheLabelsInTheOrderAdded_andCarriesNoCount() {
        val s = personRowSpoken("Hira", listOf("school friend", "neighbour", "walking"))
        assertEquals("Hira, school friend, neighbour, walking. Opens Hira's page.", s)
        assertFalse("no number of labels", s.any(Char::isDigit))
        assertEquals("the order added, never sorted", "Hira, walking, neighbour. Opens Hira's page.", personRowSpoken("Hira", listOf("walking", "neighbour")))
    }

    // ------------------------------------------------------------------ A to Z, hidden people apart (N03-1, N03-2; D-04 a)

    @Test fun theList_isAtoZByNameOnly_underLetters_hiddenPeopleLeftOut() {
        val groups = RioPeople.groups(N03Sample.people)
        assertEquals(listOf("A", "B", "C", "D", "E", "F", "G", "H", "I", "J"), groups.map { it.letter })
        assertEquals(listOf("Arin", "Bela", "Ben", "Cato", "Devi", "Elio", "Fern", "Gale", "Hira", "Ivo", "Juno"), groups.flatMap { it.people }.map { it.name })
        assertEquals(listOf("Bela", "Ben"), groups.single { it.letter == "B" }.people.map { it.name })
        assertFalse("Pim is hidden: absent, nothing stands in", groups.flatMap { it.people }.any { it.hidden || it.name == "Pim" })
        assertFalse("no letter for a hidden person alone", groups.any { it.letter == "P" })
    }

    @Test fun everyoneHidden_isTheEmptyList() {
        assertTrue(RioPeople.groups(listOf(N03Sample.pim)).isEmpty())
        assertTrue(RioPeople.groups(emptyList()).isEmpty())
    }

    @Test fun aLetterThatComesRoundAgain_getsItsOwnRun() {
        // A legacy name stored with a leading space sorts first by the shipped rule but shows the letter B.
        val list = listOf(Person(id = 1, name = " Bob"), Person(id = 2, name = "Alice"), Person(id = 3, name = "Ben"))
        assertEquals(listOf("B", "A", "B"), RioPeople.groups(list).map { it.letter })
        assertEquals(listOf(" Bob", "Alice", "Ben"), RioPeople.groups(list).flatMap { it.people }.map { it.name })
    }

    // ------------------------------------------------------------------ the same name (N03-9; D-08 a with a2)

    @Test fun aNameAlreadyInPeople_isFound_caseAndUnicodeFormIgnored() {
        assertSame(N03Sample.juno, RioPeople.sameName(N03Sample.people, "Juno"))
        assertSame(N03Sample.juno, RioPeople.sameName(N03Sample.people, "  jUNO "))
        val composed = Person(id = 90, name = "Jos" + "é")
        assertSame("a decomposed typing finds the composed name", composed, RioPeople.sameName(listOf(composed), "José"))
        assertNull(RioPeople.sameName(N03Sample.people, "Lumi"))
        assertNull("nothing typed", RioPeople.sameName(N03Sample.people, "   "))
    }

    @Test fun a2_aHiddenPersonNeverCounts_soTheNoticeNeverNamesThem() {
        assertNull(RioPeople.sameName(N03Sample.people, "Pim"))
        assertNull(RioPeople.sameName(N03Sample.people, "pim"))
        val shown = Person(id = 91, name = "Pim")
        assertSame("a visible Pim still counts", shown, RioPeople.sameName(N03Sample.people + shown, "Pim"))
    }

    // ------------------------------------------------------------------ step 2's draft (signed B (1), owner MQ-3)

    @Test fun theDraftLabels_upTo3_inTheOrderAdded_aRepeatOrBlankLeftOut_eachCleaned() {
        assertEquals(listOf("school friend", "work", "aunt"), draftLabels(listOf("school friend", "School Friend", " ", "work", "aunt", "cousin")))
        assertEquals("cleaned by the shipped rule", listOf("sister"), draftLabels(listOf("  sister  ")))
        assertEquals("40 at a whole character", listOf("a".repeat(40)), draftLabels(listOf("a".repeat(45))))
        assertEquals("the order added is kept", listOf("walking", "neighbour"), draftLabels(listOf("walking", "neighbour")))
        assertTrue(draftLabels(emptyList()).isEmpty())
        assertTrue("blank only", draftLabels(listOf("", "   ")).isEmpty())
    }

    @Test fun deterministic() {
        assertEquals(RioPeople.groups(N03Sample.people), RioPeople.groups(N03Sample.people.reversed()))
        assertEquals(draftLabels(listOf("a", "b")), draftLabels(listOf("a", "b")))
    }
}
