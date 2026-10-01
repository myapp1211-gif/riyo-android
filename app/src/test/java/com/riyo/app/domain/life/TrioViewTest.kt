package com.riyo.app.domain.life

import com.riyo.app.domain.behaviour.Confidence
import com.riyo.app.domain.lio.CandidateState
import com.riyo.app.domain.lio.ConfirmationSource
import com.riyo.app.domain.lio.ExperienceType
import com.riyo.app.domain.lio.LioMemory
import com.riyo.app.domain.lio.MomentCandidate
import com.riyo.app.domain.lio.PlaceCategory
import com.riyo.app.domain.lio.Strength
import com.riyo.app.domain.lio.ValueTag
import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.ui.life.TreeHit
import com.riyo.app.ui.life.hitTest
import com.riyo.app.ui.life.lightSpots
import com.riyo.app.ui.life.treeLayout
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
    private fun ask(id: Long, day: LocalDate) = MomentCandidate(id = id, key = "k$id", start = at(day, 13), end = at(day, 14), placeKey = "q$id",
        placeLabel = "Green Park", category = PlaceCategory.OUTDOOR, guess = ExperienceType.OUTDOOR, strength = Strength.STRONG, reasons = emptyList(), evidence = emptyList())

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

    @Test fun lightsFollowTheRangeAndKeepTheirProvenance() {
        val mem = listOf(memory(1, today, ExperienceType.SOCIAL), memory(2, today.minusDays(5), ExperienceType.WORKOUT), memory(3, today.minusDays(40), ExperienceType.COFFEE))
        val asks = listOf(ask(9, today), ask(10, today.minusDays(2)).copy(state = CandidateState.REJECTED))
        val day = TrioView.lights(LifeZoom.DAY, today, zone, mem, asks)
        assertEquals(listOf("ask:9", "lio:1"), day.map { it.id })
        assertEquals(Provenance.INFERRED, day.first { it.id == "ask:9" }.provenance)
        assertEquals(Provenance.CONFIRMED, day.first { it.id == "lio:1" }.provenance)
        assertTrue("an open question is never phrased as fact", day.first { it.id == "ask:9" }.label.startsWith("Maybe"))
        assertEquals(2, TrioView.lights(LifeZoom.WEEK, today, zone, mem, asks).count { it.provenance == Provenance.CONFIRMED })
        assertEquals(3, TrioView.lights(LifeZoom.LIFE, today, zone, mem, asks).count { it.provenance == Provenance.CONFIRMED })
        assertTrue("a refused question leaves no light", TrioView.lights(LifeZoom.LIFE, today, zone, mem, asks).none { it.id == "ask:10" })
        assertEquals(LightKind.CONNECTION, day.first { it.id == "lio:1" }.kind)
        assertEquals(LightKind.HEALTH, TrioView.lights(LifeZoom.WEEK, today, zone, mem).first { it.id == "lio:2" }.kind)
        assertEquals(LightKind.ACHIEVEMENT, TrioView.lights(LifeZoom.DAY, today, zone, listOf(memory(7, today, ExperienceType.OTHER, setOf(ValueTag.ACHIEVEMENT)))).single().kind)
    }

    @Test fun savedDatesGlowWhenTheyComeRound() {
        val mom = LifeMoment(id = 4, kind = MomentKind.BIRTHDAY, title = "Mom's birthday", month = 9, day = 27)
        val next = LifeMoment(id = 5, kind = MomentKind.ANNIVERSARY, month = 10, day = 5)
        val week = TrioView.lights(LifeZoom.WEEK, today, zone, moments = listOf(mom, next))
        assertEquals(1, week.size)
        assertEquals(LocalDate.of(2026, 9, 27), week.single().day)
        assertEquals(LightKind.CELEBRATION, week.single().kind)
        assertTrue("a future date isn't shown as something that happened", week.none { it.id.startsWith("day:5") })
        assertTrue(TrioView.lights(LifeZoom.DAY, today, zone, moments = listOf(mom)).isEmpty())
    }

    @Test fun lightsSitOnTheirOwnBranchAndCanBeTapped() {
        val r = DemoWeeks.states(DemoWeeks.Kind.RESTORATIVE, today, zone)
        val days = DemoWeeks.days(DemoWeeks.Kind.RESTORATIVE, today, zone)
        val m = LifeTreeRenderer.model(r.last().state, r.map { it.state }, days, r.last().sentence.text, 42L, sun)
        val lights = TrioView.lights(LifeZoom.MONTH, today, zone, listOf(memory(1, today, ExperienceType.SOCIAL)))
        val real = treeLayout(m, 1080f, 1900f); val outline = treeLayout(m, 1080f, 1900f, potential = true)
        val spots = lightSpots(real, outline, lights, 1080f)
        assertEquals(1, spots.size)
        assertEquals("deterministic", spots, lightSpots(real, outline, lights, 1080f))
        val s = spots.single()
        assertEquals(TreeHit.Light(lights.single()), hitTest(real, s.center.x, s.center.y, 1900f, spots))
        // A seed (nothing measured yet) still places lights, on the outline.
        val seed = m.copy(stage = TreeStage.SEED, branches = emptyList(), leaves = emptyList())
        assertEquals(1, lightSpots(treeLayout(seed, 1080f, 1900f), treeLayout(seed, 1080f, 1900f, potential = true), lights, 1080f).size)
    }

    // ------------------------------------------------------------------ words

    @Test fun steadyReadsAsAliveNotEmpty() {
        val r = DemoWeeks.states(DemoWeeks.Kind.RESTORATIVE, today, zone).last()
        val calm = r.copy(state = r.state.copy(mood = LifeMood.CALM, completeness = Completeness.FULL), patterns = emptyList(),
            sentence = LifeSentence("Your days have been close to your usual.", ClaimType.OBSERVATION, Confidence.MEDIUM))
        val i = TrioView.insight(LifeZoom.WEEK, calm, emptyList(), emptyList(), emptyList(), today).check()
        assertEquals("Your rhythm has been steady.", i.title)
        assertEquals("Riyo hasn't noticed a major shift in your recent pattern.", i.detail)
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
        val lights = TrioView.lights(LifeZoom.DAY, today, zone, listOf(memory(1, today, ExperienceType.SOCIAL)), listOf(ask(2, today)))
        val r = TrioView.replay(day, lights, zone, 20f)
        assertEquals(Provenance.INFERRED, r.first().provenance)                        // the rest window is an estimate
        assertTrue(r.any { it.label == "Phone in use" && it.start == 8f && it.end == 10f && it.provenance == Provenance.OBSERVED })
        assertTrue(r.any { it.provenance == Provenance.CONFIRMED && it.start == 18f })
        assertTrue(r.any { it.provenance == Provenance.INFERRED && it.label.startsWith("Maybe") })
        assertTrue("nothing after now", r.none { it.label == "Phone in use" && it.start > 20f })
        assertEquals(DayPhase.MORNING, r.first { it.start == 8f }.phase)
        assertEquals(DayPhase.EVENING, r.first { it.start == 18f }.phase)
    }

    @Test fun lightsNeverCarryNotificationText() {
        // Trio's lights come only from Lio and People: there is no notification input at all.
        val l = TrioView.lights(LifeZoom.LIFE, today, zone, listOf(memory(1, today, ExperienceType.COFFEE)))
        assertEquals("Coffee · Lantern Coffee House", l.single().label)
        assertFalse(l.single().label.any { it.isDigit() })
    }
}
