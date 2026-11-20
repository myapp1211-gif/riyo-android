package com.riyo.app.domain.life

import com.riyo.app.domain.behaviour.Confidence
import com.riyo.app.domain.lio.ConfirmationSource
import com.riyo.app.domain.lio.ExperienceType
import com.riyo.app.domain.lio.LioMemory
import com.riyo.app.domain.lio.PlaceCategory
import com.riyo.app.domain.lio.ValueTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Trio's range view: moods, lights with provenance, words, changes and replay. Synthetic only; nothing invented. */
class TrioViewTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 9, 30)
    private fun at(d: LocalDate, hour: Int) = d.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    private val sun = SunVisual(40.0, 120.0, null, null, true, 10f)

    private fun memory(id: Long, day: LocalDate, type: ExperienceType, tags: Set<ValueTag> = emptySet()) = LioMemory(
        id = id, start = at(day, 18), end = at(day, 19), placeKey = "p$id", placeLabel = "Lantern Coffee House", experienceType = type,
        category = PlaceCategory.CAFE, valueTags = tags, evidenceSummary = "a payment notification", confirmationSource = ConfirmationSource.PROMPT_YES)

    private val allTexts = mutableListOf<String>()
    private fun TrioInsight.check(): TrioInsight = also { allTexts += title; detail?.let { allTexts += it } }

    // ------------------------------------------------------------------ mood

    @Test fun moodsAreVisualStatesFromTheReading() {
        assertEquals(TreeMood.FORMING, TrioView.mood(null))
        val r = { k: DemoWeeks.Kind -> DemoWeeks.states(k, today, zone).last() }
        val base = r(DemoWeeks.Kind.FRAGMENTED)
        assertEquals(TreeMood.FRAGMENTED, TrioView.mood(base.copy(state = base.state.copy(mood = LifeMood.FRAGMENTED))))
        assertEquals(TreeMood.CHANGING, TrioView.mood(base.copy(state = base.state.copy(mood = LifeMood.LATE_RHYTHM))))
        assertEquals(TreeMood.STABLE, TrioView.mood(base.copy(state = base.state.copy(mood = LifeMood.BALANCED))))
        assertEquals(TreeMood.RECOVERING, TrioView.mood(r(DemoWeeks.Kind.RECOVERY)))
        // Every demo week maps to a mood, never to a number.
        DemoWeeks.Kind.entries.forEach { assertTrue(TrioView.mood(r(it)) in TreeMood.entries) }
    }

    // ------------------------------------------------------------------ lights

    /** S6a (S6-3 a): Tio takes no open-question input, so every light is a Moment you kept (CONFIRMED); none is hollow. */
    @Test fun lightsFollowTheRangeAndKeepTheirProvenance() {
        val mem = listOf(memory(1, today, ExperienceType.SOCIAL), memory(2, today.minusDays(5), ExperienceType.WORKOUT), memory(3, today.minusDays(40), ExperienceType.COFFEE))
        val day = TrioView.lights(LifeZoom.DAY, today, zone, mem)
        assertEquals(listOf("lio:1"), day.map { it.id })
        assertEquals(Provenance.CONFIRMED, day.first { it.id == "lio:1" }.provenance)
        assertEquals(2, TrioView.lights(LifeZoom.WEEK, today, zone, mem).count { it.provenance == Provenance.CONFIRMED })
        assertEquals(3, TrioView.lights(LifeZoom.LIFE, today, zone, mem).count { it.provenance == Provenance.CONFIRMED })
        LifeZoom.entries.forEach { z ->
            val l = TrioView.lights(z, today, zone, mem)
            assertTrue("$z: only kept Moments are lights", l.all { it.provenance == Provenance.CONFIRMED && it.id.startsWith("lio:") })
            assertTrue("$z: no hollow Maybe light", l.none { it.label.startsWith("Maybe") })
        }
        assertEquals(LightKind.CONNECTION, day.first { it.id == "lio:1" }.kind)
        assertEquals(LightKind.HEALTH, TrioView.lights(LifeZoom.WEEK, today, zone, mem).first { it.id == "lio:2" }.kind)
        assertEquals(LightKind.ACHIEVEMENT, TrioView.lights(LifeZoom.DAY, today, zone, listOf(memory(7, today, ExperienceType.OTHER, setOf(ValueTag.ACHIEVEMENT)))).single().kind)
    }

    // RIO contract v2.0 #43 (Gate 2): People's remembered dates are no longer Tio lights (no birthday lights).
    // The static check that Tio has no People input is in data/RioContractGapTest.
    @Test fun tioLightsComeOnlyFromLio() {
        val week = TrioView.lights(LifeZoom.WEEK, today, zone, listOf(memory(1, today, ExperienceType.SOCIAL)))
        assertEquals(listOf("lio:1"), week.map { it.id })
        assertTrue("no saved-date light", week.none { it.id.startsWith("day:") })
    }

    // ------------------------------------------------------------------ words

    @Test fun steadyReadsAsAliveNotEmpty() {
        val r = DemoWeeks.states(DemoWeeks.Kind.RESTORATIVE, today, zone).last()
        val calm = r.copy(state = r.state.copy(mood = LifeMood.BALANCED, completeness = Completeness.FULL), patterns = emptyList(),
            sentence = LifeSentence("Your days have been close to your usual.", ClaimType.OBSERVATION, Confidence.MEDIUM))
        val i = TrioView.insight(LifeZoom.WEEK, calm, emptyList(), emptyList(), emptyList(), today).check()
        assertEquals("Your days have been close to your usual.", i.title)
        assertEquals("The tree grows as Riyo measures your days — attention, moments, balance and rest.", i.detail)
        assertFalse(i.reviewAccess)
    }

    @Test fun eachRangeSaysSomethingDifferentAndTrue() {
        DemoWeeks.Kind.entries.forEach { k ->
            val states = DemoWeeks.states(k, today, zone)
            val days = DemoWeeks.days(k, today, zone)
            val r = states.last()
            val lights = TrioView.lights(LifeZoom.MONTH, today, zone, listOf(memory(1, today.minusDays(3), ExperienceType.SOCIAL)))
            val words = LifeZoom.entries.map { z -> TrioView.insight(z, r, states.map { it.state }, days, lights, today).check() }
            // Day, Year and Life read differently from Week/Month (which differ on the tree, by highlight and lights).
            assertTrue("$k: ranges read differently", words.map { it.title }.distinct().size >= 4)
        }
        allTexts.forEach { t ->
            assertTrue("$t ${HealthLanguagePolicy.violations(t)}", HealthLanguagePolicy.allowed(t))
            assertFalse("no score: $t", Regex("(?i)score|%|rating|grade|/10").containsMatchIn(t))
        }
    }

    @Test fun aThinPictureSaysWhyAndPointsToAccess() {
        val r = DemoWeeks.states(DemoWeeks.Kind.RESTORATIVE, today, zone).last()
        val limited = r.copy(state = r.state.copy(completeness = Completeness.LIMITED))
        val i = TrioView.insight(LifeZoom.MONTH, limited, emptyList(), emptyList(), emptyList(), today).check()
        assertEquals("Your recent rhythm is still taking shape.", i.title)
        assertTrue(i.reviewAccess)
        assertTrue(TrioView.insight(LifeZoom.WEEK, null, emptyList(), emptyList(), emptyList(), today).reviewAccess)
        val forming = r.copy(state = r.state.copy(completeness = Completeness.INSUFFICIENT))
        assertTrue(TrioView.insight(LifeZoom.WEEK, forming, emptyList(), listOf(LifeDay(today, 1f)), emptyList(), today).detail!!.contains("1 day so far"))
    }

    // ------------------------------------------------------------------ what changed

    @Test fun changesSayWhatWhenWhyAndEvidence() {
        assertTrue(TrioView.changes(null).isEmpty())
        val r = DemoWeeks.states(DemoWeeks.Kind.FRAGMENTED, today, zone).last()
        val notes = TrioView.changes(r)
        assertTrue(notes.isNotEmpty())
        notes.forEach { n ->
            assertTrue(n.what.isNotBlank()); assertTrue(n.whenText.contains("days")); assertTrue(n.why.contains("usual"))
            assertTrue(n.evidence.startsWith("Seen on")); assertEquals(Provenance.INFERRED, n.provenance)
        }
        assertTrue(TrioView.changes(r.copy(patterns = emptyList())).isEmpty())
    }

    // ------------------------------------------------------------------ replay

    @Test fun replayUsesOnlyWhatRiyoHas() {
        assertTrue("no data, nothing invented", TrioView.replay(null, emptyList(), zone, 15f).isEmpty())
        val hours = List(24) { h -> when (h) { 8, 9 -> 40; 13 -> 30; else -> 0 } }
        val day = LifeDay(today, 1f, hourScreenMin = hours, restEnd = at(today, 7))
        val lights = TrioView.lights(LifeZoom.DAY, today, zone, listOf(memory(1, today, ExperienceType.SOCIAL)))
        val r = TrioView.replay(day, lights, zone, 20f)
        assertEquals(Provenance.INFERRED, r.first().provenance)                        // the rest window is an estimate
        assertTrue(r.any { it.label == "Phone in use" && it.start == 8f && it.end == 10f && it.provenance == Provenance.OBSERVED })
        assertTrue(r.any { it.provenance == Provenance.CONFIRMED && it.start == 18f })
        // S6a: an open Lio question is no longer an input, so the replay has no "Maybe ..." item.
        assertTrue(r.none { it.label.startsWith("Maybe") })
        assertEquals("the only INFERRED item is the rest window", listOf("Estimated rest window ended"), r.filter { it.provenance == Provenance.INFERRED }.map { it.label })
        assertTrue("nothing after now", r.none { it.label == "Phone in use" && it.start > 20f })
        assertEquals(DayPhase.MORNING, r.first { it.start == 8f }.phase)
        assertEquals(DayPhase.EVENING, r.first { it.start == 18f }.phase)
    }

    @Test fun lightsNeverCarryNotificationText() {
        // Trio's lights come only from Lio and People: there is no notification input at all.
        val l = TrioView.lights(LifeZoom.LIFE, today, zone, listOf(memory(1, today, ExperienceType.COFFEE)))
        assertEquals("2B-lite B1/B4: the kind only; no words, and no suggested place shown as fact", "Coffee", l.single().label)
        assertFalse(l.single().label.any { it.isDigit() })
    }
}
