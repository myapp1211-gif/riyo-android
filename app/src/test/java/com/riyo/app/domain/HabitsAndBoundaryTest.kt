package com.riyo.app.domain

import com.riyo.app.domain.behaviour.HabitKind
import com.riyo.app.domain.behaviour.Habits
import com.riyo.app.domain.behaviour.LearningBoundary
import com.riyo.app.domain.behaviour.UsageSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

/** docs/RIYO_BEHAVIOUR_LEARNING_TEST_PLAN.md: habits (H*) and the privacy boundary (B*). Synthetic data only. */
class HabitsAndBoundaryTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 10, 2)                      // a Friday
    private fun at(day: LocalDate, hour: Int, minute: Int = 0) = day.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
    private fun use(pkg: String, day: LocalDate, hour: Int, minutes: Int = 20, minute: Int = 0) =
        UsageSession(pkg, at(day, hour, minute), at(day, hour, minute) + minutes * 60_000L)
    private val days = (1..14).map { today.minusDays(it.toLong()) }
    private fun background() = days.map { use("com.android.chrome", it, 9) }   // two weeks measured

    @Test fun h1_aGamePlayedMostNights_isADailyHabitAround10PM() {
        val game = days.take(12).map { use("com.supercell.clash", it, 22, minute = 10) }
        val h = Habits.find(background() + game, zone, today).first { it.packageName == "com.supercell.clash" }
        assertEquals(HabitKind.DAILY, h.kind)
        assertEquals(22, h.hour)
        assertEquals("Most days, you open Clash around 10 PM", Habits.line(h, "Clash"))
        assertEquals("12 of the last 14 days Riyo measured", Habits.evidence(h))
    }

    @Test fun h2_foodOrderedOnFridayEvenings_isAWeeklyRoutine() {
        val fridays = days.filter { it.dayOfWeek == DayOfWeek.FRIDAY }
        assertEquals(2, fridays.size)
        val swiggy = fridays.map { use("in.swiggy.android", it, 20, minutes = 8) }
        val h = Habits.find(background() + swiggy, zone, today).single { it.packageName == "in.swiggy.android" }
        assertEquals(HabitKind.WEEKLY, h.kind)
        assertEquals(DayOfWeek.FRIDAY, h.weekday)
        assertEquals("On Fridays, you often open Swiggy around 8 PM", Habits.line(h, "Swiggy"))
    }

    @Test fun h3_glancesAndOneOffs_areNotHabits() {
        val glances = days.map { use("com.whatsapp", it, 12, minutes = 0) }            // under a minute
        val once = listOf(use("in.zepto", days[3], 19))
        val found = Habits.find(background() + glances + once, zone, today).map { it.packageName }
        assertFalse("com.whatsapp" in found)
        assertFalse("in.zepto" in found)
    }

    @Test fun h4_notEnoughDays_noHabitsYet() {
        val few = days.take(5).flatMap { listOf(use("com.supercell.clash", it, 22), use("com.android.chrome", it, 9)) }
        assertTrue(Habits.find(few, zone, today).isEmpty())
    }

    @Test fun h5_anHourThatVaries_saysMostDaysWithoutAnHour() {
        val hours = listOf(7, 11, 15, 19, 23, 7, 11, 15, 19, 23, 7, 11)
        val reading = days.take(12).mapIndexed { i, d -> use("com.kindle", d, hours[i]) }
        val h = Habits.find(background() + reading, zone, today).first { it.packageName == "com.kindle" }
        assertEquals(null, h.hour)
        assertEquals("Most days, you open Kindle", Habits.line(h, "Kindle"))
    }

    @Test fun h6_forgotten_neverComesBack_andTodayIsNotCounted() {
        val game = days.take(12).map { use("com.supercell.clash", it, 22) }
        assertTrue(Habits.find(background() + game, zone, today, forgotten = setOf("daily:com.supercell.clash")).none { it.packageName == "com.supercell.clash" })
        val onlyToday = listOf(use("com.new.app", today, 8))
        assertTrue(Habits.find(background() + onlyToday, zone, today).none { it.packageName == "com.new.app" })
    }

    @Test fun b1_datingAndPasswordApps_neverBecomeHabits() {
        val tinder = days.take(12).map { use("com.tinder", it, 23) }
        val vault = days.take(12).map { use("com.x8bit.bitwarden", it, 9) }
        val found = Habits.find(background() + tinder + vault, zone, today).map { it.packageName }
        assertFalse("com.tinder" in found)
        assertFalse("com.x8bit.bitwarden" in found)
    }

    @Test fun b2_intimateSecretHiddenAndHealthMessages_areNeverLearned() {
        assertFalse(LearningBoundary.allows("com.whatsapp", "WhatsApp", "Asha", "send nudes"))
        assertFalse(LearningBoundary.allows("com.whatsapp", "WhatsApp", "Bank", "Your new password is ready"))
        assertFalse(LearningBoundary.allows("com.whatsapp", "WhatsApp", "Ravi", "Sensitive notification content hidden"))
        assertFalse(LearningBoundary.allows("com.clinic", "Clinic", "Results", "Your HIV test results are ready"))
        assertFalse(LearningBoundary.allows("co.hinge.app", "Hinge", "New match", "Say hi"))
        assertTrue(LearningBoundary.allows("com.whatsapp", "WhatsApp", "Asha", "Are we still on for dinner tonight?"))
        assertTrue("ordinary words that contain a trigger aren't caught", LearningBoundary.allows("com.whatsapp", "WhatsApp", "Asha", "Sussex trip photos, and the standup at 10"))
    }
}
