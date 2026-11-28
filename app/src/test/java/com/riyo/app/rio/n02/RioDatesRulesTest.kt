package com.riyo.app.rio.n02

import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.LifeMoments
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.MomentView
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.PersonPrivacy
import com.riyo.app.ui.people.DatesFilter
import com.riyo.app.ui.people.RioBoundary
import com.riyo.app.ui.people.RioDates
import com.riyo.app.ui.people.RioDatesWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** The sample of mockups_rio_n01_n03_r2_1127 (N02-1 to N02-4): today is Wednesday 25 November 2026. Made-up names and dates. */
internal object N02Sample {
    val today: LocalDate = LocalDate.of(2026, 11, 25)
    private var next = 0L
    private fun p(name: String, hidden: Boolean = false) = Person(id = ++next, name = name, uid = "u-$name", hidden = hidden)
    val arin = p("Arin"); val bela = p("Bela"); val cato = p("Cato"); val devi = p("Devi"); val elio = p("Elio"); val fern = p("Fern")
    val gale = p("Gale"); val hira = p("Hira"); val juno = p("Juno"); val pim = p("Pim", hidden = true)
    // Devi is Discreet on Home: inside Rio a person who is not hidden is always named (N-1).
    val people = listOf(arin, bela, cato, devi.copy(privacy = PersonPrivacy.DISCREET), elio, fern, gale, hira, juno, pim)
    private var mid = 100L
    private fun m(who: Person?, kind: MomentKind, month: Int, day: Int, year: Int? = null, recurring: Boolean = true, title: String? = null) =
        LifeMoment(id = ++mid, personId = who?.id, kind = kind, title = title, month = month, day = day, year = year, recurring = recurring)
    val moments = listOf(
        m(bela, MomentKind.BIRTHDAY, 11, 26, year = 1990),          // a saved birthday year is never shown
        m(cato, MomentKind.BIRTHDAY, 11, 30),
        m(devi, MomentKind.ANNIVERSARY, 12, 3, year = 2019),
        m(juno, MomentKind.HOUSEWARMING, 12, 5, year = 2026, recurring = false),
        m(elio, MomentKind.BIRTHDAY, 12, 14),
        m(pim, MomentKind.BIRTHDAY, 12, 19),                        // hidden: left out, nothing said
        m(fern, MomentKind.BIRTHDAY, 1, 2),
        m(gale, MomentKind.BIRTHDAY, 2, 9),
        m(fern, MomentKind.ANNIVERSARY, 2, 20),                     // an anniversary saved with no year
        m(hira, MomentKind.BIRTHDAY, 3, 21),
        m(arin, MomentKind.WORK_ANNIVERSARY, 4, 8, year = 2021),
        m(null, MomentKind.ANNIVERSARY, 6, 14, year = 2014, title = "Our anniversary"),
    )

    /** Exactly what the Rio tab reads (PeopleViewModel, RioDatesViewModel). */
    fun upcoming(people: List<Person> = this.people, moments: List<LifeMoment> = this.moments, today: LocalDate = this.today): List<MomentView> =
        LifeMoments.upcoming(people, RioBoundary.rioTabMoments(people, moments), today)
}

class RioDatesRulesTest {
    private val all get() = RioDates.months(N02Sample.upcoming(), DatesFilter.ALL)

    @Test fun theFullList_isGroupedByMonth_soonestFirst_asDrawnOnN02_1() {
        assertEquals(listOf("November", "December", "January", "February", "March", "April", "June"), all.map { it.name })
        assertEquals(listOf("Bela", "Cato", "Devi", "Juno", "Elio", "Fern", "Gale", "Fern", "Hira", "Arin", "Our anniversary"), all.flatMap { it.rows }.map { it.name })
        val rows = all.flatMap { it.rows }
        assertEquals(listOf("26", "30", "3", "5", "14", "2", "9", "20", "21", "8", "14"), rows.map { it.tileDay })
        assertEquals(listOf("Nov", "Nov", "Dec", "Dec", "Dec", "Jan", "Feb", "Feb", "Mar", "Apr", "Jun"), rows.map { it.tileMonth })
    }

    @Test fun eachRow_kindAndDateLine_asShipped_andTheRowEndingOnEveryRow_D13a() {
        val rows = all.flatMap { it.rows }
        assertEquals(listOf(
            "Birthday · 26 November · every year", "Birthday · 30 November · every year", "Anniversary · 3 December 2019 · every year",
            "Housewarming · 5 December 2026", "Birthday · 14 December · every year", "Birthday · 2 January · every year",
            "Birthday · 9 February · every year", "Anniversary · 20 February · every year", "Birthday · 21 March · every year",
            "Work anniversary · 8 April 2021 · every year", "Anniversary · 14 June 2014 · every year",
        ), rows.map { "${it.kindLabel} · ${it.dateLine}" })
        assertEquals(listOf("Tomorrow", "In 5 days", "Thu, 3 Dec", "Sat, 5 Dec", "Mon, 14 Dec", "Sat, 2 Jan", "Tue, 9 Feb", "Sat, 20 Feb",
            "Sun, 21 Mar", "Thu, 8 Apr", "Mon, 14 Jun"), rows.map { it.ending })
        // The ending is the shipped one, on every row.
        N02Sample.upcoming().forEach { v -> assertEquals(LifeMoments.whenText(v.daysUntil, v.date), RioDates.row(v).ending) }
    }

    @Test fun aBirthdayNeverShowsAYear_anAnniversaryShowsItsSavedYearAsADate_neverAsYears_TW6() {
        val rows = all.flatMap { it.rows }
        val bela = rows.first { it.name == "Bela" }
        assertFalse("Bela's saved year is never shown", (bela.dateLine + bela.spoken + bela.ending).contains("1990"))
        val devi = rows.first { it.name == "Devi" }
        assertTrue(devi.dateLine.contains("3 December 2019"))
        val fernAnniversary = rows.first { it.name == "Fern" && it.kind == MomentKind.ANNIVERSARY }
        assertEquals("no saved year, none shown", "20 February · every year", fernAnniversary.dateLine)
        rows.forEach { r ->
            val shown = listOf(r.name, r.kindLabel, r.dateLine, r.ending, r.tileDay, r.tileMonth, r.spoken).joinToString(" | ")
            // "every year" is the shipped date line; a number of years never is.
            listOf(Regex("\\byears\\b"), Regex("\\d+\\s*years?\\b"), Regex("\\bsince\\b"), Regex("\\bturns\\b"), Regex("\\bold\\b"), Regex("\\bago\\b")).forEach { bad ->
                assertFalse("'$shown' has '${bad.pattern}'", bad.containsMatchIn(shown))
            }
            // No worked-out number: the only numbers are the day, a saved year and "In N days" (2 to 6).
            Regex("\\d+").findAll(shown).map { it.value.toInt() }.forEach { n -> assertTrue("$n in '$shown'", n in 1..31 || n in 1900..2100) }
        }
    }

    @Test fun spokenLabels_exactlyAsACCESSIBILITY_R2() {
        val rows = all.flatMap { it.rows }.associateBy { "${it.name}/${it.kind}" }
        // A-009 examples, word for word.
        assertEquals("Arin. Work anniversary, 8 April 2021, every year. Thursday 8 April. Opens Arin's page.", rows.getValue("Arin/WORK_ANNIVERSARY").spoken)
        assertEquals("Bela. Birthday, 26 November, every year. Tomorrow. Opens Bela's page.", rows.getValue("Bela/BIRTHDAY").spoken)
        assertEquals("Cato. Birthday, 30 November, every year. In 5 days. Opens Cato's page.", rows.getValue("Cato/BIRTHDAY").spoken)
        // N02-2's drawn labels.
        assertEquals("Devi. Anniversary, 3 December 2019, every year. Thursday 3 December. Opens Devi's page.", rows.getValue("Devi/ANNIVERSARY").spoken)
        assertEquals("Fern. Anniversary, 20 February, every year. Saturday 20 February. Opens Fern's page.", rows.getValue("Fern/ANNIVERSARY").spoken)
        // A-010: a day linked to no one; no "Opens".
        assertEquals("Our anniversary. Anniversary, 14 June 2014, every year. Monday 14 June.", rows.getValue("Our anniversary/ANNIVERSARY").spoken)
        assertNull("a day linked to no one opens nothing", rows.getValue("Our anniversary/ANNIVERSARY").personId)
        assertEquals(N02Sample.arin.id, rows.getValue("Arin/WORK_ANNIVERSARY").personId)
        // A-011 to A-017.
        assertEquals("All, filter, selected", RioDates.chipSpoken(DatesFilter.ALL, true))
        assertEquals("All, filter", RioDates.chipSpoken(DatesFilter.ALL, false))
        assertEquals("Birthdays, filter", RioDates.chipSpoken(DatesFilter.BIRTHDAYS, false))
        assertEquals("Anniversaries, filter", RioDates.chipSpoken(DatesFilter.ANNIVERSARIES, false))
        assertEquals("Anniversaries, filter, selected", RioDates.chipSpoken(DatesFilter.ANNIVERSARIES, true))
        assertEquals("Other, filter", RioDates.chipSpoken(DatesFilter.OTHER, false))
        assertEquals("Show", RioDatesWords.CHIPS_SPOKEN)
        assertEquals("See all birthdays and dates", RioDatesWords.SEE_ALL_SPOKEN)
    }

    @Test fun fourChips_workAnniversaryUnderAnniversaries_otherTakesEveryOtherKind_D06a() {
        assertEquals(listOf("All", "Birthdays", "Anniversaries", "Other"), DatesFilter.entries.map { it.word })
        fun names(f: DatesFilter) = RioDates.months(N02Sample.upcoming(), f).flatMap { it.rows }.map { it.name }
        assertEquals(listOf("Bela", "Cato", "Elio", "Fern", "Gale", "Hira"), names(DatesFilter.BIRTHDAYS))
        assertEquals("N02-2, in its order", listOf("Devi", "Fern", "Arin", "Our anniversary"), names(DatesFilter.ANNIVERSARIES))
        assertEquals(listOf("Juno"), names(DatesFilter.OTHER))
        assertEquals(listOf("December", "February", "April", "June"), RioDates.months(N02Sample.upcoming(), DatesFilter.ANNIVERSARIES).map { it.name })
        // Every kind is under exactly one chip besides All.
        MomentKind.entries.forEach { k ->
            assertTrue(DatesFilter.ALL.shows(k))
            assertEquals("$k", 1, listOf(DatesFilter.BIRTHDAYS, DatesFilter.ANNIVERSARIES, DatesFilter.OTHER).filter { it.shows(k) }.size)
        }
        assertTrue(DatesFilter.ANNIVERSARIES.shows(MomentKind.WORK_ANNIVERSARY))
        listOf(MomentKind.GRADUATION, MomentKind.HOUSEWARMING, MomentKind.MILESTONE, MomentKind.REMEMBRANCE, MomentKind.OCCASION, MomentKind.CUSTOM)
            .forEach { assertTrue("$it is Other", DatesFilter.OTHER.shows(it)) }
    }

    @Test fun hiddenPeoplesDaysAreLeftOut_andNothingStandsInForThem_D07a() {
        val rows = all.flatMap { it.rows }
        assertFalse(rows.any { it.name == "Pim" || it.personId == N02Sample.pim.id })
        assertFalse(rows.any { it.spoken.contains("Pim") })
        assertEquals("no gap: December is Devi, Juno, Elio only", listOf("Devi", "Juno", "Elio"), all.first { it.name == "December" }.rows.map { it.name })
        // The page's own guard: even handed a hidden person's day directly, it leaves it out.
        val direct = LifeMoments.upcoming(N02Sample.people, N02Sample.moments, N02Sample.today)
        assertTrue("sanity: the unfiltered read has Pim", direct.any { it.person?.id == N02Sample.pim.id })
        assertFalse(RioDates.months(direct, DatesFilter.ALL).flatMap { it.rows }.any { it.personId == N02Sample.pim.id || it.name == "Pim" })
        // Shown again: their day comes back.
        val unhidden = N02Sample.people.map { if (it.id == N02Sample.pim.id) it.copy(hidden = false) else it }
        assertTrue(RioDates.months(N02Sample.upcoming(people = unhidden), DatesFilter.ALL).flatMap { it.rows }.any { it.name == "Pim" })
        // Only hidden people's days saved: the same empty list (and so the same empty state), nothing said.
        val onlyHidden = N02Sample.moments.filter { it.personId == N02Sample.pim.id }
        assertTrue(RioDates.months(N02Sample.upcoming(moments = onlyHidden), DatesFilter.ALL).isEmpty())
    }

    @Test fun aDiscreetPersonIsNamedInsideRio() {
        assertTrue(all.flatMap { it.rows }.any { it.name == "Devi" && it.personId == N02Sample.devi.id })
    }

    @Test fun aMonthThatComesRoundAgain_isItsOwnHeading_atTheEnd() {
        val m = LifeMoment(id = 900, personId = N02Sample.bela.id, kind = MomentKind.ANNIVERSARY, month = 11, day = 20)
        val months = RioDates.months(N02Sample.upcoming(moments = N02Sample.moments + m), DatesFilter.ALL)
        assertEquals("November", months.first().name); assertEquals("November", months.last().name)
        assertEquals("2026-11", months.first().key); assertEquals("2027-11", months.last().key)
        assertEquals(months.size, months.map { it.key }.toSet().size)
    }

    @Test fun emptyWords_andWhereAddADayShows_N02_4() {
        assertEquals("No days yet", RioDates.emptyTitle(DatesFilter.ALL))
        assertEquals("Days you tell Riyo show here, soonest first.", RioDates.emptyBody(DatesFilter.ALL))
        assertEquals("No birthdays yet", RioDates.emptyTitle(DatesFilter.BIRTHDAYS))
        assertEquals("No anniversaries yet", RioDates.emptyTitle(DatesFilter.ANNIVERSARIES))
        assertEquals("No other days yet", RioDates.emptyTitle(DatesFilter.OTHER))
        listOf(DatesFilter.BIRTHDAYS, DatesFilter.ANNIVERSARIES, DatesFilter.OTHER).forEach {
            assertEquals("Add one with Add a day, or from someone's page.", RioDates.emptyBody(it))
        }
        assertTrue(RioDates.showsAddADay(DatesFilter.ALL, empty = false))
        assertTrue(RioDates.showsAddADay(DatesFilter.ALL, empty = true))
        DatesFilter.entries.forEach { assertTrue(RioDates.showsAddADay(it, empty = true)) }
        listOf(DatesFilter.BIRTHDAYS, DatesFilter.ANNIVERSARIES, DatesFilter.OTHER).forEach { assertFalse("as N02-2 draws it", RioDates.showsAddADay(it, empty = false)) }
    }

    @Test fun theApprovedWords_wordForWord() {
        assertEquals("Birthdays and dates", RioDatesWords.TITLE)
        assertEquals("Days you remember, soonest first. A birthday shows its day and month only.", RioDatesWords.LINE)
        assertEquals("Add a day", RioDatesWords.ADD_A_DAY)
        assertEquals("See all", RioDatesWords.SEE_ALL)
    }

    @Test fun deterministic_andTheSameReadGivesTheSameList() {
        assertEquals(all, RioDates.months(N02Sample.upcoming(), DatesFilter.ALL))
        assertEquals(RioDates.months(N02Sample.upcoming(), DatesFilter.ALL),
            RioDates.months(N02Sample.upcoming().reversed(), DatesFilter.ALL))
        assertTrue(RioDates.months(emptyList(), DatesFilter.ALL).isEmpty())
    }

    @Test fun aOneOffDayThatHasPassed_isNotListed() {
        val gone = LifeMoment(id = 901, personId = N02Sample.juno.id, kind = MomentKind.HOUSEWARMING, month = 11, day = 1, year = 2026, recurring = false)
        assertFalse(RioDates.months(N02Sample.upcoming(moments = listOf(gone)), DatesFilter.ALL).flatMap { it.rows }.any())
    }
}
