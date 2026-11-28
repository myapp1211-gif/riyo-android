package com.riyo.app.rio.circles

import com.riyo.app.domain.people.Person
import com.riyo.app.domain.rio.CircleCaption
import com.riyo.app.domain.rio.CircleNames
import com.riyo.app.domain.rio.RioCircle
import com.riyo.app.domain.rio.RioCircleLayout
import com.riyo.app.domain.rio.RioCircleMarks
import com.riyo.app.ui.people.RioBoundary
import com.riyo.app.ui.people.RioCircleWords
import com.riyo.app.ui.people.searchCircles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Circles phase 0 R4, section 4, T-R1 to T-R12: the pure circle rules (signed RIO Amendment A clauses (3), (5), (6), (7), (9), (13),
 * section 13 q3; the owner's C-Q5 reading of the "+"; R5's six places). Plain JVM; made-up names only.
 */
class RioCirclesRulesTest {
    private fun circle(name: String, place: Int? = null, vararg members: String) = RioCircle("uid-$name", name, place, members.toSet())
    private fun person(name: String, hidden: Boolean = false) = Person(id = name.hashCode().toLong(), name = name, uid = "p-$name", hidden = hidden)

    private val five = listOf(circle("Relatives"), circle("Family"), circle("My Love"), circle("Colleagues"), circle("Friends"))

    // ------------------------------------------------------------------ T-R1 [A (6)]

    @Test fun t_r1_circleNames_nfcTrim40AtAWholeCharacter_blankIsNothing_noPresets() {
        val decomposed = "José"; val composed = "José"
        assertEquals(composed, CircleNames.clean("  $decomposed  "))
        assertEquals("x".repeat(39), CircleNames.clean("x".repeat(39) + "😀"))     // an emoji (2 units) at 40 does not fit whole
        assertEquals("y".repeat(40), CircleNames.clean("y".repeat(50)))
        assertEquals(40, CircleNames.MAX)
        assertNull("blank means nothing made", CircleNames.clean("   "))
        assertNull(CircleNames.clean(null))
        val main = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }
        val rules = main.resolve("domain/rio/Circles.kt").readText()
        listOf("presets", "suggestions", "default name").forEach { assertFalse("no preset or suggestion list ($it)", rules.contains(it)) }
        assertFalse("no list of names to choose from", Regex("listOf\\(\\s*\"").containsMatchIn(rules))
        assertTrue("no preset field", CircleNames::class.java.declaredFields.none { it.name.contains("preset", ignoreCase = true) })
    }

    // ------------------------------------------------------------------ T-R2 [A 1; RG-1 a]

    @Test fun t_r2_circlesAndMembersAToZ_byLowercaseName_asPeopleList_nonLatinIncluded() {
        val mixed = listOf(circle("zeta"), circle("Alpha"), circle("अम्मा"), circle("beta"), circle("École"))
        assertEquals(mixed.sortedBy { it.name.lowercase() }.map { it.name }, RioCircleLayout.aToZ(mixed).map { it.name })
        assertEquals(listOf("Alpha", "beta", "zeta"), RioCircleLayout.aToZ(mixed).map { it.name }.filter { it.all { ch -> ch.code < 128 } })
        val people = listOf(person("cato"), person("Bela"), person("Arin"))
        val c = circle("Family", null, "p-cato", "p-Bela", "p-Arin")
        assertEquals("members A to Z by the same rule", listOf("Arin", "Bela", "cato"), RioBoundary.shownMembers(c, people).map { it.name })
    }

    // ------------------------------------------------------------------ T-R3

    @Test fun t_r3_defaultPlacement_fillsPlaces1To6_AToZ_inFillOrder() {
        assertEquals(listOf(1, 2, 3, 4, 5, 6), RioCircleLayout.FILL_ORDER)
        val placed = RioCircleLayout.placed(five)
        assertEquals(mapOf(1 to "Colleagues", 2 to "Family", 3 to "Friends", 4 to "My Love", 5 to "Relatives"), placed.mapValues { it.value.name })
        assertEquals(listOf(6), RioCircleLayout.freePlaces(five))
    }

    // ------------------------------------------------------------------ T-R4 [A 5]

    @Test fun t_r4_aMovedCircleKeepsItsPlace_throughANewCircleARenameADeleteAndARestart_andRiyoNeverMovesIt() {
        val moved = five.map { if (it.name == "Colleagues") it.copy(place = 6) else it }
        fun at6(list: List<RioCircle>) = RioCircleLayout.placed(list)[6]?.uid
        assertEquals("uid-Colleagues", at6(moved))
        assertEquals("unmoved circles keep A to Z among the free places",
            mapOf(1 to "Family", 2 to "Friends", 3 to "My Love", 4 to "Relatives", 6 to "Colleagues"), RioCircleLayout.placed(moved).mapValues { it.value.name })
        assertEquals("a new circle", "uid-Colleagues", at6(moved + circle("Aunts")))
        assertEquals("a rename (of itself)", "uid-Colleagues", at6(moved.map { if (it.uid == "uid-Colleagues") it.copy(name = "Zoo") else it }))
        assertEquals("a delete of another", "uid-Colleagues", at6(moved.filterNot { it.name == "Family" }))
        assertEquals("a restart (the same rows again)", RioCircleLayout.placed(moved), RioCircleLayout.placed(moved.map { it.copy() }))
    }

    // ------------------------------------------------------------------ T-R5

    @Test fun t_r5_moreThanSix_isThePlainList_andBackToSixThePictureReturns_withMovedCirclesKept() {
        val seven = five.map { if (it.name == "Friends") it.copy(place = 6) else it } + circle("Aunts") + circle("Book club")
        assertFalse(RioCircleLayout.showsPicture(seven))
        assertTrue("no picture places", RioCircleLayout.placed(seven).isEmpty())
        assertEquals("the plain list, A to Z", seven.map { it.name }.sortedBy { it.lowercase() }, RioCircleLayout.aToZ(seven).map { it.name })
        val six = seven.filterNot { it.name == "Book club" }
        assertTrue(RioCircleLayout.showsPicture(six))
        assertEquals("the moved circle is back in its place", "uid-Friends", RioCircleLayout.placed(six)[6]?.uid)
    }

    // ------------------------------------------------------------------ T-R6

    @Test fun t_r6_theCaption() {
        assertEquals(CircleCaption.A_TO_Z, RioCircleLayout.caption(five))
        assertEquals(CircleCaption.WHERE_YOU_PUT_THEM, RioCircleLayout.caption(five.map { if (it.name == "Family") it.copy(place = 3) else it }))
        assertEquals("Placed A to Z. Position and arc mean nothing.", RioCircleWords.PLACED_A_TO_Z)
        assertEquals("Placed where you put them. Position and arc mean nothing.", RioCircleWords.PLACED_WHERE_YOU_PUT_THEM)
    }

    // ------------------------------------------------------------------ T-R7

    @Test fun t_r7_moveIsAvailableOnlyWhenAFreePlaceExists() {
        assertTrue(RioCircleLayout.canMove(five))
        val six = five + circle("Aunts")
        assertFalse("six places taken", RioCircleLayout.canMove(six))
        assertFalse("more than six circles", RioCircleLayout.canMove(six + circle("Book club")))
        assertEquals("Not available: every place in the picture is taken.", RioCircleWords.NOT_AVAILABLE)
    }

    // ------------------------------------------------------------------ T-R8 [A 5, R7-M2, M3; C-Q5]

    @Test fun t_r8_thePlus_isShownExactlyWhenMoreThanTwoMembersAreShown_hiddenSealedAndPurgedNeverCount_noNumber() {
        val bela = person("Bela"); val cato = person("Cato"); val gale = person("Gale", hidden = true); val dina = person("Dina")
        val family = circle("Family", null, bela.uid, cato.uid, gale.uid, "p-sealed", "p-purged")
        val active = setOf(bela.uid, cato.uid, gale.uid, dina.uid)                     // "p-sealed" is sealed; "p-purged" is gone
        val read = RioBoundary.forActivePeople(active, emptyMap(), emptyList(), emptyList(), emptyList(), listOf(family)).circles.single()
        val people = listOf(bela, cato, gale, dina)
        val marks = RioCircleMarks.of(RioBoundary.shownMembers(read, people))
        assertEquals("the C-Q5 frame: B and C, no +", listOf("Bela", "Cato"), marks.first.map { it.name }); assertFalse(marks.more)
        val withDina = read.copy(memberUids = read.memberUids + dina.uid)
        val three = RioCircleMarks.of(RioBoundary.shownMembers(withDina, people))
        assertTrue("three shown: +", three.more); assertEquals(listOf("Bela", "Cato"), three.first.map { it.name })
        assertEquals("the + has no number", "+", RioCircleWords.PLUS)
        (1..6).forEach { p ->
            val moved = withDina.copy(place = p)
            assertEquals("the same marks in place $p", three, RioCircleMarks.of(RioBoundary.shownMembers(moved, people)))
        }
    }

    // ------------------------------------------------------------------ T-R9

    @Test fun t_r9_marks_theFirstTwoShownMembersByName_neverMoreThanTwoBeforeThePlus() {
        val shown = listOf(person("Zed"), person("ari"), person("Mo"), person("Bea"))
        val m = RioCircleMarks.of(shown)
        assertEquals(listOf("ari", "Bea"), m.first.map { it.name }); assertTrue(m.more)
        assertEquals(listOf("Mo"), RioCircleMarks.of(listOf(person("Mo"))).first.map { it.name })
        assertTrue(RioCircleMarks.of(emptyList()).first.isEmpty())
    }

    // ------------------------------------------------------------------ T-R10 [design note (a)]

    @Test fun t_r10_spokenLabels_exactlyAsSection6_circlesAToZWhateverTheirPlaces() {
        val names = RioCircleLayout.aToZ(five.map { if (it.name == "Relatives") it.copy(place = 1) else it }).map { it.name }
        assertEquals("RIO Circle picture. Circles A to Z: Colleagues, Family, Friends, My Love, Relatives. Position and arc mean nothing.",
            RioCircleWords.group(names, placedByYou = false))
        assertEquals("RIO Circle picture. Circles A to Z: Colleagues, Family, Friends, My Love, Relatives. Placed where you put them. Position and arc mean nothing.",
            RioCircleWords.group(names, placedByYou = true))
        assertEquals("My Love. Shows Ivo. Opens its people, A to Z.", RioCircleWords.mark("My Love", listOf("Ivo"), more = false))
        assertEquals("Relatives. Shows Cato and Gale. Opens its people, A to Z.", RioCircleWords.mark("Relatives", listOf("Cato", "Gale"), more = false))
        assertEquals("Family. Shows Bela and Cato, and more people. Opens its people, A to Z.", RioCircleWords.mark("Family", listOf("Bela", "Cato"), more = true))
        assertEquals("nobody shown: W-C10", "Aunts. Opens its people, A to Z.", RioCircleWords.mark("Aunts", emptyList(), more = false))
        assertTrue("', and more people' exactly where the + is drawn",
            RioCircleWords.mark("Family", listOf("Bela", "Cato"), more = true).contains(RioCircleWords.AND_MORE_PEOPLE) &&
                !RioCircleWords.mark("Family", listOf("Bela", "Cato"), more = false).contains(RioCircleWords.AND_MORE_PEOPLE))
        assertEquals("Family, Bela, Cato. Opens its people, A to Z.", RioCircleWords.listRow("Family", listOf("Bela", "Cato")))
        assertEquals("Family, Bela, Cato. Opens its people, A to Z.", RioCircleWords.searchRow("Family", listOf("Bela", "Cato")))
        assertEquals("Aunts. Opens its people, A to Z.", RioCircleWords.listRow("Aunts", emptyList()))
        assertEquals("Your circles. Opens your circles, A to Z.", RioCircleWords.YOUR_CIRCLES_SPOKEN)
    }

    // ------------------------------------------------------------------ T-R11 [A section 13 q3]

    @Test fun t_r11_searchCircles_byTheCircleNameOnly_wordStart_AToZ() {
        val circles = listOf(circle("Book club", null, "p-Fern"), circle("Family", null, "p-Fern"), circle("Old friends"), circle("friends"))
        assertEquals(listOf("friends", "Old friends"), searchCircles(circles, "fri").map { it.name })
        assertEquals("from the start of a word", listOf("Book club"), searchCircles(circles, "clu").map { it.name })
        assertTrue("not from inside a word", searchCircles(circles, "lub").isEmpty())
        assertTrue("never by a member's name", searchCircles(circles, "Fern").isEmpty())
        assertTrue("a blank query matches nothing", searchCircles(circles, "  ").isEmpty())
    }

    // ------------------------------------------------------------------ T-R12 [A (13)]

    @Test fun t_r12_theBoundary_dropsSealedMembers_keepsEveryCircle_shownMembersDropsHidden() {
        val a = person("Amma"); val g = person("Gale", hidden = true)
        val circles = listOf(circle("Family", 2, a.uid, g.uid, "p-sealed"), circle("Only sealed", null, "p-sealed"), circle("Only hidden", null, g.uid))
        val read = RioBoundary.forActivePeople(setOf(a.uid, g.uid), emptyMap(), emptyList(), emptyList(), emptyList(), circles).circles
        assertEquals("every circle is kept, with its name and place", circles.map { it.uid to it.name }, read.map { it.uid to it.name })
        assertEquals(2, read.first().place)
        assertEquals("the sealed member is dropped", setOf(a.uid, g.uid), read.first().memberUids)
        assertTrue(read[1].memberUids.isEmpty())
        val people = listOf(a, g)
        assertEquals("shown drops the hidden member", listOf("Amma"), RioBoundary.shownMembers(read.first(), people).map { it.name })
        assertTrue("a circle of only sealed or hidden members shows nobody", RioBoundary.shownMembers(read[1], people).isEmpty() && RioBoundary.shownMembers(read[2], people).isEmpty())
        assertTrue("the default keeps today's callers", RioBoundary.forActivePeople(emptySet(), emptyMap(), emptyList(), emptyList(), emptyList()).circles.isEmpty())
    }
}
