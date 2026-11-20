package com.riyo.app.domain

import com.riyo.app.data.local.BehaviorEntity
import com.riyo.app.data.repository.decayed
import com.riyo.app.domain.behaviour.Habit
import com.riyo.app.domain.behaviour.HabitKind
import com.riyo.app.domain.engine.GlimpseKind
import com.riyo.app.domain.engine.HomeGlimpses
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

/** Home glimpses (G*) and learning decay (D*): real data only, never shown as zero, one observation at most. */
class HomeGlimpsesTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val friday8pm = LocalDate.of(2026, 10, 2).atTime(19, 30).atZone(zone).toInstant().toEpochMilli()
    private fun n(id: Long, level: PriorityLevel, space: String, minsAgo: Long) = RiyoNotification(id, "k$id", "pkg.$space", space, "t", "x", null,
        friday8pm - minsAgo * 60_000L, Category.PERSONAL, 50, level, emptyList(), isRead = false, isPinned = false, feedback = 0, isDemo = false)

    @Test fun g1_onlyWorldsWithRealDataAppear() {
        val v = HomeGlimpses.of(emptyList(), friday8pm, zone, spaceOf = { "x" })
        assertTrue("nothing received, no usage, no life state: no glimpse at all", v.glimpses.isEmpty())
        assertNull(v.observation)
    }

    @Test fun g2_spioSrioLioTrio_eachFromItsOwnRealData() {
        val items = listOf(n(1, PriorityLevel.IMPORTANT, "Social", 10), n(2, PriorityLevel.NOISE, "Social", 20), n(3, PriorityLevel.NOISE, "Shopping", 30),
            n(4, PriorityLevel.NOISE, "Shopping", 60 * 30))                       // older than 24 h: not today
        val v = HomeGlimpses.of(items, friday8pm, zone, spaceOf = { it.appName }, screenTimeMs = 134 * 60_000L, unlocks = 41, lioThisWeek = 3, lifeMood = "Balanced" to "Medium confidence")
        assertEquals(listOf(GlimpseKind.SPIO, GlimpseKind.SRIO, GlimpseKind.LIO, GlimpseKind.TRIO), v.glimpses.map { it.kind })
        assertEquals(listOf("Dio", "Fio", "Lio", "Tio"), v.glimpses.map { it.kind.label })
        assertEquals("3", v.glimpses[0].value)
        assertTrue(v.glimpses[0].line.endsWith("surfaced · 2 areas"))
        assertEquals("2h 14m", v.glimpses[1].value); assertEquals("on your phone · 41 unlocks", v.glimpses[1].line)
        // S6a: Home never counts Lio's open questions; the Lio glimpse is only the moments remembered this week.
        assertEquals("3", v.glimpses[2].value)
        assertEquals("moments remembered this week", v.glimpses[2].line); assertEquals("moments this week", v.glimpses[2].short)
        assertTrue("no question count on Home", v.glimpses.none { it.line.contains("waiting for your yes") || it.short == "to confirm" })
        assertEquals("moments remembered this week", HomeGlimpses.of(items, friday8pm, zone, spaceOf = { it.appName }, lioThisWeek = 3).glimpses.first { it.kind == GlimpseKind.LIO }.line)
        assertTrue("nothing remembered this week: no Lio glimpse, never a zero",
            HomeGlimpses.of(items, friday8pm, zone, spaceOf = { it.appName }, lioThisWeek = 0).glimpses.none { it.kind == GlimpseKind.LIO })
        assertEquals("Balanced", v.glimpses[3].value)
        assertTrue("Tio on Home always carries its confidence", v.glimpses[3].line.contains("Inferred · Medium confidence"))
    }

    @Test fun g3_oneObservation_aHabitThatFitsThisMoment() {
        val swiggy = Habit("weekly:in.swiggy.android:FRIDAY:20", "in.swiggy.android", HabitKind.WEEKLY, 20, DayOfWeek.FRIDAY, 2, 14)
        val clash = Habit("daily:com.supercell.clash", "com.supercell.clash", HabitKind.DAILY, 22, null, 12, 14)
        // Invariant 8 #4 (2026-10-04): the observation carries its own evidence.
        assertEquals("On Fridays, you often open Swiggy around 8 PM (seen on 2 Fridays in the last 14 days measured).",
            HomeGlimpses.observation(listOf(clash to "Clash", swiggy to "Swiggy"), friday8pm, zone))
        val monday = friday8pm + 3 * 86_400_000L
        assertEquals("Most days, you open Clash around 10 PM (seen on 12 of the last 14 days Riyo measured).",
            HomeGlimpses.observation(listOf(clash to "Clash", swiggy to "Swiggy"), monday, zone))
        val morning = friday8pm - 12 * 3_600_000L
        assertNull("not the moment for either", HomeGlimpses.observation(listOf(clash to "Clash", swiggy to "Swiggy"), morning, zone))
    }

    @Test fun d1_whatYouDidFades_whatYouSaidDoesNot() {
        val day = 86_400_000L
        val now = 100 * day
        val row = BehaviorEntity("com.whatsapp", "Asha", "WhatsApp", posted = 40, opened = 20, dismissed = 8, useful = 3, notUseful = 1, updatedAt = now - 30 * day, handled = 10)
        val d = row.decayed(now)
        assertEquals(20, d.posted); assertEquals(10, d.opened); assertEquals(4, d.dismissed); assertEquals(5, d.handled)
        assertEquals("👍 never fades", 3, d.useful); assertEquals(1, d.notUseful)
        assertEquals("a recent row is untouched", row, row.copy(updatedAt = now - 2 * day).decayed(now).copy(updatedAt = now - 30 * day))
    }
}
