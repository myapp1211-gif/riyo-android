package com.riyo.app.domain.dio.world

import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.Fixtures.DAY
import com.riyo.app.domain.Fixtures.HOUR
import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.engine.dio.world.DioObservation
import com.riyo.app.domain.engine.dio.world.DioWorldModel
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.ui.dio.DioSource
import com.riyo.app.ui.dio.freeze.DioAppProvenance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DIO freeze wave 3 integration: the model additions the screens now share instead of copying private rules:
 * DioSituation.sourcePackages (parallel to the labels), DioWorld.changes (every retained change) and the public
 * window-coverage helper. Synthetic data only.
 */
class DioWorldModelIntegrationTest {
    private var nextId = 70_000L
    private fun RiyoNotification.uniq() = copy(id = nextId++)

    private val amazon = "in.amazon.mShop.android.shopping"
    private val indigo = "in.goindigo.android"
    private fun amazon(title: String, text: String, minutesAgo: Long) = Msg.run(Msg.app(amazon, "Amazon", title, text, minutesAgo)).uniq()
    private fun flight(title: String, text: String, minutesAgo: Long) = Msg.run(Msg.app(indigo, "IndiGo", title, text, minutesAgo)).uniq()
    private fun dm(from: String, minutesAgo: Long, text: String, codes: Set<Reason> = emptySet()) =
        Fixtures.note(level = PriorityLevel.IMPORTANT, space = Category.PERSONAL, minutesAgo = minutesAgo, title = from, text = text, app = "WhatsApp",
            pkg = Msg.WHATSAPP, sender = from).copy(reasonCodes = codes).uniq()

    private fun source(): DioSource {
        val all = listOf(
            amazon("Shipped", "Order #402-5551234-7654321 has been shipped", 2 * 24 * 60),
            amazon("Arriving today", "Your package is out for delivery. Order #402-5551234-7654321", 30),
            flight("Booking confirmed", "PNR K7LM2Q, 6E 2134 BLR to DEL", 2 * 24 * 60),
            flight("Gate changed", "6E 2134 now departs from gate 14", 20),
            dm("Asha", 5, "can you call me", setOf(Reason.REACH_OUT_ASK)),
            amazon("Shipped", "Order #402-5559999-1111111 has been shipped", 26 * 60),
            amazon("Delivered", "Your package was delivered. Order #402-5559999-1111111", 15),
        )
        return DioSource(all, SpaceCatalog.EMPTY, now, listOf(Msg.prioritizePerson("Asha")), RiyoSettings(), emptyMap(), zone)
    }

    private val observing = DioObservation(VisibilityState.OBSERVING, emptyList(), 1L)

    @Test fun sourcePackagesAreParallelToTheLabelsAndComeFromTheStoredRows() {
        val s = source()
        val w = DioWorldModel.of(s, now, zone, null, observing)
        assertTrue(w.situations.isNotEmpty())
        val pkgByLabel = s.all.groupBy { it.appName }.mapValues { e -> e.value.map { it.packageName }.toSet() }
        w.situations.forEach { sit ->
            assertEquals(sit.id, sit.sources.size, sit.sourcePackages.size)
            sit.sources.forEachIndexed { i, label -> assertTrue("${sit.id} $label", sit.sourcePackages[i] in pkgByLabel.getValue(label)) }
            assertEquals(sit.sourcePackages.firstOrNull(), sit.packageOf(0))
            sit.sources.firstOrNull()?.let { assertEquals(sit.sourcePackages.first(), sit.packageFor(it)) }
        }
        assertNull(w.situations.first().packageFor("No such app"))
    }

    @Test fun appProvenanceCarriesThePackageForIconsAndRoutes() {
        val w = DioWorldModel.of(source(), now, zone, null, observing)
        val items = DioAppProvenance.of(w.situations)
        val amazonItem = items.first { it.source == "Amazon" }
        assertEquals(amazon, amazonItem.packageName)
        assertEquals(amazon, amazonItem.pkg)
        // Without packages (older callers) the source string stays the key.
        assertEquals("X", DioAppProvenance.Item("X", 1, 0).pkg)
    }

    @Test fun changesHoldEveryRetainedChangeAndChangesSinceIsItsFilter() {
        val s = source()
        val lastLooked = now - 25 * MIN
        val w = DioWorldModel.of(s, now, zone, lastLooked, observing)
        assertEquals(DioWorldModel.of(s, now, zone, 0L, observing).changesSince, w.changes)
        assertEquals(w.changes.filter { it.at > lastLooked }, w.changesSince)
        assertTrue(w.changes.size >= w.changesSince.size)
        assertTrue(w.changes.zipWithNext().all { (a, b) -> a.at >= b.at })
        // No lastLooked: nothing to compare with, but the full list is still there.
        val first = DioWorldModel.of(s, now, zone, null, observing)
        assertTrue(first.changesSince.isEmpty())
        assertEquals(w.changes, first.changes)
    }

    @Test fun windowCoverageIsTheModelsOwnRule() {
        val from = now - DAY
        assertEquals(DioCoverage.NOT_OBSERVED, DioWorldModel.windowCoverage(VisibilityState.NO_ACCESS, emptyList(), from, now))
        // A closed window is judged by its gaps only (not by the state now).
        assertEquals(DioCoverage.COVERED, DioWorldModel.windowCoverage(VisibilityState.NO_ACCESS, emptyList(), from, now - HOUR, open = false, observingSince = 1L))
        assertEquals(DioCoverage.PARTIAL, DioWorldModel.windowCoverage(VisibilityState.OBSERVING, null, from, now))
        assertEquals(DioCoverage.PARTIAL, DioWorldModel.windowCoverage(VisibilityState.UNKNOWN, emptyList(), from, now))
        assertEquals(DioCoverage.PARTIAL, DioWorldModel.windowCoverage(null, emptyList(), from, now))
        assertEquals(DioCoverage.PARTIAL, DioWorldModel.windowCoverage(VisibilityState.OBSERVING, listOf((now - 2 * HOUR)..(now - HOUR)), from, now))
        assertEquals(DioCoverage.COVERED, DioWorldModel.windowCoverage(VisibilityState.OBSERVING, listOf((now - 3 * DAY)..(now - 2 * DAY)), from, now, observingSince = from - 1))
        assertEquals(listOf((now - 2 * HOUR)..(now - HOUR)),
            DioWorldModel.gapsIn(listOf((now - 3 * DAY)..(now - 2 * DAY), (now - 2 * HOUR)..(now - HOUR)), from, now))
    }

    @Test fun aPersonWaitingIsNeverAlsoHappening() {
        // One person writing several times over hours: Home shows a WAITING object for them and Dio has an open
        // conversation situation. The conversation must not show in HAPPENING while the person is in NEEDS_ME (it did
        // on the emulator: once with Home's waiting wording, once as "3 new messages"). When Home itself carries two
        // needs-you objects for the person (an urgent thread AND a waiting object), Dio mirrors Home's count.
        val all = listOf(
            dm("Meera", 4 * 60, "are you free today?", setOf(Reason.REACH_OUT_ASK)),
            dm("Meera", 3 * 60 + 30, "please call me", setOf(Reason.REACH_OUT_ASK)),
            dm("Meera", 3 * 60, "call me when you can", setOf(Reason.REACH_OUT_ASK)),
        )
        val s = DioSource(all, SpaceCatalog.EMPTY, now, listOf(Msg.prioritizePerson("Meera")), RiyoSettings(), emptyMap(), zone)
        val needsYou = DioWorldModel.homeNeedsYou(DioWorldModel.homeBands(s, now, zone))
        assertTrue("fixture has a WAITING object", needsYou.any { it.kind == com.riyo.app.ui.FlowKind.WAITING })
        val w = DioWorldModel.of(s, now, zone, null, observing)
        val meera = w.situations.filter { it.title.contains("Meera") }
        assertTrue(meera.isNotEmpty())
        assertTrue("never also HAPPENING: $meera", meera.none { it.grammar == com.riyo.app.domain.engine.dio.world.DioGrammar.HAPPENING })
        // The badge still equals Home's needs-you count.
        assertEquals(needsYou.size, w.situations.count { it.grammar == com.riyo.app.domain.engine.dio.world.DioGrammar.NEEDS_ME })
    }

    @Test fun coverageGapsDropEverythingUnderTenMinutes_andKeepTheRest() {
        val periods = listOf(
            BlindPeriod(1, now - 5 * HOUR, now - 5 * HOUR + 2 * MIN, "test"),       // 2 min, closed: recorded, counts for nothing (A18)
            BlindPeriod(2, now - 3 * HOUR, now - 2 * HOUR, "test"),                 // surfaces
            BlindPeriod(3, now - 2 * MIN, null, "test"),                            // open: always counts
        )
        val gaps = DioWorldModel.coverageGaps(periods, now, 7)!!
        assertEquals(listOf((now - 3 * HOUR)..(now - 2 * HOUR), (now - 2 * MIN)..now), gaps)
        assertEquals(emptyList<LongRange>(), DioWorldModel.coverageGaps(listOf(BlindPeriod(9, now - 5 * HOUR, now - 5 * HOUR + 59_000, "test")), now, 7))
        assertEquals(emptyList<LongRange>(), DioWorldModel.coverageGaps(listOf(BlindPeriod(9, now - 5 * HOUR, now - 5 * HOUR + 10 * MIN - 1, "test")), now, 7))
        assertEquals(1, DioWorldModel.coverageGaps(listOf(BlindPeriod(9, now - 5 * HOUR, now - 5 * HOUR + 10 * MIN, "test")), now, 7)!!.size)
        assertNull(DioWorldModel.coverageGaps(null, now, 7))
        val w = DioWorldModel.of(source(), now, zone, null, DioObservation(VisibilityState.OBSERVING, periods, 1L))
        assertEquals(gaps, w.coverageGaps)
    }

    @Test fun needsYouBandEqualsHomesNeedsYouSetIncludingABoardingFlight() {
        val all = listOf(
            flight("Booking confirmed", "PNR K7LM2Q, 6E 2134 BLR to DEL", 2 * 24 * 60),
            flight("Gate changed", "6E 2134 now departs from gate 14", 40),
            flight("Boarding", "Now boarding 6E 2134 at gate 14", 5),
            amazon("Arriving today", "Your package is out for delivery. Order #402-5551234-7654321", 30),
            dm("Asha", 5, "can you call me", setOf(Reason.REACH_OUT_ASK)),
        )
        val s = DioSource(all, SpaceCatalog.EMPTY, now, listOf(Msg.prioritizePerson("Asha")), RiyoSettings(), emptyMap(), zone)
        val home = DioWorldModel.homeNeedsYou(DioWorldModel.homeBands(s, now, zone))
        val w = DioWorldModel.of(s, now, zone, null, observing)
        val needs = w.situations.filter { it.grammar == com.riyo.app.domain.engine.dio.world.DioGrammar.NEEDS_ME }
        assertEquals("home=${home.map { it.key }} dio=${needs.map { it.id }}", home.size, needs.size)
        // Every Home needs-you object's lead notification is a member of a NEEDS_ME situation, never of a HAPPENING one.
        val happening = w.situations.filter { it.grammar == com.riyo.app.domain.engine.dio.world.DioGrammar.HAPPENING }
        home.forEach { o ->
            val title = o.title
            assertTrue("Home needs-you '$title' must not also be HAPPENING: ${happening.map { it.title }}", happening.none { it.title == title })
        }
    }

    @Test fun worldMarksBlindNowAndWhenItBegan() {
        val ob = { st: VisibilityState, ps: List<BlindPeriod> -> DioWorldModel.of(source(), now, zone, null, DioObservation(st, ps, 1L)) }
        assertTrue(!ob(VisibilityState.OBSERVING, emptyList()).blindNow)
        assertTrue(!ob(VisibilityState.UNKNOWN, emptyList()).blindNow)
        val never = ob(VisibilityState.NO_ACCESS, emptyList())
        assertTrue(never.blindNow); assertEquals(0L, never.blindSince)
        val paused = ob(VisibilityState.PAUSED, listOf(BlindPeriod(1, now - 4 * HOUR, null, "test")))
        assertEquals(now - 4 * HOUR, paused.blindSince)
    }

    /** A18 supersedes D-6: only open gaps and gaps of 10 minutes or more count; nothing shorter reaches the model's gaps. */
    @Test fun onlyOpenOrTenMinuteGapsCount_andBannerGapsAgree() {
        val five = BlindPeriod(1, now - 3 * HOUR, now - 3 * HOUR + 5 * MIN + 29_000, "DISCONNECTED")
        val flap = BlindPeriod(2, now - 4 * HOUR, now - 4 * HOUR + 30_000, "DISCONNECTED")
        val nine = BlindPeriod(3, now - 2 * HOUR, now - 2 * HOUR + 9 * MIN, "DISCONNECTED")
        assertEquals(emptyList<LongRange>(), DioWorldModel.coverageGaps(listOf(five, flap, nine), now, 7)!!)
        val long = BlindPeriod(4, now - 6 * HOUR, now - 6 * HOUR + 10 * MIN, "DISCONNECTED")
        val open = BlindPeriod(5, now - 2 * MIN, null, "DISCONNECTED")
        val all = DioWorldModel.coverageGaps(listOf(five, nine, long, open), now, 7)!!
        assertEquals(listOf(long.start..long.end!!, (now - 2 * MIN)..now), all)
        assertEquals(all, DioWorldModel.bannerGaps(all, now))
    }

    @Test fun observingSinceComesFromTheStoredSettingAndZeroIsUnknown() {
        val base = source()
        assertNull(DioWorldModel.of(base, now, zone, null, DioObservation(VisibilityState.OBSERVING, emptyList())).observingSince)
        val known = base.copy(prefs = RiyoSettings(observingSince = now - 3 * HOUR))
        assertEquals(now - 3 * HOUR, DioWorldModel.of(known, now, zone, null, DioObservation(VisibilityState.OBSERVING, emptyList())).observingSince)
        assertEquals(now - HOUR, DioWorldModel.of(known, now, zone, null, DioObservation(VisibilityState.OBSERVING, emptyList(), now - HOUR)).observingSince)
    }
}
