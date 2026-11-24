package com.riyo.app.appfix

import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.LifeMoments
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.Person
import com.riyo.app.ui.people.RioBoundary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * App fixes 25 Nov, item 4 (FD-1 c, CC-3, OD-06 a): hidden people's remembered days are left out of the Rio tab at its one
 * read point; their days stay on Home (kind of day only) and in the day-of alert. Synthetic names and dates only.
 */
class AppFixItem4HiddenDaysTest {
    private val today = LocalDate.of(2026, 10, 1)
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(h: Int) = today.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
    private val seen = Person(id = 1, name = "Amma", uid = "a")
    private val hid = Person(id = 2, name = "Quietone", uid = "q", hidden = true)
    private val seenDay = LifeMoment(id = 10, personId = 1, kind = MomentKind.BIRTHDAY, month = 10, day = 5)
    private val hidDay = LifeMoment(id = 11, personId = 2, kind = MomentKind.BIRTHDAY, month = 10, day = 1)
    private val ownDay = LifeMoment(id = 12, kind = MomentKind.CUSTOM, title = "Our day", month = 10, day = 9)

    @Test fun rioTabMoments_leavesOutHiddenPeoplesDays_keepsUnlinkedAndVisible() {
        val kept = RioBoundary.rioTabMoments(listOf(seen, hid), listOf(seenDay, hidDay, ownDay))
        assertEquals(listOf(10L, 12L), kept.map { it.id })
        val upcoming = LifeMoments.upcoming(listOf(seen, hid), kept, today)
        assertFalse(upcoming.any { it.title.contains("Quietone") || it.moment.personId == 2L })
        assertTrue(upcoming.any { it.title == "Amma" })
        // Unhidden again: their days come back.
        assertEquals(3, RioBoundary.rioTabMoments(listOf(seen, hid.copy(hidden = false)), listOf(seenDay, hidDay, ownDay)).size)
    }

    @Test fun hiddenPeoplesDaysStayOnHomeAndInTheAlert() {
        val home = LifeMoments.forHome(listOf(seen, hid), listOf(hidDay), today, at(10))!!
        assertEquals(11L, home.moment.id); assertEquals("A birthday today", home.title)
        val alert = LifeMoments.alertsDue(listOf(seen, hid), listOf(hidDay), at(10), zone, emptySet()).single()
        assertEquals(11L, alert.moment.id)
        assertFalse(LifeMoments.alert(alert).title.contains("Quietone"))
    }
}
