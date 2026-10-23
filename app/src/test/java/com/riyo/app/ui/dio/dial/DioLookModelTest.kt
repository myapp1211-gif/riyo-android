package com.riyo.app.ui.dio.dial

import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.dial.DialArc
import com.riyo.app.domain.engine.dio.dial.DialBand
import com.riyo.app.domain.engine.dio.dial.DialFog
import com.riyo.app.domain.engine.dio.dial.DialModel
import com.riyo.app.domain.engine.dio.dial.DialMoment
import com.riyo.app.domain.engine.dio.dial.DialSpec
import com.riyo.app.domain.engine.dio.dial.DialTone
import com.riyo.app.domain.engine.dio.world.DioAreaSummary
import com.riyo.app.domain.engine.dio.world.DioChange
import com.riyo.app.domain.engine.dio.world.DioChangeType
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.domain.engine.dio.world.DioSituationType
import com.riyo.app.domain.engine.dio.world.DioWorld
import com.riyo.app.ui.dio.dial.home.DialHomeUi
import com.riyo.app.ui.dio.dial.home.DioLookCopy
import com.riyo.app.ui.dio.dial.home.DioLookModel
import com.riyo.app.ui.dio.dial.home.HomeItem
import com.riyo.app.ui.dio.dial.home.HomeItems
import com.riyo.app.ui.dio.freeze.screens.world.DioWorldUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** DIO LOOK pure rules: the orb count has one source, bubbles exist only for real data, changes are only the kinds the model has. */
class DioLookModelTest {
    private val zone = ZoneId.of("UTC")
    private val now = 1_760_000_000_000L
    private val hour = 3_600_000L

    private fun sit(
        id: String, area: String, g: DioGrammar, started: Long = now - 2 * hour,
        sources: List<String> = listOf("Gmail"), pkgs: List<String> = listOf("com.google.android.gm"),
    ) = DioSituation(
        id, "Title $id", DioSituationType.OTHER, area, "ACTIVE", g, "Status $id", null, sources, 1, started, now - hour, null, null, 1f,
        DioCoverage.COVERED, emptyList(), emptyList(), sourcePackages = pkgs,
    )

    private fun area(id: String, label: String, needs: Int = 0, happening: Int = 0) =
        DioAreaSummary(id, label, needs, happening, 0, 0.5f, DioCoverage.COVERED, now - hour)

    private fun world(vararg s: DioSituation, areas: List<DioAreaSummary> = emptyList(), changes: List<DioChange> = emptyList(), gaps: List<LongRange> = emptyList()) =
        DioWorld(areas, s.toList(), emptyList(), null, gaps, changes)

    private fun arc(id: String, band: DialBand = DialBand.NEEDS_YOU) = DialArc(
        id, "T$id", band, 0, 9f, false, 14f, null, listOf(DialMoment(9.5f), DialMoment(13.25f)), emptyList(), "S", DialTone.AMBER, false,
    )

    private fun spec(vararg a: DialArc, fog: List<DialFog> = emptyList()) = DialSpec(0L, 14f, null, fog, a.toList(), "", "")

    // ------------------------------------------------------------------ the one count

    @Test fun orbCountIsTheHeadlineCountIsTheFlaggedRows() {
        listOf(1, 3, 5).forEach { n ->
            val sits = List(n) { sit("d:$it", "FINANCE", DioGrammar.NEEDS_ME) } + sit("e:x", "WORK", DioGrammar.HAPPENING)
            val w = world(*sits.toTypedArray(), areas = listOf(area("FINANCE", "Money", n), area("WORK", "Work", 0, 1)))
            val spec = DialModel.project(w, now, zone)
            val orb = DioLookModel.orb(spec, VisibilityState.OBSERVING, true)
            assertEquals("active = needs you + on its way", n + 1, orb.active)
            assertEquals(n, orb.needs)
            assertEquals(n, spec.needsYou.size)
            // the headline's own number word is the orb's number
            val words = listOf("zero", "one", "two", "three", "four", "five")
            assertTrue(spec.headline.lowercase().startsWith(words[n]))
            // and the needs-you rows the page draws (unexpanded limit aside) are those same arcs
            val ui = DialHomeUi(DioWorldUi(loaded = true, world = w, now = now, zone = zone), spec)
            val card = HomeItems.build(ui, VisibilityState.OBSERVING, false, needsAll = true).filterIsInstance<HomeItem.Awareness>().single()
            assertEquals(n, card.rows.size)
            assertEquals(n, card.count)
            assertTrue(card.rows.all { it.band == DialBand.NEEDS_YOU })
        }
    }

    @Test fun neverAHardCodedCount_fullyObservedEmptyHasNoNumber() {
        val orb = DioLookModel.orb(spec(), VisibilityState.OBSERVING, true)
        assertNull(orb.active)
        assertEquals(DioLookCopy.NOTHING, orb.label)
    }

    @Test fun emptyOrbIsNeverCalm_whenNotFullyObserved_or_blind_theConservativeCountShows() {
        val held = DioLookModel.orb(spec(), VisibilityState.OBSERVING, false)
        assertEquals(0, held.active)
        assertEquals("Active Situations", held.label)
        assertNull("no second line", held.line)
        assertEquals("0 active situations.", held.spoken)
        val blind = DioLookModel.orb(spec(), VisibilityState.NO_ACCESS, true)
        assertEquals(0, blind.active)
        assertEquals("0 active situations.", blind.spoken)
        listOf("Nothing needs you", "Everything is fine", "No issues", "peace", "quiet", "could see").forEach {
            assertFalse(it, blind.spoken.contains(it, ignoreCase = true) || held.spoken.contains(it, ignoreCase = true) || held.label.contains(it, ignoreCase = true))
        }
    }

    @Test fun everyNonObservingState_isConservative_evenWhenGapsAreEmpty() {
        VisibilityState.entries.filter { it != VisibilityState.OBSERVING }.forEach { v ->
            assertEquals("$v", "0 active situations.", DioLookModel.orb(spec(), v, true).spoken)
        }
    }

    @Test fun aCountIsAlwaysTrue_soItIsNeverHedged_blindOrNot() {
        val orb = DioLookModel.orb(spec(arc("a"), arc("b")), VisibilityState.NO_ACCESS, false)
        assertEquals(2, orb.active)
        assertEquals(2, orb.needs)
        assertEquals("2 active situations. 2 need your awareness.", orb.spoken)
        assertFalse(orb.spoken.contains("could see"))
        val calm = DioLookModel.orb(spec(arc("a")), VisibilityState.OBSERVING, true)
        assertEquals(DioLookCopy.ACTIVE_ONE, calm.label)
        assertEquals("1 needs your awareness", calm.line)
    }

    @Test fun activeIsNeedsPlusOnItsWayAndSettledIsNotActive() {
        val orb = DioLookModel.orb(spec(arc("a"), arc("w", DialBand.ON_ITS_WAY), arc("s", DialBand.SETTLED)), VisibilityState.OBSERVING, true)
        assertEquals(2, orb.active)
        assertEquals(1, orb.needs)
        assertEquals("1 needs your awareness", orb.line)
        val none = DioLookModel.orb(spec(arc("w", DialBand.ON_ITS_WAY)), VisibilityState.OBSERVING, true)
        assertEquals("None need your awareness", none.line)
    }

    @Test fun theHeaderNoticeIsOnlyTheBlindNowAction_neverAGapSentence() {
        assertNull(DioLookModel.notice(VisibilityState.OBSERVING))
        assertNull("a start-up or short unbind asks for nothing", DioLookModel.notice(VisibilityState.UNKNOWN))
        assertEquals("Riyo needs notification access", DioLookModel.notice(VisibilityState.NO_ACCESS))
        assertEquals("Paused", DioLookModel.notice(VisibilityState.PAUSED))
        assertEquals("Riyo needs to reconnect", DioLookModel.notice(VisibilityState.DISCONNECTED))
        val chip = DioLookModel.noticeChip(VisibilityState.NO_ACCESS)!!
        assertEquals(chip.short, chip.full)
        assertNull(DioLookModel.noticeChip(VisibilityState.OBSERVING))
    }

    @Test fun modelProjection_withFogAndSince_hasNoGapSentence_andTheOrbIgnoresTheSubline() {
        val w = world(sit("d:1", "FINANCE", DioGrammar.NEEDS_ME), areas = listOf(area("FINANCE", "Money", 1)), gaps = listOf((now - 3 * hour)..(now - 2 * hour)))
            .copy(observingSince = now - 5 * hour)
        val spec = DialModel.project(w, now, zone)
        listOf("couldn't see", "watching since", "can't say", "that Riyo could see").forEach {
            assertFalse("'$it' in '${spec.headline} ${spec.subline}'", (spec.headline + " " + spec.subline).contains(it, ignoreCase = true))
        }
        assertEquals("One thing needs you.", spec.headline)
    }

    @Test fun rowDetailIsRealCountsOrNull() {
        assertEquals("1 notification \u00B7 2 apps", DioLookModel.detailOf(sit("a", "WORK", DioGrammar.NEEDS_ME, sources = listOf("Gmail", "LinkedIn"))))
        assertNull(DioLookModel.detailOf(sit("b", "WORK", DioGrammar.NEEDS_ME, sources = emptyList(), pkgs = emptyList()).copy(evidenceCount = 0)))
        assertEquals("Needs attention", DioLookModel.chip(DialBand.NEEDS_YOU))
    }

    // ------------------------------------------------------------------ bubbles

    @Test fun noOpenSituationNoBubble() {
        assertTrue(DioLookModel.bubbles(null, now).isEmpty())
        assertTrue(DioLookModel.bubbles(world(areas = listOf(area("FINANCE", "Money"))), now).isEmpty())
        // settled and unknown are not open situations
        val w = world(sit("a", "FINANCE", DioGrammar.SETTLED), sit("b", "FINANCE", DioGrammar.UNKNOWN), areas = listOf(area("FINANCE", "Money")))
        assertTrue(DioLookModel.bubbles(w, now).isEmpty())
    }

    @Test fun aBubbleIsARealAreaWithAnOpenSituation() {
        val w = world(sit("a", "FINANCE", DioGrammar.NEEDS_ME), sit("b", "WORK", DioGrammar.HAPPENING), areas = listOf(area("FINANCE", "Money", 1), area("WORK", "Work", 0, 1), area("TRAVEL", "Travel")))
        val b = DioLookModel.bubbles(w, now)
        assertEquals(listOf("Money", "Work"), b.map { it.label })      // Travel has nothing open: no bubble
        assertEquals(listOf("FINANCE", "WORK"), b.map { it.areaId })
    }

    @Test fun anAreaMissingFromTheWorldIsNeverInvented() {
        val w = world(sit("a", "GHOST", DioGrammar.NEEDS_ME), areas = listOf(area("FINANCE", "Money")))
        assertTrue(DioLookModel.bubbles(w, now).isEmpty())
    }

    @Test fun atMostFourAndNeedsMeFirstNeverVolume() {
        val ids = listOf("FINANCE", "WORK", "PERSONAL", "SHOPPING", "TRAVEL_DELIVERY", "SOCIAL")
        val sits = ids.mapIndexed { i, a -> sit("s$i", a, if (i == 5) DioGrammar.NEEDS_ME else DioGrammar.HAPPENING) }
        val areas = ids.mapIndexed { i, a -> area(a, a.lowercase(), if (i == 5) 1 else 0, if (i == 5) 0 else 1) }
        val b = DioLookModel.bubbles(world(*sits.toTypedArray(), areas = areas), now)
        assertEquals(4, b.size)
        assertEquals("SOCIAL", b.first().areaId)
    }

    @Test fun theLineIsAgeAndAppsOnlyWhenComputable() {
        val three = sit("a", "FINANCE", DioGrammar.NEEDS_ME, started = now - 8 * hour, sources = listOf("Gmail", "LinkedIn"), pkgs = listOf("p.gmail", "p.linkedin"))
        val more = sit("b", "FINANCE", DioGrammar.HAPPENING, started = now - 2 * hour, sources = listOf("Gmail", "WhatsApp"), pkgs = listOf("p.gmail", "p.wa"))
        val b = DioLookModel.bubbles(world(three, more, areas = listOf(area("FINANCE", "Money", 1, 1))), now).single()
        assertEquals("8h · 3 apps", b.line)                    // the oldest open one started 8 h ago; Gmail counted once
        assertEquals(3, b.apps.size)
        assertTrue(b.spoken.contains("8 hours") && b.spoken.contains("3 apps"))

        val noApps = sit("c", "WORK", DioGrammar.NEEDS_ME, started = now - 3 * hour, sources = emptyList(), pkgs = emptyList())
        assertEquals("3h", DioLookModel.bubbles(world(noApps, areas = listOf(area("WORK", "Work", 1))), now).single().line)
        val noTime = sit("d", "WORK", DioGrammar.NEEDS_ME, started = 0L)
        assertEquals("1 app", DioLookModel.bubbles(world(noTime, areas = listOf(area("WORK", "Work", 1))), now).single().line)
        val nothing = sit("e", "WORK", DioGrammar.NEEDS_ME, started = 0L, sources = emptyList(), pkgs = emptyList())
        assertNull(DioLookModel.bubbles(world(nothing, areas = listOf(area("WORK", "Work", 1))), now).single().line)
        val future = sit("f", "WORK", DioGrammar.NEEDS_ME, started = now + hour)
        assertEquals("1 app", DioLookModel.bubbles(world(future, areas = listOf(area("WORK", "Work", 1))), now).single().line)
    }

    @Test fun ageFormat() {
        assertEquals("42m", DioLookModel.age(now - 42 * 60_000L, now))
        assertEquals("1m", DioLookModel.age(now - 5_000L, now))
        assertEquals("23h", DioLookModel.age(now - 23 * hour - 59 * 60_000L, now))
        assertEquals("2d", DioLookModel.age(now - 49 * hour, now))
        assertNull(DioLookModel.age(0L, now))
    }

    // ------------------------------------------------------------------ rows and changes

    @Test fun rowExtrasAreTheRealSourceAppAndLatestMomentOrNull() {
        val w = world(sit("d:1", "FINANCE", DioGrammar.NEEDS_ME, sources = listOf("HDFC Bank"), pkgs = listOf("com.hdfc")))
        val extras = DioLookModel.rowExtras(spec(arc("d:1"), arc("unknown:1")), w)
        assertEquals("com.hdfc", extras.getValue("d:1").app?.packageName)
        assertEquals("1:15 pm", extras.getValue("d:1").time)
        assertEquals("1 notification \u00B7 1 app", extras.getValue("d:1").detail)
        assertNull(extras.getValue("d:1").title)       // the future topic title field stays empty: no inference here
        assertNull(extras.getValue("unknown:1").app)       // no situation behind it: no icon invented
    }

    @Test fun changesAreOnlyRealKindsOnePerSituationNewestFirst() {
        fun ch(id: String, t: DioChangeType, at: Long) = DioChange(id, t, "T$id", "line", at, "FINANCE")
        val w = world(changes = listOf(ch("a", DioChangeType.SETTLED, now - 1000), ch("a", DioChangeType.PROGRESSED, now - 5000), ch("b", DioChangeType.CHANGED, now - 3000)))
        val c = DioLookModel.changes(w)
        assertEquals(listOf("a", "b"), c.map { it.situationId })
        assertEquals(DioChangeType.SETTLED, c.first().type)
        assertTrue(DioLookModel.changes(world()).isEmpty())
        assertTrue(DioLookModel.changes(null).isEmpty())
        val many = world(changes = List(20) { ch("s$it", DioChangeType.CHANGED, now - it) })
        assertEquals(3, DioLookModel.changes(many).size)
    }

    @Test fun noChangesNoSection() {
        val ui = DialHomeUi(DioWorldUi(loaded = true, world = world(), now = now, zone = zone), spec())
        assertFalse(HomeItems.build(ui, VisibilityState.OBSERVING, false).any { it is HomeItem.Changes })
    }

    @Test fun viewAllShowsEveryNeedsRowAndASelectedRowBeyondTheLimitOpensTheList() {
        val needs = List(6) { arc("n$it") }
        assertEquals(DioLookCopy.AWARENESS_LIMIT, DioLookModel.visibleNeeds(needs, all = false, selectedId = null).size)
        assertEquals(6, DioLookModel.visibleNeeds(needs, all = true, selectedId = null).size)
        assertEquals(6, DioLookModel.visibleNeeds(needs, all = false, selectedId = "n5").size)
        assertEquals(DioLookCopy.AWARENESS_LIMIT, DioLookModel.visibleNeeds(needs, all = false, selectedId = "n1").size)
    }

    // ------------------------------------------------------------------ the owner's copy

    @Test fun theShownSublineIsTheHonestOneAndTheMockupLineIsKeptOnlyForReference() {
        assertEquals(DioLookCopy.SUBLINE_HONEST, DioLookCopy.SUBLINE)
        assertFalse(DioLookCopy.SUBLINE.contains("understands"))
        assertTrue(DioLookCopy.SUBLINE_MOCKUP.contains("understands"))
        assertFalse(DioLookCopy.SUBLINE_HONEST.contains("understands"))
        assertEquals("Riyo watches your notifications and brings the important things to you.", DioLookCopy.SUBLINE_HONEST)
        assertEquals("Your digital life, in motion.", DioLookModel.heroSpoken())
    }
}
