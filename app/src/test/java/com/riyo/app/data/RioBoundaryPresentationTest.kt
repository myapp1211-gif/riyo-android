package com.riyo.app.data

import com.riyo.app.domain.people.Person
import com.riyo.app.domain.rio.Rhythm
import com.riyo.app.domain.rio.RelationshipContext
import com.riyo.app.domain.rio.RelationshipIntention
import com.riyo.app.domain.rio.Ritual
import com.riyo.app.domain.rio.SuggestionSuppression
import com.riyo.app.domain.rio.SuggestionSuppressionKind
import com.riyo.app.ui.PeopleUi
import com.riyo.app.ui.people.REMOVE_CONTEXT_FAILED
import com.riyo.app.ui.people.RioBoundary
import com.riyo.app.ui.people.alsoNames
import com.riyo.app.ui.people.comingUpList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * RIO slices B, C and D at the presentation boundary (pure, no screen): who a shared record names, what a sealed person
 * contributes to People UI state, and that Person Detail state carries no Moment text. Owner rulings of 4 Nov 2026.
 */
class RioBoundaryPresentationTest {
    private fun p(name: String, uid: String, hidden: Boolean = false) = Person(name = name, uid = uid, hidden = hidden)
    private val main get() = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }
    private fun src(rel: String) = main.resolve(rel).readText()

    // ------------------------------------------------------------------ B: who a shared record names

    @Test fun b3_aHiddenParticipantIsAPerson_whetherHideNamesIsOnOrOff() {
        val ui = { hide: Boolean -> PeopleUi(people = listOf(p("Amma", "a"), p("Secretname", "s", hidden = true), p("Bina", "b")), hideNames = hide) }
        assertEquals(listOf("A person", "Bina"), alsoNames(ui(true), setOf("a", "s", "b"), "a"))
        assertEquals("Q3 masking is independent of the global switch", listOf("A person", "Bina"), alsoNames(ui(false), setOf("a", "s", "b"), "a"))
        assertFalse(alsoNames(ui(false), setOf("a", "s", "b"), "a").joinToString().contains("Secretname"))
    }

    @Test fun b4_aSealedParticipantIsNeverShown_noPlaceholderNoIdentityNoSign() {
        // A sealed person is no longer in the people list People shows (Core lists ACTIVE people only).
        listOf(true, false).forEach { hide ->
            val ui = PeopleUi(people = listOf(p("Amma", "a"), p("Bina", "b")), hideNames = hide)
            assertEquals(listOf("Bina"), alsoNames(ui, setOf("a", "b", "sealed-uid"), "a"))
            assertTrue("a record whose only other participant is sealed shows no 'Also' line at all", alsoNames(ui, setOf("a", "sealed-uid"), "a").isEmpty())
        }
    }

    @Test fun b5_peopleWithTheSameNameStayDistinct_byUidNeverByName() {
        val ui = PeopleUi(people = listOf(p("Amma", "a1"), p("Amma", "a2", hidden = true), p("Amma", "a3")), hideNames = false)
        assertEquals("only the hidden Amma is masked", listOf("A person", "Amma"), alsoNames(ui, setOf("a1", "a2", "a3"), "a1"))
        assertEquals(listOf("A person"), alsoNames(ui, setOf("a1", "a2"), "a1"))
        assertEquals(listOf("Amma"), alsoNames(ui, setOf("a1", "a3"), "a1"))
    }

    @Test fun b6_sealedPeopleLeaveRioUiState_aSharedRecordKeepsItsSurvivor_hiddenStays() {
        val active = setOf("a", "h")                                   // Core lists Asha and a hidden person; "s" is sealed
        val ctx = mapOf("a" to RelationshipContext("a", label = "Friend"), "s" to RelationshipContext("s", label = "Secret"), "h" to RelationshipContext("h", label = "Hid"))
        val ints = listOf(RelationshipIntention(1, "own sealed", false, setOf("s"), 0, 0, "i1"), RelationshipIntention(2, "shared", false, setOf("a", "s"), 0, 0, "i2"),
            RelationshipIntention(3, "hidden own", false, setOf("h"), 0, 0, "i3"))
        val rits = listOf(Ritual(1, "sealed ritual", Rhythm.NONE, personUids = setOf("s")), Ritual(2, "shared ritual", Rhythm.NONE, personUids = setOf("a", "s")))
        val sup = listOf(SuggestionSuppression("s", "i2", SuggestionSuppressionKind.NOT_FROM_THIS), SuggestionSuppression("a", "i2", SuggestionSuppressionKind.NOT_FROM_THIS))
        val r = RioBoundary.forActivePeople(active, ctx, ints, rits, sup)
        assertEquals(setOf("a", "h"), r.context.keys)
        assertEquals(listOf(2L, 3L), r.intentions.map { it.id })
        assertEquals("the sealed participant is absent from the shared Intention", setOf("a"), r.intentions.first { it.id == 2L }.personUids)
        assertEquals(listOf(2L), r.rituals.map { it.id })
        assertEquals(setOf("a"), r.rituals.single().personUids)
        assertEquals(listOf("a"), r.suppressions.map { it.personUid })
    }

    @Test fun b7_hiddenOnlyRitualsStayOutOfComingUp_aSharedOneStaysForTheVisibleParticipant() {
        val today = LocalDate.of(2026, 10, 7)   // a Wednesday
        val weekly = { id: Long, who: Set<String> -> Ritual(id, "call $id", Rhythm.WEEKLY, weekday = 7, personUids = who) }
        val ui = PeopleUi(loaded = true, people = listOf(p("Amma", "a"), p("Hid", "h", hidden = true)), today = today, rituals = listOf(weekly(1, setOf("h")), weekly(2, setOf("a", "h"))))
        assertEquals(listOf("call 2"), comingUpList(ui).map { it.first.text })
    }

    // ------------------------------------------------------------------ C: wording

    @Test fun c5_theFailureTextIsTheOwnersExactString_andTheScreenShowsIt() {
        assertEquals("Couldn't remove this context. Nothing was changed. Try again.", REMOVE_CONTEXT_FAILED)
        assertTrue(src("ui/people/PeopleScreen.kt").contains("REMOVE_CONTEXT_FAILED"))
        assertTrue("the ViewModel reports the result instead of ignoring it", Regex("""fun removeContext\(p: Person, [^)]*\)""").containsMatchIn(src("ui/PeopleViewModel.kt")))
    }

    // ------------------------------------------------------------------ D: no Moment text in RIO Person Detail

    @Test fun d1_peopleUiStateCarriesNoMomentObjects() {
        val types = PeopleUi::class.java.declaredFields.joinToString("\n") { "${it.name}: ${it.genericType}" }
        assertFalse("PeopleUi holds Lio Moments:\n$types", types.contains("LioMemory"))
        assertFalse("PeopleUi keeps a Moment map", PeopleUi::class.java.declaredFields.any { it.name == "momentsWith" })
    }

    @Test fun d2_personDetailAndItsViewModelNeverReadOrShowMomentTitlesOrText() {
        val vm = src("ui/PeopleViewModel.kt"); val screen = src("ui/people/PeopleScreen.kt"); val rituals = src("ui/people/RitualsUi.kt")
        listOf("LioMemory", "observeMemories", "momentsWith").forEach { assertFalse("PeopleViewModel mentions $it", vm.contains(it)) }
        listOf("LioMemory", "momentsWith", "MOMENTS WITH THEM", "m.heading").forEach { assertFalse("PeopleScreen mentions $it", screen.contains(it)) }
        assertFalse(rituals.contains("momentsWith") || rituals.contains("LioMemory"))
    }
}
