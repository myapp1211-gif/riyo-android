package com.riyo.app.domain.life

import com.riyo.app.domain.Msg
import com.riyo.app.domain.engine.EventThread
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.lio.ConfirmationSource
import com.riyo.app.domain.lio.ExperienceType
import com.riyo.app.domain.lio.LioMemory
import com.riyo.app.domain.lio.MomentCandidate
import com.riyo.app.domain.lio.PlaceCategory
import com.riyo.app.domain.lio.Strength
import com.riyo.app.ui.life.TrioHit
import com.riyo.app.ui.life.buildTree
import com.riyo.app.ui.life.hitTree
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Trio's living tree: what it draws comes only from real data, per range; taps find what is drawn. Synthetic only. */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class LivingTreeTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 9, 30)
    private fun at(d: LocalDate, h: Int) = d.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
    private fun keep(id: Long, d: LocalDate, t: ExperienceType) = LioMemory(id = id, start = at(d, 18), end = at(d, 19), placeKey = null, placeLabel = "Lantern Cafe",
        experienceType = t, category = null, evidenceSummary = "", confirmationSource = ConfirmationSource.MANUAL)
    private val states = DemoWeeks.states(DemoWeeks.Kind.RESTORATIVE, today, zone)
    private val days = DemoWeeks.days(DemoWeeks.Kind.RESTORATIVE, today, zone)
    private fun scene(zoom: LifeZoom, lights: List<LifeLight> = emptyList(), events: List<EventThread> = emptyList()) =
        TrioScenes.of(zoom, today, zone, states.last(), states.map { it.state }, days, lights, events)

    @Test fun eachRangeHasItsOwnClusters() {
        assertEquals(1, scene(LifeZoom.DAY).clusters.size)
        assertEquals(7, scene(LifeZoom.WEEK).clusters.size)
        assertEquals(30, scene(LifeZoom.MONTH).clusters.size)
        assertTrue("a year is weeks", scene(LifeZoom.YEAR).clusters.size in 1..53)
        assertTrue("a life is months", scene(LifeZoom.LIFE).clusters.size in 1..60)
        listOf(LifeZoom.DAY, LifeZoom.WEEK, LifeZoom.MONTH).forEach { z -> assertEquals("today is the current one", 1, scene(z).clusters.count { it.current }) }
        assertTrue(scene(LifeZoom.MONTH).clusters.last().current)
    }

    @Test fun leafStatesDescribeDaysAndNothingIsInvented() {
        val month = TrioScenes.of(LifeZoom.MONTH, today, zone, states.last(), states.map { it.state }, days.filter { it.day > today.minusDays(7) }, emptyList())
        // Days Riyo has no measurement for are "less activity", never made up.
        assertEquals(LeafState.LOW_ACTIVITY, month.clusters.first().state)
        assertTrue(month.clusters.any { it.state != LeafState.LOW_ACTIVITY })
        month.clusters.forEach { assertTrue(it.size in 0.6f..1.3f) }
        assertEquals(LeafState.IMPORTANT, TrioScenes.stateOf(null, null, important = true))
        assertEquals(LeafState.LOW_ACTIVITY, TrioScenes.stateOf(null, null, important = false))
        // The words for each state never grade anyone.
        LeafState.entries.forEach { s -> assertFalse(Regex("(?i)good|bad|better|worse|score|fail").containsMatchIn(s.label + s.meaning)) }
    }

    @Test fun emptyInstallDrawsABareCalmTree() {
        val empty = TrioScenes.of(LifeZoom.MONTH, today, zone, null, emptyList(), emptyList(), emptyList())
        assertEquals(TreeMood.FORMING, empty.mood)
        assertTrue(empty.crystals.isEmpty())
        assertTrue(empty.clusters.all { it.state == LeafState.LOW_ACTIVITY })
        val art = buildTree(empty, 1080f, 2000f, 7L)
        assertTrue("day one is roots and a seed: no limbs yet", art.limbs.isEmpty() && art.tips.isEmpty())
        assertTrue("the roots are already there", art.roots.isNotEmpty())
        assertEquals(0f, empty.growth)
    }

    @Test fun crystalsAreKeyMomentsWithTheirProvenance() {
        val ask = MomentCandidate(id = 9, key = "k", start = at(today, 13), end = at(today, 14), placeKey = "p", placeLabel = "Green Park",
            category = PlaceCategory.OUTDOOR, guess = ExperienceType.OUTDOOR, strength = Strength.STRONG, reasons = emptyList(), evidence = emptyList())
        val lights = TrioView.lights(LifeZoom.MONTH, today, zone, listOf(keep(1, today.minusDays(2), ExperienceType.SOCIAL)), listOf(ask))
        val trip = listOf(
            Msg.run(Msg.app("in.goindigo.android", "IndiGo", "Boarding", "Flight 6E 2131 is now boarding at gate 4.", 300)),
            Msg.run(Msg.app("in.goindigo.android", "IndiGo", "Landed", "Flight 6E 2131 has landed.", 60)),
        ).mapIndexed { i, n -> n.copy(id = 500L + i, postedAt = at(today.minusDays(1), 10 + i)) }
        val s = scene(LifeZoom.MONTH, lights, EventThreads.link(trip).values.distinctBy { it.key })
        assertEquals(setOf(Provenance.CONFIRMED, Provenance.INFERRED, Provenance.OBSERVED), s.crystals.map { it.provenance }.toSet())
        assertEquals(CrystalHue.PINK, s.crystals.first { it.provenance == Provenance.CONFIRMED }.hue)
        assertEquals(CrystalHue.BLUE, s.crystals.first { it.provenance == Provenance.OBSERVED }.hue)
        assertEquals("the day of a kept moment is important", LeafState.IMPORTANT, s.clusters.first { it.from == today.minusDays(2) }.state)
        // Labels are Riyo's own words and your place name, never notification text or numbers from it.
        assertTrue(s.crystals.none { it.label.contains("2131") || it.label.contains("gate") })
    }

    @Test fun theTreeIsDeterministicAndTapsFindWhatIsDrawn() {
        val lights = TrioView.lights(LifeZoom.MONTH, today, zone, listOf(keep(1, today, ExperienceType.SOCIAL)))
        val s = scene(LifeZoom.MONTH, lights)
        val a = buildTree(s, 1080f, 2000f, 42L); val b = buildTree(s, 1080f, 2000f, 42L)
        assertEquals(a.clusters.map { it.anchor }, b.clusters.map { it.anchor })
        assertEquals(a.crystals.map { it.center }, b.crystals.map { it.center })
        val gem = a.crystals.single()
        assertEquals(TrioHit.Moment(gem.crystal), hitTree(a, gem.center.x, gem.center.y))
        val cl = a.clusters.first { it.cluster.current }
        assertEquals(TrioHit.Cluster(cl.cluster), hitTree(a, cl.anchor.x, cl.anchor.y))
        assertEquals(TrioHit.Pond, hitTree(a, a.pond.x, a.pond.y))
        assertEquals(TrioHit.Part(TreePart.SKY), hitTree(a, 20f, 20f))
        assertEquals(TrioHit.Part(TreePart.ROOTS), hitTree(a, a.base.x - 300f, a.ground + 120f))
        // Every cluster sits in the crown, never on the screen's edge.
        a.clusters.forEach { assertTrue(it.anchor.x in 0f..1080f && it.anchor.y < a.ground) }
    }

    @Test fun moodChangesMotionNotMeaning() {
        val r = states.last()
        val calm = TrioScenes.of(LifeZoom.MONTH, today, zone, r.copy(state = r.state.copy(mood = LifeMood.CALM)), states.map { it.state }, days, emptyList())
        val busy = TrioScenes.of(LifeZoom.MONTH, today, zone, r.copy(state = r.state.copy(mood = LifeMood.FRAGMENTED)), states.map { it.state }, days, emptyList())
        assertEquals(calm.clusters, busy.clusters)
        assertTrue(buildTree(busy, 1080f, 2000f, 1L).motes.size > buildTree(calm, 1080f, 2000f, 1L).motes.size)
    }
}
