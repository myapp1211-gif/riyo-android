package com.riyo.app.ui.dio.freeze.screens.record

import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.Fixtures.DAY
import com.riyo.app.domain.Fixtures.HOUR
import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.world.DioAreaSummary
import com.riyo.app.domain.engine.dio.world.DioChange
import com.riyo.app.domain.engine.dio.world.DioChangeType
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioObservation
import com.riyo.app.domain.engine.dio.world.DioSituation
import com.riyo.app.domain.engine.dio.world.DioSituationType
import com.riyo.app.domain.engine.dio.world.DioWorld
import com.riyo.app.domain.engine.dio.world.DioWorldModel
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.ui.dio.DioSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * DIO freeze wave 2, RECORD stream: Changes (window = model's changesSince, day grouping, type filter, honest empty by
 * coverage), Archive (settled within retention, grouping), Search (deterministic word-prefix matching, intent mapping,
 * never message text) and wording. Synthetic data only.
 */
class DioRecordLogicTest {
    private var nextId = 90_000L
    private fun RiyoNotification.uniq() = copy(id = nextId++)
    private val today: LocalDate = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    private fun endOf(day: LocalDate): Long = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1

    // ------------------------------------------------------------------------------------------------ real-model fixture

    private val amazon = "in.amazon.mShop.android.shopping"
    private val indigo = "in.goindigo.android"
    private fun amazon(title: String, text: String, minutesAgo: Long) = Msg.run(Msg.app(amazon, "Amazon", title, text, minutesAgo)).uniq()
    private fun flight(title: String, text: String, minutesAgo: Long) = Msg.run(Msg.app(indigo, "IndiGo", title, text, minutesAgo)).uniq()
    private fun dm(from: String, minutesAgo: Long, text: String, codes: Set<Reason> = emptySet()) =
        Fixtures.note(level = PriorityLevel.IMPORTANT, space = Category.PERSONAL, minutesAgo = minutesAgo, title = from, text = text, app = "WhatsApp",
            pkg = Msg.WHATSAPP, sender = from).copy(reasonCodes = codes).uniq()

    private fun realSource(): DioSource {
        val all = listOf(
            amazon("Shipped", "Order #402-5551234-7654321 has been shipped", 2 * 24 * 60),
            amazon("Arriving today", "Your package is out for delivery. Order #402-5551234-7654321", 30),
            flight("Booking confirmed", "PNR K7LM2Q, 6E 2134 BLR to DEL", 2 * 24 * 60),
            flight("Gate changed", "6E 2134 now departs from gate 14", 20),
            Fixtures.note(level = PriorityLevel.CRITICAL, title = "Bank", text = "Suspicious transaction on card 4421", minutesAgo = 10,
                event = Fixtures.event(EventType.SUSPICIOUS)).uniq(),
            Fixtures.note(title = "Electricity bill", text = "Electricity bill of Rs 1200 due", pkg = "com.synthetic.power", app = "PowerCo",
                event = Fixtures.event(EventType.BILL_DUE, amount = 1200.0, dueAt = endOf(today)), minutesAgo = 120).uniq(),
            dm("Asha", 5, "can you zebrafinch me", setOf(Reason.REACH_OUT_ASK)),
            dm("Ravi", 48 * 60 + 30, "see you"),
            amazon("Shipped", "Order #402-5559999-1111111 has been shipped", 26 * 60),
            amazon("Delivered", "Your package was delivered. Order #402-5559999-1111111", 15),
        )
        return DioSource(all, SpaceCatalog.EMPTY, now, listOf(Msg.prioritizePerson("Asha")), RiyoSettings(), emptyMap(), zone)
    }

    private val observing = DioObservation(VisibilityState.OBSERVING, emptyList(), 1L)

    // ------------------------------------------------------------------------------------------------ synthetic builders

    private fun change(id: String, type: DioChangeType, at: Long) = DioChange(id, type, "Title $id", "Line $id", at, "SHOPPING")

    private fun sit(
        id: String, g: DioGrammar, type: DioSituationType = DioSituationType.DELIVERY, title: String = "Package delivery",
        status: String = "Out for delivery", src: List<String> = listOf("Amazon"), updated: Long = now - HOUR, area: String = "SHOPPING",
    ) = DioSituation(id, title, type, area, "ACTIVE", g, status, null, src, 1, updated - HOUR, updated, null, null, 1f,
        DioCoverage.COVERED, emptyList(), emptyList(), "Interpretation zebrafinch")

    private fun world(vararg s: DioSituation, areas: List<DioAreaSummary> = emptyList()) = DioWorld(areas, s.toList(), emptyList(), null, emptyList())

    // ================================================================================================ Changes

    @Test fun oneModelRunEqualsTheModelAskedWithEachLastLookedOrPeriodStart() {
        val s = realSource()
        val retained = DioWorldModel.of(s, now, zone, DioRecordChanges.RETAINED, observing).changesSince
        assertTrue("fixture has changes", retained.size >= 4)
        val starts = listOf(now - 10 * MIN, now - 25 * MIN, now - HOUR, now - DAY, now - 7 * DAY, now - 3 * HOUR)
        starts.forEach { from ->
            val asked = DioWorldModel.of(s, now, zone, from, observing).changesSince
            // A situation appears once in the record: the window is the model's list with one row per situation (the latest).
            assertEquals("lastLooked = $from", com.riyo.app.ui.dio.freeze.dioDistinctChanges(asked), DioRecordChanges.window(retained, from, now))
        }
        // and through the view, for each scope
        val ll = now - 25 * MIN
        DioChangeScope.entries.forEach { sc ->
            val v = DioRecordChanges.view(retained, sc, DioChangeFilter.ALL, ll, now, zone, VisibilityState.OBSERVING, emptyList(), 7, 1L)
            assertEquals(sc.name, com.riyo.app.ui.dio.freeze.dioDistinctChanges(DioWorldModel.of(s, now, zone, v.from, observing).changesSince), v.inWindow)
        }
    }

    @Test fun changesGroupByDay_newestFirst_todayYesterdayEarlierThisWeekEarlier() {
        val startOfToday = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val list = listOf(
            change("a", DioChangeType.PROGRESSED, now - 5 * MIN),
            change("b", DioChangeType.SETTLED, startOfToday + MIN),
            change("c", DioChangeType.CHANGED, startOfToday - HOUR),          // yesterday
            change("d", DioChangeType.NEEDS_YOU, startOfToday - 3 * DAY),     // earlier this week
            change("e", DioChangeType.SETTLED, startOfToday - 9 * DAY),       // earlier
        )
        val groups = DioRecordChanges.group(DioRecordChanges.window(list.shuffled(java.util.Random(4)), 0L, now), now, zone)
        assertEquals(listOf("Today", "Yesterday", "Earlier this week", "Earlier"), groups.map { it.label })
        assertEquals(listOf("a", "b"), groups[0].changes.map { it.situationId })
        assertEquals(listOf("c", "d", "e"), groups.drop(1).map { it.changes.single().situationId })
    }

    @Test fun changeFilter_countsAndNarrows_andWindowExcludesFutureAndBoundary() {
        val list = listOf(
            change("a", DioChangeType.PROGRESSED, now - 5 * MIN), change("b", DioChangeType.NEEDS_YOU, now - 10 * MIN),
            change("c", DioChangeType.NEEDS_YOU, now - 20 * MIN), change("f", DioChangeType.SETTLED, now + MIN),
            change("x", DioChangeType.CHANGED, now - HOUR),
        )
        val v = DioRecordChanges.view(list, DioChangeScope.SINCE, DioChangeFilter.NEEDS, now - HOUR, now, zone, VisibilityState.OBSERVING, emptyList(), 7, 1L)
        assertEquals("future and exactly-at-lastLooked excluded", listOf("a", "b", "c"), v.inWindow.map { it.situationId })
        assertEquals(3, v.count(DioChangeFilter.ALL))
        assertEquals(2, v.count(DioChangeFilter.NEEDS))
        assertEquals(0, v.count(DioChangeFilter.CHANGED))
        assertEquals(listOf("b", "c"), v.groups.flatMap { it.changes }.map { it.situationId })
        assertTrue(v.groups.flatMap { it.changes }.all { it.type == DioChangeType.NEEDS_YOU })
    }

    @Test fun sinceWithoutLastLooked_fallsBackToTheLast24Hours() {
        assertEquals(DioChangeScope.TODAY, DioRecordChanges.defaultScope(null))
        assertEquals(DioChangeScope.SINCE, DioRecordChanges.defaultScope(now - HOUR))
        val v = DioRecordChanges.view(emptyList(), DioChangeScope.SINCE, DioChangeFilter.ALL, null, now, zone, VisibilityState.OBSERVING, emptyList(), 7, 1L)
        assertEquals(DioChangeScope.TODAY, v.scope)
        assertEquals(now - DAY, v.from)
    }

    @Test fun emptyLine_saysNothingChangedOnlyWhenTheWindowWasFullyObserved() {
        fun v(state: VisibilityState?, gaps: List<LongRange>?, filter: DioChangeFilter = DioChangeFilter.ALL, list: List<DioChange> = emptyList()) =
            DioRecordChanges.view(list, DioChangeScope.SINCE, filter, now - 2 * HOUR, now, zone, state, gaps, 7, 1L)

        val covered = v(VisibilityState.OBSERVING, emptyList())
        assertEquals(DioCoverage.COVERED, covered.coverage)
        assertEquals("Nothing changed since you last looked.", DioRecordChanges.emptyLine(covered, VisibilityState.OBSERVING))

        val gap = (now - HOUR)..(now - 30 * MIN)
        val cases = listOf(
            v(VisibilityState.OBSERVING, listOf(gap)) to DioCoverage.PARTIAL,          // a gap in the window
            v(VisibilityState.OBSERVING, null) to DioCoverage.PARTIAL,                 // gaps could not be read
            v(null, emptyList()) to DioCoverage.PARTIAL,                               // state unknown to the screen
            v(VisibilityState.UNKNOWN, emptyList()) to DioCoverage.PARTIAL,
            v(VisibilityState.PAUSED, emptyList()) to DioCoverage.NOT_OBSERVED,
            v(VisibilityState.NO_ACCESS, emptyList()) to DioCoverage.NOT_OBSERVED,
            v(VisibilityState.DISCONNECTED, emptyList()) to DioCoverage.NOT_OBSERVED,
        )
        cases.forEach { (view, expected) ->
            assertEquals(expected, view.coverage)
            val line = DioRecordChanges.emptyLine(view, VisibilityState.PAUSED.takeIf { expected == DioCoverage.NOT_OBSERVED })
            assertFalse("never claims nothing changed when not fully observed: $line", line.startsWith("Nothing changed"))
            assertTrue(line, line == "No changes to show." || line == "No change of this kind to show." || line.contains("can't tell"))
        }
        assertEquals(listOf(gap), v(VisibilityState.OBSERVING, listOf(gap, (now - 5 * HOUR)..(now - 4 * HOUR))).gaps)

        // A gap that ended before the window does not make it partial.
        assertEquals(DioCoverage.COVERED, v(VisibilityState.OBSERVING, listOf((now - 5 * HOUR)..(now - 4 * HOUR))).coverage)

        // Filtered empty: says "no change of this kind", never "nothing changed".
        val f = v(VisibilityState.OBSERVING, emptyList(), DioChangeFilter.CHANGED, listOf(change("a", DioChangeType.SETTLED, now - MIN)))
        assertTrue(f.isEmpty)
        assertEquals("No change of this kind since you last looked.", DioRecordChanges.emptyLine(f, VisibilityState.OBSERVING))
    }

    @Test fun weekViewSaysWhenRetentionIsShorterThanSevenDays() {
        assertTrue(DioRecordChanges.view(emptyList(), DioChangeScope.WEEK, DioChangeFilter.ALL, null, now, zone, null, null, 3).limitedByRetention)
        assertFalse(DioRecordChanges.view(emptyList(), DioChangeScope.WEEK, DioChangeFilter.ALL, null, now, zone, null, null, 7).limitedByRetention)
        assertFalse(DioRecordChanges.view(emptyList(), DioChangeScope.TODAY, DioChangeFilter.ALL, null, now, zone, null, null, 3).limitedByRetention)
    }

    // ================================================================================================ Archive

    @Test fun archive_onlySettled_withinRetention_newestFirst() {
        val w = world(
            sit("s1", DioGrammar.SETTLED, updated = now - HOUR),
            sit("s2", DioGrammar.SETTLED, updated = now - 6 * DAY),
            sit("old", DioGrammar.SETTLED, updated = now - 8 * DAY),          // outside a 7-day retention
            sit("future", DioGrammar.SETTLED, updated = now + HOUR),
            sit("h", DioGrammar.HAPPENING), sit("n", DioGrammar.NEEDS_ME), sit("u", DioGrammar.UNKNOWN),
        )
        assertEquals(listOf("s1", "s2"), DioRecordArchive.settled(w, now, 7).map { it.id })
        assertEquals(listOf("s1"), DioRecordArchive.settled(w, now, 1).map { it.id })
        assertEquals(listOf("s1", "s2", "old"), DioRecordArchive.settled(w, now, 30).map { it.id })
        assertEquals("retention clamps to 30", DioRecordArchive.settled(w, now, 30), DioRecordArchive.settled(w, now, 365))
    }

    @Test fun archiveGrouping_allAppsAreasDates() {
        // now = 30 Sep 2026 10:00 IST
        val w = world(
            sit("a", DioGrammar.SETTLED, updated = now - HOUR, src = listOf("Amazon"), area = "SHOPPING"),
            sit("b", DioGrammar.SETTLED, updated = now - 2 * DAY, src = listOf("Uber"), area = "TRAVEL_DELIVERY", type = DioSituationType.RIDE),
            sit("c", DioGrammar.SETTLED, updated = now - 10 * DAY, src = listOf("Amazon"), area = "SHOPPING"),
            sit("d", DioGrammar.SETTLED, updated = now - 2 * DAY - HOUR, src = emptyList(), area = "OTHER"),
            sit("e", DioGrammar.SETTLED, updated = now - 35 * DAY, src = listOf("Bank"), area = "FINANCE"),     // August → retention 30 drops it
            areas = listOf(DioAreaSummary("SHOPPING", "Shopping", 0, 0, 2, 0f, DioCoverage.COVERED), DioAreaSummary("TRAVEL_DELIVERY", "Travel", 0, 0, 1, 0f, DioCoverage.COVERED)),
        )
        val all = DioRecordArchive.view(w, DioArchiveFilter.ALL, now, zone, 30, { it }, VisibilityState.OBSERVING, emptyList(), 1L)
        assertEquals(listOf("This week", "Earlier this month"), all.groups.map { it.label })
        assertEquals(listOf("a", "b", "d"), all.groups[0].items.map { it.id })
        assertEquals(DioCoverage.COVERED, all.coverage)

        val earlySep = now + 0 // a month-name bucket: look from 3 Oct, so 20 Sep is "September"
        val oct3 = java.time.ZonedDateTime.of(2026, 10, 3, 10, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("September", DioRecordArchive.periodLabel(DioRecordArchive.periodKey(earlySep - 10 * DAY, oct3, zone), earlySep - 10 * DAY, zone))

        val apps = DioRecordArchive.view(w, DioArchiveFilter.APPS, now, zone, 30, { "L:$it" }, VisibilityState.OBSERVING, emptyList(), 1L)
        assertEquals(listOf("L:Amazon", "L:Uber", DioRecordArchive.UNKNOWN_SOURCE), apps.groups.map { it.label })
        assertEquals(listOf("a", "c"), apps.groups[0].items.map { it.id })

        val areas = DioRecordArchive.view(w, DioArchiveFilter.AREAS, now, zone, 30, { it }, VisibilityState.OBSERVING, emptyList(), 1L)
        assertEquals(listOf("Shopping", "Travel", "OTHER"), areas.groups.map { it.label })

        val dates = DioRecordArchive.view(w, DioArchiveFilter.DATES, now, zone, 30, { it }, VisibilityState.OBSERVING, emptyList(), 1L)
        assertEquals(listOf("Today", "Mon 28 Sep", "Sun 20 Sep"), dates.groups.map { it.label })
        assertEquals(listOf("b", "d"), dates.groups[1].items.map { it.id })

        // Every grouping shows the same items exactly once.
        listOf(all, apps, areas, dates).forEach { v -> assertEquals(v.items.map { it.id }.sorted(), v.groups.flatMap { g -> g.items.map { it.id } }.sorted()) }
    }

    @Test fun archiveEmptyLineAndRetentionWording() {
        val empty = world()
        val covered = DioRecordArchive.view(empty, DioArchiveFilter.ALL, now, zone, 7, { it }, VisibilityState.OBSERVING, emptyList(), 1L)
        assertEquals("Nothing has settled within what Riyo keeps.", DioRecordArchive.emptyLine(covered, VisibilityState.OBSERVING))
        val firstDay = DioRecordArchive.view(empty, DioArchiveFilter.ALL, now, zone, 7, { it }, VisibilityState.OBSERVING, emptyList(), now - HOUR)
        assertEquals("D-8: began watching after the window start", DioCoverage.PARTIAL, firstDay.coverage)
        val partial = DioRecordArchive.view(empty, DioArchiveFilter.ALL, now, zone, 7, { it }, VisibilityState.OBSERVING, listOf((now - 3 * DAY)..(now - 2 * DAY)), 1L)
        assertEquals(DioCoverage.PARTIAL, partial.coverage)
        assertEquals("Nothing settled to show.", DioRecordArchive.emptyLine(partial, VisibilityState.OBSERVING))
        val gapBeforeRetention = DioRecordArchive.view(empty, DioArchiveFilter.ALL, now, zone, 7, { it }, VisibilityState.OBSERVING, listOf((now - 9 * DAY)..(now - 8 * DAY)), 1L)
        assertEquals(DioCoverage.COVERED, gapBeforeRetention.coverage)
        assertTrue(DioRecordArchive.retentionLine(7).startsWith("Riyo keeps notifications for 7 days, then deletes them automatically."))
        assertTrue(DioRecordArchive.retentionLine(1).startsWith("Riyo keeps notifications for 1 day,"))
        assertTrue(DioRecordArchive.retentionLine(90).startsWith("Riyo keeps notifications for 30 days"))
    }

    @Test fun archiveFromTheRealModel_isTheModelsSettledSet() {
        val w = DioWorldModel.of(realSource(), now, zone, null, observing)
        val settled = DioRecordArchive.settled(w, now, 7)
        assertTrue("delivered parcel / expired conversation settled", settled.isNotEmpty())
        assertEquals(w.situations.filter { it.grammar == DioGrammar.SETTLED }.map { it.id }.toSet(), settled.map { it.id }.toSet())
    }

    // ================================================================================================ Search

    private val searchWorld = world(
        sit("n1", DioGrammar.NEEDS_ME, DioSituationType.BILL, "Electricity bill", "Due today", listOf("PowerCo"), now - 2 * HOUR, "FINANCE"),
        sit("h1", DioGrammar.HAPPENING, DioSituationType.DELIVERY, "Package delivery", "Out for delivery", listOf("Amazon"), now - 30 * MIN),
        sit("h2", DioGrammar.HAPPENING, DioSituationType.TRAVEL_BOOKING, "Trip", "Gate changed", listOf("IndiGo"), now - 20 * MIN, "TRAVEL_DELIVERY"),
        sit("h3", DioGrammar.HAPPENING, DioSituationType.RIDE, "Ride", "Driver assigned", listOf("Uber"), now - 5 * MIN, "TRAVEL_DELIVERY"),
        sit("s1", DioGrammar.SETTLED, DioSituationType.FLIGHT, "Flight", "Departed", listOf("IndiGo"), now - DAY, "TRAVEL_DELIVERY"),
        sit("c1", DioGrammar.NEEDS_ME, DioSituationType.CONVERSATION, "Asha", "Appears to be trying to reach you", listOf("WhatsApp"), now - 5 * MIN, "PERSONAL"),
        sit("u1", DioGrammar.UNKNOWN, DioSituationType.OTHER, "Something from Foo", "Not sure yet", listOf("Foo"), now - 3 * HOUR, "OTHER"),
    )
    private fun ids(v: DioSearchView) = v.groups.flatMap { g -> g.second.map { it.id } }

    @Test fun search_isDeterministicWordPrefixMatching() {
        fun q(text: String, chip: DioSearchChip = DioSearchChip.ALL) = DioRecordSearch.view(searchWorld, text, chip, null, { it })
        assertEquals(listOf("h1"), ids(q("out deliv")))
        assertEquals(listOf("h1"), ids(q("  PACKAGE  ")))
        assertEquals("substring inside a word never matches", emptyList<String>(), ids(q("elivery")))
        assertEquals("app label", listOf("h2", "s1"), ids(q("indigo")))
        assertEquals("every word must match", emptyList<String>(), ids(q("indigo bill")))
        assertFalse("blank query lists nothing", q("   ").searching)
        assertEquals(emptyList<String>(), ids(q("")))
        // grammar order: Needs me, Happening, Not sure yet, Settled; newest first inside.
        val many = DioRecordSearch.view(searchWorld, "", DioSearchChip.ALL, DioSearchFocus("x", "grammar:HAPPENING"), { it })
        assertEquals(listOf("h3", "h2", "h1"), ids(many))
        // Same input, same output, every time (and independent of input order).
        val shuffled = searchWorld.copy(situations = searchWorld.situations.shuffled(java.util.Random(9)))
        repeat(3) { assertEquals(q("e"), DioRecordSearch.view(searchWorld, "e", DioSearchChip.ALL, null, { it })) }
        assertEquals(ids(q("e")), ids(DioRecordSearch.view(shuffled, "e", DioSearchChip.ALL, null, { it })))
        assertEquals(q("e").intents, DioRecordSearch.view(shuffled, "e", DioSearchChip.ALL, null, { it }).intents)
    }

    @Test fun intentMapping_phrasesChipsAndTargets() {
        val phrases = DioRecordSearch.phrases(searchWorld)
        assertEquals(listOf(DioRecordSearch.NEEDS_PHRASE, DioRecordSearch.TRAVEL_PHRASE), phrases.map { it.label })
        assertEquals(listOf(2, 2), phrases.map { it.count })

        val needs = DioRecordSearch.view(searchWorld, "", DioSearchChip.ALL, DioSearchFocus(DioRecordSearch.NEEDS_PHRASE, DioRecordSearch.T_NEEDS), { it })
        assertEquals(setOf("n1", "c1"), ids(needs).toSet())
        assertTrue("needs list never holds UNKNOWN", needs.groups.all { it.first == DioGrammar.NEEDS_ME })
        val travel = DioRecordSearch.view(searchWorld, "", DioSearchChip.ALL, DioSearchFocus(DioRecordSearch.TRAVEL_PHRASE, DioRecordSearch.T_TRAVEL), { it })
        assertEquals("travel HAPPENING only (settled flight excluded)", listOf("h3", "h2"), ids(travel))

        // Chips map to DioSituationType groups.
        fun chip(c: DioSearchChip) = searchWorld.situations.filter(c::accepts).map { it.id }.toSet()
        assertEquals(setOf("c1"), chip(DioSearchChip.CONVERSATIONS))
        assertEquals(setOf("h1"), chip(DioSearchChip.ORDERS))
        assertEquals(setOf("n1"), chip(DioSearchChip.PAYMENTS))
        assertEquals(setOf("h2", "h3", "s1"), chip(DioSearchChip.TRAVEL))
        assertEquals(searchWorld.situations.map { it.id }.toSet(), chip(DioSearchChip.ALL))
        assertEquals(listOf("s1"), ids(DioRecordSearch.view(searchWorld, "indigo", DioSearchChip.TRAVEL, null, { it }).let { v ->
            v.copy(groups = v.groups.filter { it.first == DioGrammar.SETTLED }) }))
        // Every type sits in at most one chip.
        DioSituationType.entries.forEach { t -> assertTrue(t.name, DioSearchChip.entries.count { it.types?.contains(t) == true } <= 1) }

        // Targets: narrows vs navigates; unknown targets match nothing.
        assertTrue(DioRecordSearch.narrows(phrases[0]))
        listOf("grammar:NEEDS_ME", "type:BILL", "app:Amazon").forEach { t ->
            assertTrue(t, DioRecordSearch.narrows(com.riyo.app.ui.dio.freeze.DioIntent(com.riyo.app.ui.dio.freeze.DioIntentKind.TYPE, "x", t, 1)))
        }
        listOf("area:SHOPPING", "situation:h1").forEach { t ->
            assertFalse(t, DioRecordSearch.narrows(com.riyo.app.ui.dio.freeze.DioIntent(com.riyo.app.ui.dio.freeze.DioIntentKind.AREA, "x", t, 1)))
        }
        assertEquals(listOf("h1"), searchWorld.situations.filter { DioRecordSearch.accepts("app:Amazon", it) }.map { it.id })
        assertEquals(listOf("n1"), searchWorld.situations.filter { DioRecordSearch.accepts("type:BILL", it) }.map { it.id })
        assertTrue(searchWorld.situations.none { DioRecordSearch.accepts("bogus:1", it) })

        // Phrase rows follow the query by word prefix; a focus hides the intent rows.
        assertEquals(listOf(DioRecordSearch.TRAVEL_PHRASE), DioRecordSearch.phrasesFor("upcoming tra", searchWorld).map { it.label })
        assertEquals(listOf(DioRecordSearch.NEEDS_PHRASE), DioRecordSearch.phrasesFor("attention", searchWorld).map { it.label })
        assertTrue(needs.intents.isEmpty())
        val blank = DioRecordSearch.view(searchWorld, "", DioSearchChip.ALL, null, { it })
        assertEquals(DioRecordSearch.NEEDS_PHRASE, blank.intents.first().label)
        assertTrue(blank.intents.size <= com.riyo.app.ui.dio.freeze.DioSearchIntents.LIMIT)
    }

    @Test fun search_neverMatchesMessageText() {
        // Synthetic: a word only in the interpretation (never searched) does not match.
        assertEquals(emptyList<String>(), ids(DioRecordSearch.view(searchWorld, "zebrafinch", DioSearchChip.ALL, null, { it })))

        // Real model: words that only exist in notification text never find anything.
        val src = realSource()
        val w = DioWorldModel.of(src, now, zone, null, observing)
        assertTrue(w.situations.isNotEmpty())
        listOf("5551234", "7654321", "k7lm2q", "2134", "4421", "zebrafinch", "1200", "#402").forEach { token ->
            val v = DioRecordSearch.view(w, token, DioSearchChip.ALL, null, { it })
            assertEquals("message-only token '$token'", 0, v.count)
        }
        // What is searched is exactly title + status + sources (+ their labels).
        w.situations.forEach { s ->
            val text = DioRecordSearch.searchable(s, { "label-$it" })
            assertEquals((listOf(s.title, s.statusLine) + s.sources + s.sources.map { "label-$it" }).joinToString(" "), text)
            src.all.forEach { n -> DioRecordSearch.words(n.text).filter { it.length >= 4 && it.any(Char::isDigit) }.forEach { tok ->
                assertFalse("'$tok' from message text in ${s.id}", DioRecordSearch.words(text).contains(tok))
            } }
        }
    }

    @Test fun searchEmptyLineNamesWhatIsSearched() {
        val line = DioRecordSearch.emptyLine("zzz", null)
        assertTrue(line.contains("not message text"))
        assertTrue(DioRecordSearch.emptyLine("", DioSearchFocus("My upcoming travel", DioRecordSearch.T_TRAVEL)).contains("My upcoming travel"))
    }

    // ================================================================================================ wording

    private val banned = Regex("""(?i)\b(quiet|calm|busy|busier|quieter|needs you|need you|waiting on you|waiting for you|awaiting your reply|""" +
        """typing|online|awareness|escalat\w*|score|streak|badge|AI|urgent|recent searches|eta|km|minutes away)\b""")

    @Test fun everyRecordStringAvoidsBannedWords() {
        val dyn = buildList {
            DioChangeScope.entries.forEach { sc -> DioCoverage.entries.forEach { cov ->
                listOf(DioChangeFilter.ALL, DioChangeFilter.CHANGED).forEach { f ->
                    val st = when (cov) { DioCoverage.COVERED -> VisibilityState.OBSERVING; DioCoverage.PARTIAL -> null; DioCoverage.NOT_OBSERVED -> VisibilityState.PAUSED }
                    val gaps = if (cov == DioCoverage.PARTIAL) null else emptyList<LongRange>()
                    val v = DioRecordChanges.view(listOf(change("a", DioChangeType.SETTLED, now - MIN)), sc, f, now - HOUR, now, zone, st, gaps, 7, 1L)
                    add(DioRecordChanges.emptyLine(v, st))
                }
            } }
            VisibilityState.entries.forEach { add(notObservedLine(it)) }
            listOf(VisibilityState.OBSERVING, VisibilityState.PAUSED).forEach { st ->
                listOf(emptyList<LongRange>(), null).forEach { g ->
                    add(DioRecordArchive.emptyLine(DioRecordArchive.view(world(), DioArchiveFilter.ALL, now, zone, 7, { it }, st, g, 1L), st))
                }
            }
            (1..30).forEach { add(DioRecordArchive.retentionLine(it)) }
            add(DioRecordSearch.emptyLine("x", null)); add(DioRecordSearch.emptyLine("", DioSearchFocus("y", "t")))
        }
        (DioRecordWords.all() + dyn).forEach { s -> assertFalse("banned word in: $s", banned.containsMatchIn(s)) }
        assertTrue("Needs you never appears; the chip says Needs me", DioChangeFilter.NEEDS.label == "Needs me")
    }
}
