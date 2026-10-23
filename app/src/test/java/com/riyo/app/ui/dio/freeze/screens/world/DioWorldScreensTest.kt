package com.riyo.app.ui.dio.freeze.screens.world

import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.world.DioAreaSummary
import com.riyo.app.domain.engine.dio.world.DioChange
import com.riyo.app.domain.engine.dio.world.DioChangeType
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioObservation
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.domain.engine.dio.world.DioSituationType
import com.riyo.app.domain.engine.dio.world.DioStage
import com.riyo.app.domain.engine.dio.world.DioWorld
import com.riyo.app.domain.engine.dio.world.DioWorldModel
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.ui.dio.DioSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * DIO freeze, world stream (dio/w, dio/w/away, dio/w/area/{id}): the home line's wording rules, "Everything else is
 * quiet" only under full coverage, the away grouping, area grouping parity with the shared model, and banned words.
 */
class DioWorldScreensTest {
    private val hour = 3_600_000L
    private val day = 24 * hour

    private fun area(id: String, label: String = id, needs: Int = 0, hap: Int = 0, settled: Int = 0, act: Float = 0f, cov: DioCoverage = DioCoverage.COVERED) =
        DioAreaSummary(areaId = id, label = label, needsMeCount = needs, happening = hap, settledRecentCount = settled, activityLevel = act, coverage = cov)

    private fun sit(id: String, g: DioGrammar, area: String = "PERSONAL", type: DioSituationType = DioSituationType.CONVERSATION,
                    updated: Long = now - hour, src: List<String> = listOf("a.pkg"), stages: List<DioStage> = emptyList(), interp: String? = null) =
        DioSituation(id, "Title $id", type, area, "ACTIVE", g, "Status", null, src, 1, now - day, updated, null, null,
            if (g == DioGrammar.UNKNOWN) 0f else 1f, DioCoverage.COVERED, stages, emptyList(), interp)

    private fun change(id: String, t: DioChangeType, at: Long, area: String = "PERSONAL") = DioChange(id, t, "Title $id", "Line", at, area)

    private fun world(areas: List<DioAreaSummary>, sits: List<DioSituation> = emptyList(), changes: List<DioChange> = emptyList(),
                      lastLooked: Long? = null, gaps: List<LongRange> = emptyList()) = DioWorld(areas, sits, changes, lastLooked, gaps)

    @After fun reset() { DioWorldAnchor.reset(); PrivacyPresentationPolicy.hideNames = false }

    // ------------------------------------------------------------------ home line

    @Test fun homeLine_namesTheSingleMostActiveArea_withTheKindsThere() {
        val w = world(listOf(area("PERSONAL", "Personal", act = 1f), area("WORK", "Work", act = 0.4f)),
            listOf(sit("1", DioGrammar.HAPPENING), sit("2", DioGrammar.NEEDS_ME), sit("3", DioGrammar.HAPPENING, type = DioSituationType.PAYMENT),
                sit("4", DioGrammar.SETTLED, type = DioSituationType.DELIVERY)))
        val l = DioWorldHomeText.line(w, VisibilityState.OBSERVING)
        assertEquals("Personal is most active today.", l.text)
        assertEquals("settled kinds are not 'what is there now'", "Conversations and payments.", l.detail)
    }

    @Test fun homeLine_tiesAndUncertainCoverageAreSaidHonestly() {
        val two = world(listOf(area("PERSONAL", "Personal", act = 1f), area("WORK", "Work", act = 1f)))
        assertEquals("Personal and Work are most active today.", DioWorldHomeText.line(two, VisibilityState.OBSERVING).text)
        assertNull(DioWorldHomeText.line(two, VisibilityState.OBSERVING).detail)
        val three = world(listOf(area("A", act = 1f), area("B", act = 1f), area("C", act = 1f)))
        assertEquals("3 areas are equally active today.", DioWorldHomeText.line(three, VisibilityState.OBSERVING).text)
        val partial = world(listOf(area("PERSONAL", "Personal", act = 1f, cov = DioCoverage.PARTIAL)))
        assertEquals("A18: no hedge prefix", "Personal is most active today.", DioWorldHomeText.line(partial, VisibilityState.OBSERVING).text)
    }

    @Test fun homeLine_nothingKept_isOnlyUnqualifiedWhileFullyObserving() {
        val covered = world(listOf(area("PERSONAL"), area("WORK")))
        assertEquals("Riyo kept no notifications today.", DioWorldHomeText.line(covered, VisibilityState.OBSERVING).text)
        listOf(VisibilityState.PAUSED, VisibilityState.NO_ACCESS, VisibilityState.DISCONNECTED, VisibilityState.UNKNOWN, null).forEach { v ->
            val t = DioWorldHomeText.line(covered, v).text
            assertEquals("$v: $t", "No situations to show.", t)
        }
        val partial = world(listOf(area("PERSONAL", cov = DioCoverage.PARTIAL)))
        assertEquals("No situations to show.", DioWorldHomeText.line(partial, VisibilityState.OBSERVING).text)
        assertEquals("No situations to show.", DioWorldHomeText.line(world(emptyList()), VisibilityState.OBSERVING).text)
    }

    @Test fun kindsLine_ordersByCountThenType_andCapsAtThree() {
        val open = listOf(DioSituationType.PAYMENT, DioSituationType.PAYMENT, DioSituationType.DELIVERY, DioSituationType.CONVERSATION,
            DioSituationType.RIDE, DioSituationType.OTHER).mapIndexed { i, t -> sit("$i", DioGrammar.HAPPENING, type = t) }
        assertEquals("Payments, deliveries, rides and more.", DioWorldHomeText.kinds(open))
        assertNull("OTHER has no honest noun", DioWorldHomeText.kinds(listOf(sit("x", DioGrammar.HAPPENING, type = DioSituationType.OTHER))))
        assertEquals("Bills.", DioWorldHomeText.kinds(listOf(sit("b", DioGrammar.NEEDS_ME, type = DioSituationType.BILL))))
    }

    @Test fun awayEntry_onlyWithALastLookedAndRealChanges() {
        val a = listOf(area("PERSONAL"))
        assertNull(DioWorldHomeText.awayEntry(world(a, lastLooked = null)))
        assertNull(DioWorldHomeText.awayEntry(world(a, lastLooked = now - hour)))
        val w = world(a, changes = listOf(change("1", DioChangeType.SETTLED, now - 10), change("2", DioChangeType.PROGRESSED, now - 20)), lastLooked = now - hour)
        assertEquals("2 things changed while you were away.", DioWorldHomeText.awayEntry(w))
    }

    /** A18 / D-8 first-day rule: the away page claims the whole period only when Riyo was already watching at lastLooked. */
    @Test fun awayFirstDayRule_beforeWatchingUnknownAfterAndBoundary() {
        val ll = now - 5 * hour
        fun cov(since: Long?) = DioAwayText.coverage(ll, now, emptyList(), VisibilityState.OBSERVING, 7, since)
        val before = cov(ll + hour)                       // Riyo began watching after the user left Dio
        assertFalse(before.full); assertTrue(before.beforeWatching)
        assertEquals("No changes to show.", DioAwayText.headline(0, before))
        assertNull(DioAwayText.quietLine(3, before))
        val unknown = cov(null)
        assertFalse(unknown.full); assertEquals("No changes to show.", DioAwayText.headline(0, unknown)); assertNull(DioAwayText.quietLine(3, unknown))
        assertFalse(cov(0L).full)
        val after = cov(ll - hour)
        assertTrue(after.full); assertEquals("Nothing changed while you were away.", DioAwayText.headline(0, after)); assertEquals(DioAwayText.QUIET, DioAwayText.quietLine(3, after))
        assertTrue("boundary: watching since exactly lastLooked is covered", cov(ll).full)
        assertFalse("boundary: one millisecond later is not", cov(ll + 1).full)
    }

    // ------------------------------------------------------------------ while you were away

    @Test fun quietLine_onlyWhenTheWholeAwayPeriodWasObserved() {
        val ll = now - 5 * hour
        val full = DioAwayText.coverage(ll, now, emptyList(), VisibilityState.OBSERVING, 7, ll - hour)
        assertTrue(full.full)
        assertEquals(DioAwayText.QUIET, DioAwayText.quietLine(3, full))
        assertNull("nothing changed: the headline says so, no 'else'", DioAwayText.quietLine(0, full))

        val gap = DioAwayText.coverage(ll, now, listOf((now - 3 * hour)..(now - 2 * hour)), VisibilityState.OBSERVING, 7, ll - hour)
        assertFalse(gap.full); assertEquals(1, gap.gaps.size)
        assertNull(DioAwayText.quietLine(3, gap))

        val before = DioAwayText.coverage(ll, now, listOf((now - 9 * hour)..(now - 6 * hour)), VisibilityState.OBSERVING, 7, ll - hour)
        assertTrue("a gap before lastLooked is not in the away period", before.full)

        listOf(VisibilityState.PAUSED, VisibilityState.NO_ACCESS, VisibilityState.DISCONNECTED, VisibilityState.UNKNOWN, null).forEach { v ->
            val c = DioAwayText.coverage(ll, now, emptyList(), v, 7, ll - hour)
            assertNull("$v", DioAwayText.quietLine(3, c))
            assertEquals("Riyo recorded no changes while you were away.", DioAwayText.headline(0, c))
        }
        val old = DioAwayText.coverage(now - 10 * day, now, emptyList(), VisibilityState.OBSERVING, 7, now - 11 * day)
        assertTrue(old.beyondRetention); assertNull(DioAwayText.quietLine(3, old))
        assertTrue(DioAwayText.limits(old, 7).single().contains("7 days"))
        assertEquals("Nothing changed while you were away.", DioAwayText.headline(0, full))
        assertEquals("1 thing changed while you were away.", DioAwayText.headline(1, gap))
    }

    @Test fun awayGroups_fixedOrder_newestFirst_emptyGroupsDropped_onlyNeedsMeMarked() {
        val ch = listOf(change("s1", DioChangeType.SETTLED, now - 50), change("p1", DioChangeType.PROGRESSED, now - 40),
            change("n1", DioChangeType.NEEDS_YOU, now - 30), change("p2", DioChangeType.PROGRESSED, now - 10))
        val g = DioAwayText.groups(ch)
        assertEquals(listOf(DioChangeType.NEEDS_YOU, DioChangeType.PROGRESSED, DioChangeType.SETTLED), g.map { it.type })
        assertEquals(listOf("Needs me", "Progressed", "Settled"), g.map { it.title })
        assertEquals(listOf("p2", "p1"), g[1].changes.map { it.situationId })
        assertEquals(listOf(true, false, false), g.map { it.prototype })
        assertEquals("every change is in exactly one group", ch.size, g.sumOf { it.changes.size })
        assertTrue(DioAwayText.groups(emptyList()).isEmpty())
    }

    @Test fun greetingFollowsTheLocalHour() {
        fun at(h: Int) = LocalDate.of(2026, 10, 16).atTime(h, 5).atZone(zone).toInstant().toEpochMilli()
        assertEquals("Good morning.", DioAwayText.greeting(at(8), zone))
        assertEquals("Good afternoon.", DioAwayText.greeting(at(14), zone))
        assertEquals("Good evening.", DioAwayText.greeting(at(20), zone))
        assertEquals("Good evening.", DioAwayText.greeting(at(2), zone))
    }

    @Test fun sinceArgumentAndAnchor() {
        assertNull(DioWorldRoutes.parseSince(null))
        assertEquals(DioWorldRoutes.Since.None, DioWorldRoutes.parseSince("none"))
        assertEquals(DioWorldRoutes.Since.At(123L), DioWorldRoutes.parseSince("123"))
        assertNull(DioWorldRoutes.parseSince("x"))
        assertEquals(5L, DioWorldAnchor.effective(5L))
        DioWorldAnchor.record(null)
        assertNull("the home showed no lastLooked: the stored one (just written on leaving) is not used", DioWorldAnchor.effective(5L))
        DioWorldAnchor.record(3L)
        assertEquals(3L, DioWorldAnchor.effective(9L))
    }

    // ------------------------------------------------------------------ area

    @Test fun areaView_partitionsByGrammar_unknownNeverNeedsMe() {
        val sits = listOf(sit("n", DioGrammar.NEEDS_ME), sit("h", DioGrammar.HAPPENING, type = DioSituationType.TRAVEL_BOOKING,
            stages = listOf(DioStage("Booked", true, false, now - day), DioStage("Boarding", false, false, null))),
            sit("u", DioGrammar.UNKNOWN, type = DioSituationType.OTHER), sit("s", DioGrammar.SETTLED), sit("w", DioGrammar.HAPPENING, area = "WORK"))
        val w = world(listOf(area("PERSONAL", needs = 1, hap = 1, settled = 1), area("WORK", hap = 1)), sits,
            changes = listOf(change("n", DioChangeType.NEEDS_YOU, now - 5), change("w", DioChangeType.PROGRESSED, now - 6, "WORK")), lastLooked = now - hour)
        val v = DioAreaText.view(w, "PERSONAL")
        assertEquals(listOf("n"), v.needsMe.map { it.id }); assertEquals(listOf("h"), v.happening.map { it.id })
        assertEquals(listOf("u"), v.unknown.map { it.id }); assertEquals(listOf("s"), v.settled.map { it.id })
        assertEquals("h", v.lead?.id)
        assertEquals(listOf("n"), v.changes.map { it.situationId })
        assertEquals(3, v.count(AreaFilter.SITUATIONS)); assertEquals(1, v.count(AreaFilter.ARCHIVE)); assertEquals(1, v.count(AreaFilter.APPS))
        assertEquals("1 in Needs me · 1 happening · 1 not sure yet · 1 settled recently", DioAreaText.summary(v))
        assertEquals("No open or recently settled situations here.", DioAreaText.summary(DioAreaText.view(w, "NEWS")))
    }

    @Test fun conversationLine_fromRealCounts_andHedgedLineOnlyForConversations() {
        val sits = listOf(sit("1", DioGrammar.HAPPENING), sit("2", DioGrammar.HAPPENING), sit("3", DioGrammar.SETTLED),
            sit("4", DioGrammar.HAPPENING, type = DioSituationType.PAYMENT, interp = "Your payment: done."))
        val v = DioAreaText.view(world(listOf(area("PERSONAL")), sits), "PERSONAL")
        assertEquals("2 conversations · None in Needs me", DioAreaText.conversationLine(v))
        val v2 = DioAreaText.view(world(listOf(area("PERSONAL")), listOf(sit("1", DioGrammar.NEEDS_ME))), "PERSONAL")
        assertEquals("1 conversation · 1 in Needs me", DioAreaText.conversationLine(v2))
        assertNull(DioAreaText.conversationLine(DioAreaText.view(world(listOf(area("SHOPPING"))), "SHOPPING")))
        assertNull(DioAreaText.hedgedLine(sits[3]))
        assertEquals("Appears to be trying to reach you", DioAreaText.hedgedLine(sit("c", DioGrammar.NEEDS_ME, interp = "Appears to be trying to reach you")))
    }

    @Test fun areaChangesEmptyLine_isHonestAboutFirstVisitAndCoverage() {
        assertEquals(DioAreaText.FIRST_VISIT_CHANGES, DioAreaText.changesEmpty(null, DioCoverage.COVERED))
        assertEquals(DioAreaText.NO_CHANGES, DioAreaText.changesEmpty(now, DioCoverage.COVERED))
        assertEquals(DioAreaText.NO_CHANGES_UNSEEN, DioAreaText.changesEmpty(now, DioCoverage.PARTIAL))
        assertEquals(DioAreaText.NO_CHANGES_UNSEEN, DioAreaText.changesEmpty(now, null))
    }

    // ------------------------------------------------------------------ parity with the real model

    private var nextId = 81_000L
    private fun RiyoNotification.uniq() = copy(id = nextId++)
    private val amazon = "in.amazon.mShop.android.shopping"
    private fun amazon(title: String, text: String, minutesAgo: Long) = Msg.run(Msg.app(amazon, "Amazon", title, text, minutesAgo)).uniq()
    private fun dm(from: String, minutesAgo: Long, text: String, codes: Set<Reason> = emptySet()) =
        Fixtures.note(level = PriorityLevel.IMPORTANT, space = Category.PERSONAL, minutesAgo = minutesAgo, title = from, text = text, app = "WhatsApp",
            pkg = Msg.WHATSAPP, sender = from).copy(reasonCodes = codes).uniq()
    private fun fraud(minutesAgo: Long) = Fixtures.note(level = PriorityLevel.CRITICAL, title = "Bank", text = "Suspicious transaction on card 4421",
        minutesAgo = minutesAgo, event = Fixtures.event(EventType.SUSPICIOUS)).uniq()

    private fun realWorld(lastLooked: Long?): DioWorld {
        val all = listOf(amazon("Shipped", "Order #402-5551234-7654321 has been shipped", 2 * 24 * 60),
            amazon("Arriving today", "Your package is out for delivery. Order #402-5551234-7654321", 30),
            amazon("Shipped", "Order #402-5559999-1111111 has been shipped", 26 * 60),
            amazon("Delivered", "Your package was delivered. Order #402-5559999-1111111", 15),
            fraud(10), dm("Asha", 5, "can you call me", setOf(Reason.REACH_OUT_ASK)), dm("Ravi", 40, "see you"))
        val s = DioSource(all, SpaceCatalog.EMPTY, now, listOf(Msg.prioritizePerson("Asha")), RiyoSettings(), emptyMap(), zone)
        return DioWorldModel.of(s, now, zone, lastLooked, DioObservation(VisibilityState.OBSERVING, emptyList(), 1L))
    }

    @Test fun areaGrouping_matchesTheModelsAreaCounts_forEveryArea() {
        val w = realWorld(now - 3 * hour)
        assertTrue("fixture has situations", w.situations.isNotEmpty())
        w.areas.forEach { a ->
            val v = DioAreaText.view(w, a.areaId)
            assertEquals("needs ${a.areaId}", a.needsMeCount, v.needsMe.size)
            assertEquals("happening ${a.areaId}", a.happening, v.happening.size)
            assertEquals("settled ${a.areaId}", a.settledRecentCount, v.settled.size)
            assertTrue(v.needsMe.none { it.grammar == DioGrammar.UNKNOWN })
        }
        assertEquals("every situation lands in exactly one area view", w.situations.size,
            w.areas.sumOf { DioAreaText.view(w, it.areaId).let { v -> v.open.size + v.settled.size } })
        // Away groups partition exactly the model's changesSince.
        assertEquals(w.changesSince.size, DioAwayText.groups(w.changesSince).sumOf { it.changes.size })
    }

    // ------------------------------------------------------------------ banned words

    @Test fun noWorldSurfaceCopyUsesBannedWords() {
        val w = realWorld(now - 3 * hour)
        val copy = mutableListOf(
            DioWorldHomeText.TITLE, DioWorldHomeText.TAGLINE, DioWorldHomeText.LOADING, DioWorldHomeText.TOUCH,
            DioAwayText.ENTER, DioAwayText.FIRST_VISIT, DioAwayText.FIRST_VISIT_DETAIL,
            DioAreaText.NOT_FOUND, DioAreaText.EMPTY_OPEN, DioAreaText.EMPTY_ARCHIVE, DioAreaText.EMPTY_APPS,
            DioAreaText.FIRST_VISIT_CHANGES, DioAreaText.NO_CHANGES, DioAreaText.NO_CHANGES_UNSEEN,
        )
        copy += AreaFilter.entries.map { it.label }
        copy += DioChangeType.entries.map(DioAwayText::groupTitle)
        listOf(VisibilityState.OBSERVING, VisibilityState.PAUSED, null).forEach { v ->
            DioWorldHomeText.line(w, v).let { copy += it.text; it.detail?.let(copy::add) }
        }
        val cov = DioAwayText.coverage(now - 20 * day, now, listOf((now - 2 * hour)..(now - hour)), VisibilityState.UNKNOWN, 7)
        copy += DioAwayText.limits(cov, 7)
        copy += listOf(0, 1, 4).map { DioAwayText.headline(it, cov) } + DioAwayText.headline(0, AwayCoverage.FULL)
        w.areas.forEach { a -> DioAreaText.view(w, a.areaId).let { v -> copy += DioAreaText.summary(v); DioAreaText.conversationLine(v)?.let(copy::add) } }
        w.situations.mapNotNull(DioAreaText::hedgedLine).forEach(copy::add)
        copy.forEach { assertFalse(it, WORLD_BANNED.containsMatchIn(it)) }
        // "quiet" appears in exactly one string, and only behind the full-coverage gate.
        assertEquals(listOf(DioAwayText.QUIET), (copy + DioAwayText.QUIET).filter { it.contains("quiet", ignoreCase = true) })
    }
}
