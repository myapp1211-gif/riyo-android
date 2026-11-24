package com.riyo.app.appfix

import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.MomentCandidate
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.ui.people.dateText
import com.riyo.app.ui.people.foundDateText
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * App fixes 25 Nov, item 2 (R-10 a, OD-08 a, Q-2a a, Q-2b a; wording P-2 approved by name): birthdays show day and month
 * only; the year stays stored. Anniversaries and other days keep their year. Synthetic dates only.
 */
class AppFixItem2BirthdayYearTest {
    @Test fun dateTextShowsNoYearForBirthdays() {
        val bday = LifeMoment(kind = MomentKind.BIRTHDAY, month = 11, day = 14, year = 1990)
        assertEquals("14 November · every year", dateText(bday))
        assertEquals("the year stays stored", 1990, bday.year)
        assertEquals("14 November · every year", dateText(bday.copy(year = null)))
        assertEquals("anniversaries keep their year (Q-2b a)", "12 June 2014 · every year",
            dateText(LifeMoment(kind = MomentKind.ANNIVERSARY, month = 6, day = 12, year = 2014)))
        assertEquals("a one-off day keeps its year", "20 December 2026",
            dateText(LifeMoment(kind = MomentKind.CUSTOM, title = "Trip", month = 12, day = 20, year = 2026, recurring = false)))
        assertEquals("29 February birthday", "29 February · every year", dateText(bday.copy(month = 2, day = 29, year = 1991)))
    }

    @Test fun foundCardShowsNoYearForBirthdays() {
        val cand = MomentCandidate(key = "k", name = "Mom", kind = MomentKind.BIRTHDAY, month = 11, day = 14, year = 1990, personId = null)
        assertEquals("14 November · from your Contacts", foundDateText(cand))
        assertEquals("14 November · from your Contacts", foundDateText(cand.copy(year = null)))
        assertEquals("12 June 2014 · from your Contacts", foundDateText(cand.copy(kind = MomentKind.ANNIVERSARY, month = 6, day = 12, year = 2014)))
    }
}
