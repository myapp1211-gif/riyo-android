package com.riyo.app.domain

import com.riyo.app.domain.engine.GlanceHealth
import com.riyo.app.domain.engine.GlanceSummary
import com.riyo.app.domain.profile.BirthdayReminders
import com.riyo.app.domain.profile.BirthdayReminders.Kind
import com.riyo.app.domain.profile.ProfileField
import com.riyo.app.domain.profile.ProfileRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Contract v1.9 (docs/PROFILE_SPEC.md): validation, the two birthday reminders, the summary count. */
class ProfileRulesTest {
    private val today = LocalDate.of(2026, 10, 6)
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(d: LocalDate, h: Int, m: Int = 0) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()

    @Test fun nothingIsRequired_andOnlyTypedValuesAreValidated() {
        assertTrue(ProfileRules.problems("Riyaz", LocalDate.of(1990, 3, 12), today).isEmpty())
        assertTrue("empty everything is valid", ProfileRules.problems("  ", null, today).isEmpty())
        assertTrue("name only", ProfileRules.problems("Riyaz", null, today).isEmpty())
        assertTrue("date only", ProfileRules.problems("", LocalDate.of(1990, 3, 12), today).isEmpty())
        assertTrue("future", ProfileField.BIRTH in ProfileRules.problems("R", today.plusDays(1), today))
        assertTrue("today", ProfileField.BIRTH in ProfileRules.problems("R", today, today))
        assertTrue("no minimum age (D-3): a child's date is accepted", ProfileRules.problems("R", today.minusYears(5), today).isEmpty())
        assertTrue("too old", ProfileField.BIRTH in ProfileRules.problems("R", today.minusYears(130), today))
        assertTrue("name too long", ProfileField.NAME in ProfileRules.problems("x".repeat(61), LocalDate.of(1990, 1, 1), today))
        assertEquals("Riyaz", ProfileRules.clean("  Riyaz ", LocalDate.of(1990, 1, 1)).name)
        assertEquals("there is no email field", setOf("NAME", "BIRTH"), ProfileField.values().map { it.name }.toSet())
    }

    @Test fun twoReminders_9pmTheNightBefore_and9amOnTheDay() {
        val birth = LocalDate.of(1990, 10, 12)
        val now = at(today, 12)
        val eve = BirthdayReminders.next(birth, now, zone, emptySet())!!
        assertEquals(Kind.EVE, eve.kind); assertEquals(at(LocalDate.of(2026, 10, 11), 21), eve.at)
        val day = BirthdayReminders.next(birth, eve.at + 1, zone, setOf(eve.key))!!
        assertEquals(Kind.DAY, day.kind); assertEquals(at(LocalDate.of(2026, 10, 12), 9), day.at)
        // After this year's birthday: next year's night before.
        val nextYear = BirthdayReminders.next(birth, day.at + 1, zone, setOf(eve.key, day.key))!!
        assertEquals(at(LocalDate.of(2027, 10, 11), 21), nextYear.at)
    }

    @Test fun due_onlyOnce_andNotWhenFarTooLate() {
        val birth = LocalDate.of(1990, 10, 12)
        val eveAt = at(LocalDate.of(2026, 10, 11), 21)
        assertTrue(BirthdayReminders.due(birth, eveAt - 60_000, zone, emptySet()).isEmpty())
        val due = BirthdayReminders.due(birth, eveAt + 60_000, zone, emptySet())
        assertEquals(listOf(Kind.EVE), due.map { it.kind })
        assertTrue("shown once", BirthdayReminders.due(birth, eveAt + 120_000, zone, due.map { it.key }.toSet()).isEmpty())
        assertTrue("7 h late: skipped", BirthdayReminders.due(birth, eveAt + 7 * 3_600_000L, zone, emptySet()).none { it.kind == Kind.EVE })
    }

    @Test fun leapDayBirthday_isMarkedOn28FebInOtherYears() {
        val birth = LocalDate.of(2000, 2, 29)
        assertEquals(LocalDate.of(2027, 2, 28), BirthdayReminders.birthdayIn(2027, birth))
        assertEquals(LocalDate.of(2028, 2, 29), BirthdayReminders.birthdayIn(2028, birth))
        val r = BirthdayReminders.next(birth, at(LocalDate.of(2027, 2, 1), 12), zone, emptySet())!!
        assertEquals(at(LocalDate.of(2027, 2, 27), 21), r.at)
    }

    @Test fun words_lockScreenHasNoName_andNoAgeAnywhere() {
        val eve = BirthdayReminders.words(Kind.EVE, "Riyaz")
        val day = BirthdayReminders.words(Kind.DAY, "Riyaz")
        assertEquals("Your birthday is tomorrow.", eve.title)
        assertEquals("Happy birthday, Riyaz.", day.title)
        listOf(eve.publicTitle, day.publicTitle).forEach { assertFalse(it, it.contains("Riyaz")) }
        listOf(eve.title, day.title, eve.publicTitle, day.publicTitle).forEach { assertFalse(it, Regex("\\d").containsMatchIn(it) || it.contains("age", ignoreCase = true)) }
    }

    @Test fun summary_birthdaysTomorrowAsACountOnly() {
        val others = listOf(10 to 7, 10 to 7, 12 to 25)
        assertEquals(2, BirthdayReminders.countTomorrow(null, others, today))
        assertEquals(3, BirthdayReminders.countTomorrow(LocalDate.of(1990, 10, 7), others, today))
        assertNull(BirthdayReminders.countLine(0))
        assertEquals("1 birthday tomorrow", BirthdayReminders.countLine(1))
        val s = GlanceSummary(0, 0, 0, 0, 0, GlanceHealth.UNKNOWN, birthdaysTomorrow = 2)
        assertTrue(s.line, s.line.contains("2 birthdays tomorrow"))
        assertTrue("a birthday tomorrow is worth the summary", s.worthSaying)
        assertFalse(GlanceSummary(0, 0, 0, 0, 0).worthSaying)
    }
}
