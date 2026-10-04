package com.riyo.app.domain.people

import com.riyo.app.domain.engine.SourceDay
import com.riyo.app.domain.life.HealthLanguagePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Life 4A: people, moments, discovery and what surfaces. Synthetic names and dates only. */
class PeopleDomainTest {
    private val today = LocalDate.of(2026, 10, 1)
    private val zone = ZoneId.of("Asia/Kolkata")
    private val mom = Person(id = 1, name = "Mom", relationship = Relationship.FAMILY, contactKey = "lk1")
    private fun bday(day: LocalDate, id: Long = 10, personId: Long? = 1, year: Int? = null) =
        LifeMoment(id = id, personId = personId, kind = MomentKind.BIRTHDAY, month = day.monthValue, day = day.dayOfMonth, year = year)
    private fun at(date: LocalDate, h: Int, m: Int = 0) = date.atTime(h, m).atZone(zone).toInstant().toEpochMilli()

    // ---------------------------------------------------------------- calendar

    @Test fun nextOccurrenceIsTodayThenNextYear() {
        assertEquals(today, MomentCalendar.next(bday(today), today))
        assertEquals(LocalDate.of(2027, 9, 30), MomentCalendar.next(bday(today.minusDays(1)), today))
        assertEquals(1L, MomentCalendar.daysUntil(bday(today.plusDays(1)), today))
    }

    @Test fun leapDayFallsOnTheTwentyEighthInOtherYears() {
        val leap = LifeMoment(kind = MomentKind.BIRTHDAY, month = 2, day = 29)
        assertEquals(LocalDate.of(2027, 2, 28), MomentCalendar.next(leap, today))
        assertEquals(LocalDate.of(2028, 2, 29), MomentCalendar.next(leap, LocalDate.of(2028, 1, 1)))
    }

    @Test fun oneOffsPassAndDoNotRecur() {
        val trip = LifeMoment(kind = MomentKind.CUSTOM, title = "Trip", month = 9, day = 20, year = 2026, recurring = false)
        assertNull(MomentCalendar.next(trip, today))
        assertEquals(LocalDate.of(2026, 10, 20), MomentCalendar.next(trip.copy(month = 10, day = 20), today))
    }

    @Test fun yearsOnlyWhenTheYearIsKnown() {
        val ann = LifeMoment(kind = MomentKind.ANNIVERSARY, month = 10, day = 1, year = 2014)
        assertEquals(12, MomentCalendar.yearsOn(ann, today))
        assertNull(MomentCalendar.yearsOn(ann.copy(year = null), today))
        assertEquals(36, MomentCalendar.ageOn(bday(today, year = 1990), today))
        assertNull(MomentCalendar.ageOn(bday(today), today))
    }

    @Test fun theUsersOwnCalendarDayDecidesToday() {
        // 23:30 in Kolkata is still 1 Oct; what surfaces follows the local date passed in.
        val view = LifeMoments.forHome(listOf(mom), listOf(bday(today)), today, at(today, 23, 30))
        assertEquals("Today", view?.whenText)
        val nextDay = LifeMoments.forHome(listOf(mom), listOf(bday(today)), today.plusDays(1), at(today.plusDays(1), 0, 5))
        assertNull(nextDay)
    }

    // ---------------------------------------------------------------- parser

    private fun p(s: String) = MomentParser.parse(s, today)

    @Test fun understandsEverydayWords() {
        assertEquals(MomentParser.Parsed("Mom", MomentKind.BIRTHDAY, 11, 14, null, true, null), p("Mom's birthday is November 14"))
        assertEquals(MomentParser.Parsed("Dad", MomentKind.BIRTHDAY, 3, 3, null, true, null), p("Dad ka birthday 3 March"))
        assertEquals(MomentParser.Parsed("Priya", MomentKind.BIRTHDAY, 2, 2, null, true, null), p("birthday of Priya on 2nd Feb"))
        assertEquals(MomentParser.Parsed("Rahul", MomentKind.BIRTHDAY, 11, 14, 1990, true, null), p("Rahul bday 14/11/1990"))
        assertEquals(MomentParser.Parsed(null, MomentKind.ANNIVERSARY, 6, 12, 2014, true, "Our anniversary"), p("our anniversary is 12 June 2014"))
        assertEquals(MomentParser.Parsed("Mom and Dad", MomentKind.ANNIVERSARY, 5, 3, 1990, true, null), p("Mom and Dad's anniversary 3 May 1990"))
        assertEquals(MomentKind.WORK_ANNIVERSARY, (p("Anil's work anniversary is 2014-06-12") as MomentParser.Parsed).kind)
        assertEquals(MomentKind.REMEMBRANCE, (p("Nani's barsi 5 Jan") as MomentParser.Parsed).kind)
    }

    @Test fun asksForADateWhenThereIsNone() {
        assertEquals(MomentParser.NeedsDate("Dad", MomentKind.BIRTHDAY), p("Remind me about Dad's birthday every year"))
        assertEquals(MomentParser.NotUnderstood, p("hello there"))
        assertEquals(MomentParser.NotUnderstood, p("Mom's birthday 31 February"))
        assertEquals(MomentParser.NotUnderstood, p(""))
    }

    @Test fun ownMomentsWithoutAYearAreOneOffsOnTheirNextDate() {
        val trip = p("Trip to Goa 12 Dec") as MomentParser.Parsed
        assertEquals(MomentKind.CUSTOM, trip.kind); assertEquals("Trip to Goa", trip.title)
        assertFalse(trip.recurring); assertEquals(2026, trip.year)
    }

    @Test fun kinshipOnlyPreselectsNeverDecides() {
        assertEquals(Relationship.FAMILY, MomentParser.suggestRelationship("Mom"))
        assertEquals(Relationship.PARTNER, MomentParser.suggestRelationship("My wife"))
        assertNull(MomentParser.suggestRelationship("Rahul"))
    }

    // ---------------------------------------------------------------- discovery

    @Test fun contactDatesWithAndWithoutYear() {
        assertEquals(Triple(11, 14, null), LifeMoments.parseContactDate("--11-14"))
        assertEquals(Triple(11, 14, 1990), LifeMoments.parseContactDate("1990-11-14"))
        assertEquals(Triple(11, 14, null), LifeMoments.parseContactDate("1604-11-14"))   // "no year" marker on some phones
        assertNull(LifeMoments.parseContactDate("garbage"))
    }

    @Test fun candidatesMergeDuplicatesAndSkipKnownOrDeclined() {
        val events = listOf(
            ContactEvent("lk1", "Mom", MomentKind.BIRTHDAY, 11, 14, null),
            ContactEvent("lk2", "Rahul", MomentKind.BIRTHDAY, 3, 3, 1990),
            ContactEvent("lk3", "Rahul", MomentKind.BIRTHDAY, 3, 3, 1990),        // duplicate contact
            ContactEvent("lk4", "Asha", MomentKind.ANNIVERSARY, 2, 30, null),     // impossible date
            ContactEvent("lk5", "Sam", MomentKind.BIRTHDAY, 10, 2, null),
        )
        val salt = "s"
        val remembered = listOf(bday(LocalDate.of(2026, 11, 14)))                 // Mom's birthday is already remembered
        val declined = setOf("moment:" + LifeMoments.key(salt, "sam", "BIRTHDAY"))
        val out = LifeMoments.candidates(events, listOf(mom), remembered, declined, salt, today)
        assertEquals(listOf("Rahul"), out.map { it.name })
        // Soonest first, and an existing person is matched rather than duplicated.
        val all = LifeMoments.candidates(events, listOf(mom), emptyList(), emptySet(), salt, today)
        assertEquals(listOf("Sam", "Mom", "Rahul"), all.map { it.name })
        assertEquals(1L, all.first { it.name == "Mom" }.personId)
    }

    @Test fun declineKeysNeverContainTheContact() {
        val k = LifeMoments.key("salt", "rahul", "BIRTHDAY")
        assertFalse(k.contains("rahul", ignoreCase = true)); assertEquals(20, k.length)
        assertFalse(k == LifeMoments.key("other", "rahul", "BIRTHDAY"))
    }

    @Test fun peopleSeenOftenAreProposedButNeverNumbers() {
        fun d(day: Int, label: String, person: Boolean = true) = SourceDay(today.minusDays(day.toLong()).toString(), "s:$label", "com.whatsapp", "WhatsApp", label, person, 2, 1)
        val rows = (0..4).map { d(it, "Rahul") } + (0..5).map { d(it, "+91 98•••••12") } + (0..1).map { d(it, "Asha") } +
            (0..6).map { d(it, "Bank", person = false) } + (0..3).map { d(it, "Mom") }
        val out = LifeMoments.seen(rows, listOf(mom), emptySet(), "s", today)
        assertEquals(listOf("Rahul"), out.map { it.name })
        assertEquals(5, out.single().days)
        assertTrue(LifeMoments.seen(rows, listOf(mom), setOf(out.single().key), "s", today).isEmpty())
    }

    @Test fun heardFromIsACountOfDays() {
        val rows = (0..2).map { SourceDay(today.minusDays(it.toLong()).toString(), "s", "p", "WhatsApp", "Mom", true, 3, 1) }
        assertEquals(3, LifeMoments.heardFrom(mom, rows, today))
        assertNull(LifeMoments.heardFrom(mom.copy(name = "Dad"), rows, today))
    }

    // ---------------------------------------------------------------- what surfaces

    @Test fun homeShowsOneMomentTodayFirst() {
        val friend = Person(id = 2, name = "Rahul", relationship = Relationship.FRIEND)
        val ms = listOf(bday(today.plusDays(2)), bday(today, id = 11, personId = 2), bday(today.plusDays(9), id = 12))
        val v = LifeMoments.forHome(listOf(mom, friend), ms, today, at(today, 10))!!
        assertEquals("Rahul", v.title); assertEquals("SOMEONE IN YOUR WORLD HAS A MOMENT TODAY", v.kicker)
        assertNull(LifeMoments.forHome(listOf(mom), listOf(bday(today.plusDays(9))), today, at(today, 10)))
    }

    @Test fun actedOnOrLaterLeavesHome() {
        val m = bday(today.plusDays(1))
        assertTrue(LifeMoments.forHome(listOf(mom), listOf(m), today, at(today, 10)) != null)
        assertNull(LifeMoments.forHome(listOf(mom), listOf(m.copy(handledFor = today.plusDays(1).toString())), today, at(today, 10)))
        assertNull(LifeMoments.forHome(listOf(mom), listOf(m.copy(snoozedUntil = at(today, 18))), today, at(today, 10)))
        assertTrue(LifeMoments.forHome(listOf(mom), listOf(m.copy(snoozedUntil = at(today, 9))), today, at(today, 10)) != null)
    }

    @Test fun remembranceSurfacesOnlyOnTheDayAndNeverCelebrates() {
        val nani = Person(id = 3, name = "Nani", relationship = Relationship.FAMILY)
        val r = LifeMoment(id = 20, personId = 3, kind = MomentKind.REMEMBRANCE, month = 10, day = 2)
        assertNull(LifeMoments.forHome(listOf(nani), listOf(r), today, at(today, 10)))
        val v = LifeMoments.forHome(listOf(nani), listOf(r.copy(day = 1)), today, at(today, 10))!!
        assertEquals(MomentTone.REMEMBER, v.tone)
        val words = listOf(v.kicker, v.prompt, LifeMoments.alert(v).title, LifeMoments.alert(v).text).joinToString(" ").lowercase()
        listOf("happy", "celebrate", "🎉").forEach { assertFalse(words, words.contains(it)) }
    }

    @Test fun discreetPeopleShowOnlyTheRelationshipAndNoYears() {
        val wife = Person(id = 4, name = "Anita", relationship = Relationship.PARTNER, privacy = PersonPrivacy.DISCREET)
        val ann = LifeMoment(id = 30, personId = 4, kind = MomentKind.ANNIVERSARY, month = 10, day = 2, year = 2014)
        val v = LifeMoments.forHome(listOf(wife), listOf(ann), today, at(today, 10))!!
        assertEquals("Partner", v.title); assertNull(v.years)
        assertFalse(LifeMoments.alert(v).title.contains("Anita"))
        // Opened on purpose (People), the name and the years are there.
        val full = LifeMoments.upcoming(listOf(wife), listOf(ann), today).single()
        assertEquals("Anita", full.title); assertEquals("12 years tomorrow", full.years)
    }

    @Test fun homeNeverCarriesAnAgeOrANote() {
        val p = mom.copy(note = "secret note")
        val v = LifeMoments.forHome(listOf(p), listOf(bday(today, year = 1960)), today, at(today, 10))!!
        val shown = listOf(v.kicker, v.title, v.what, v.whenText, v.prompt, v.years ?: "").joinToString(" ")
        assertFalse(shown.contains("66")); assertFalse(shown.contains("secret"))
    }

    // ---------------------------------------------------------------- alerts

    @Test fun oneAlertOnTheDayBetweenNineAndNine() {
        val ms = listOf(bday(today))
        assertTrue(LifeMoments.alertsDue(listOf(mom), ms, at(today, 8), zone, emptySet()).isEmpty())
        val due = LifeMoments.alertsDue(listOf(mom), ms, at(today, 9, 30), zone, emptySet())
        assertEquals(1, due.size)
        assertTrue(LifeMoments.alertsDue(listOf(mom), ms, at(today, 9, 30), zone, setOf(LifeMoments.alertKey(ms[0], today))).isEmpty())
        assertTrue(LifeMoments.alertsDue(listOf(mom), ms.map { it.copy(remind = false) }, at(today, 9, 30), zone, emptySet()).isEmpty())
        assertTrue(LifeMoments.alertsDue(listOf(mom), ms, at(today, 22), zone, emptySet()).isEmpty())
        assertEquals("A moment worth remembering", LifeMoments.alert(due.single()).publicTitle)
    }

    @Test fun nextAlertIsNineOnTheDay() {
        val ms = listOf(bday(today.plusDays(3)))
        assertEquals(at(today.plusDays(3), 9), LifeMoments.nextAlertAt(listOf(mom), ms, at(today, 12), zone, emptySet()))
        // Today's at 8 AM: 9 AM today. After it was sent: next year's.
        val todays = listOf(bday(today))
        assertEquals(at(today, 9), LifeMoments.nextAlertAt(listOf(mom), todays, at(today, 8), zone, emptySet()))
        assertEquals(at(LocalDate.of(2027, 10, 1), 9), LifeMoments.nextAlertAt(listOf(mom), todays, at(today, 12), zone, setOf(LifeMoments.alertKey(todays[0], today))))
        assertNull(LifeMoments.nextAlertAt(listOf(mom), emptyList(), at(today, 12), zone, emptySet()))
    }

    // ---------------------------------------------------------------- language and diagnostics

    @Test fun everythingPhase4SaysPassesTheLanguagePolicy() {
        val people = listOf(mom, Person(id = 2, name = "Rahul", relationship = Relationship.FRIEND), Person(id = 3, name = "Nani", relationship = Relationship.FAMILY))
        val ms = MomentKind.entries.mapIndexed { i, k -> LifeMoment(id = 100L + i, personId = (i % 4).toLong().takeIf { it in 1..3 }, kind = k, title = "Day", month = 10, day = 1 + (i % 3), year = 2000) }
        LifeMoments.upcoming(people, ms, today).forEach { v ->
            listOf(v.kicker, v.title, v.what, v.whenText, v.prompt, v.years, LifeMoments.alert(v).title, LifeMoments.alert(v).text).filterNotNull()
                .forEach { assertTrue(it, HealthLanguagePolicy.allowed(it)) }
        }
    }

    @Test fun diagnosticsAreCountsOnly() {
        val lines = LifeMoments.diagnostics(listOf(mom.copy(name = "Zubin", note = "private")), listOf(bday(today, year = 1960)))
        val text = lines.joinToString { "${it.first} ${it.second}" }
        listOf("Zubin", "private", "lk1", "1960", "Oct").forEach { assertFalse(text, text.contains(it)) }
        assertEquals(1, lines.first { it.first == "People" }.second)
    }
}
