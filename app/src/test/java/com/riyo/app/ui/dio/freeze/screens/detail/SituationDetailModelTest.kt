package com.riyo.app.ui.dio.freeze.screens.detail

import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.Fixtures.DAY
import com.riyo.app.domain.Fixtures.HOUR
import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.situations.DioSituations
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
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.ui.dio.DioSource
import com.riyo.app.ui.dio.freeze.DioTone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * DIO freeze wave 2, DETAIL stream: the pure screen model of `dio/w/situation/{id}`. Per-type mapping (stages present /
 * absent, the "Next" rule, ONE interpretation only when the model has one), action filtering (only what Riyo can do,
 * wired to the lead the model used), UNKNOWN, not-found, "Hide names", callouts, coverage/confidence words, banned words,
 * and a real-pipeline pass (every situation of a synthetic world maps and resolves its lead). Synthetic data only.
 */
class SituationDetailModelTest {
    private val lead = Fixtures.note(app = "Shop", pkg = "com.example.shop")

    private fun stage(label: String, reached: Boolean, current: Boolean) = DioStage(label, reached, current, if (reached) now - HOUR else null)
    private val path = listOf(stage("Order placed", true, false), stage("Shipped", true, false), stage("Out for delivery", true, true), stage("Delivered", false, false))

    private fun sit(
        type: DioSituationType = DioSituationType.DELIVERY,
        grammar: DioGrammar = DioGrammar.HAPPENING,
        stages: List<DioStage> = emptyList(),
        expectedNext: String? = null,
        interpretation: String? = null,
        changeType: DioChangeType? = null,
        actions: List<String> = listOf(DioWorldModel.openSource("Shop"), DioWorldModel.OPEN_IN_RIYO, DioWorldModel.HANDLED, DioWorldModel.NOT_IMPORTANT),
        confidence: Float = 1f,
        coverage: DioCoverage = DioCoverage.COVERED,
        title: String = "Package delivery",
        status: String = "Out for delivery",
        evidence: Int = 3,
    ) = DioSituation(
        id = "e:test", title = title, type = type, areaId = "SHOPPING", state = DioWorldModel.ACTIVE, grammar = grammar, statusLine = status,
        changeType = changeType, sources = listOf("Shop"), evidenceCount = evidence, startedAt = now - 2 * DAY, updatedAt = now - HOUR,
        expectedNext = expectedNext, expiresAt = null, confidence = confidence, coverage = coverage, stages = stages, actions = actions,
        interpretation = interpretation,
    )

    private fun map(s: DioSituation, l: SituationLead = SituationLead(lead), change: DioChange? = null, hide: Boolean = false) =
        SituationDetailMapper.map(s, l, change, hide, now, zone)

    // Freeze brief, COMMON_BRIEF wording rules, #49/AD-15, F1-7…F1-13 (no ETAs, distances, presence, typing, scores).
    private val banned = Regex("""(?i)(awaiting your reply|waiting on you|waiting for you|typing|online|\bETA\b|nearby|\bkm\b|""" +
        """expected by|arriving in|\bscore|streak|\bAI\b|awareness|escalat|busier|quieter|\bquiet\b|needs you)""")

    private fun assertClean(m: SituationDetailScreenModel) =
        SituationDetailMapper.strings(m).forEach { assertFalse("banned wording: '$it'", banned.containsMatchIn(it)) }

    @After fun names() { PrivacyPresentationPolicy.hideNames = false }

    // ------------------------------------------------------------------------------------------------ per type

    @Test fun everyType_mapsGenerically_stagesOnlyWhenTheModelHasThem() {
        DioSituationType.entries.forEach { t ->
            val withPath = map(sit(type = t, stages = path, expectedNext = "Delivered"))
            assertEquals(t, withPath.type)
            assertEquals("$t keeps the model's stages", path, withPath.stages)
            assertEquals("Next: Delivered", withPath.next)
            val without = map(sit(type = t))
            assertTrue("$t without a path draws no lifecycle", without.stages.isEmpty())
            assertNull("$t: no expectedNext → no Next line", without.next)
            assertEquals("A18: no Coverage row when covered", 4, without.facts.size)
            assertClean(withPath); assertClean(without)
        }
    }

    @Test fun next_isAStageOnly_neverATime_neverForSettledOrUnknown() {
        assertEquals("Next: Boarding", map(sit(expectedNext = "Boarding")).next)
        assertNull(map(sit(expectedNext = null)).next)
        assertNull(map(sit(expectedNext = "  ")).next)
        listOf("4:20 PM", "in 2 hours", "25 mins", "Tomorrow 6 am").forEach { assertNull("'$it' is a time", map(sit(expectedNext = it)).next) }
        assertNull(map(sit(grammar = DioGrammar.SETTLED, expectedNext = "Delivered")).next)
        assertNull(map(sit(grammar = DioGrammar.UNKNOWN, type = DioSituationType.OTHER, expectedNext = "Delivered", confidence = 0f)).next)
    }

    @Test fun interpretation_shownOnlyWhenTheModelHasOne() {
        assertEquals("Your package: out for delivery.", map(sit(interpretation = "Your package: out for delivery.")).interpretation)
        assertNull(map(sit(interpretation = null)).interpretation)
        assertNull(map(sit(interpretation = " ")).interpretation)
    }

    @Test fun pill_isTheGrammarInWords_needsMeIsPrototypeMarked() {
        val needs = map(sit(grammar = DioGrammar.NEEDS_ME))
        assertEquals("Needs me", needs.pill); assertEquals(DioTone.NEEDS, needs.pillTone); assertTrue(needs.prototypeMarked)
        assertEquals("Happening", map(sit()).pill)
        assertFalse(map(sit()).prototypeMarked)
        assertEquals("Settled", map(sit(grammar = DioGrammar.SETTLED)).pill)
    }

    // ------------------------------------------------------------------------------------------------ actions

    @Test fun actions_openLead_allFourWiredToTheLead() {
        val m = map(sit())
        assertEquals(listOf("Open in Shop", "Open in Riyo", "Handled", "Not important"), m.actions.map { it.label })
        val open = m.actions[0] as DetailAction.OpenSource
        assertEquals(lead.key, open.notificationKey); assertEquals(lead.packageName, open.packageName)
        assertEquals(RiyoTarget.Item(lead.id), (m.actions[1] as DetailAction.OpenInRiyo).target)
        assertEquals(lead.id, (m.actions[2] as DetailAction.Handled).notificationId)
        assertEquals(lead.id, (m.actions[3] as DetailAction.NotImportant).notificationId)
        assertTrue(m.omitted.isEmpty())
    }

    @Test fun actions_conversationOpensThread() {
        val m = map(sit(type = DioSituationType.CONVERSATION), SituationLead(lead, threadId = "c:abc"))
        assertEquals(RiyoTarget.Thread("c:abc"), (m.actions.first { it is DetailAction.OpenInRiyo } as DetailAction.OpenInRiyo).target)
    }

    @Test fun actions_resolvedLead_handledAndNotImportantOmitted() {
        val done = lead.copy(state = AttentionState.HANDLED)
        val m = map(sit(), SituationLead(done))
        assertEquals(listOf("Open in Shop", "Open in Riyo"), m.actions.map { it.label })
        assertEquals(setOf("Handled", "Not important"), m.omitted.map { it.label }.toSet())
        assertTrue(m.omitted.all { it.reason == SituationDetailMapper.NOT_OPEN })
    }

    @Test fun actions_noLead_orSeveralPeople_nothingLeadBoundIsWired() {
        val none = map(sit(), SituationLead.NONE)
        assertTrue(none.actions.isEmpty())
        assertEquals(4, none.omitted.size)
        val many = map(sit(type = DioSituationType.CONVERSATION), SituationLead(lead, threadId = "x", ambiguous = true))
        assertTrue(many.actions.isEmpty())
    }

    @Test fun actions_demoCannotBeOpened_unknownLabelsAreOmitted_onlyModelActionsAppear() {
        val demo = lead.copy(isDemo = true)
        val m = map(sit(actions = listOf(DioWorldModel.openSource("Shop"), "Track on Shop", DioWorldModel.OPEN_IN_RIYO)), SituationLead(demo))
        assertEquals(listOf("Open in Riyo"), m.actions.map { it.label })
        assertEquals(listOf("Open in Shop" to SituationDetailMapper.DEMO, "Track on Shop" to SituationDetailMapper.UNSUPPORTED),
            m.omitted.map { it.label to it.reason })
        // A settled situation (the model offers no Handled / Not important) gets none.
        val settled = map(sit(grammar = DioGrammar.SETTLED, actions = listOf(DioWorldModel.openSource("Shop"), DioWorldModel.OPEN_IN_RIYO)))
        assertTrue(settled.actions.none { it is DetailAction.Handled || it is DetailAction.NotImportant })
    }

    // ------------------------------------------------------------------------------------------------ UNKNOWN

    @Test fun unknown_neutral_unknownCardCarriesOpenSource_noInterpretation_confidenceInWords() {
        val m = map(sit(type = DioSituationType.OTHER, grammar = DioGrammar.UNKNOWN, confidence = 0f, interpretation = DioWorldModel.UNKNOWN_LINE,
            title = "Portal", status = "2h ago"))
        assertTrue(m.unknown)
        assertEquals("Not sure yet", m.pill); assertEquals(DioTone.NEUTRAL, m.pillTone); assertFalse(m.prototypeMarked)
        assertNull(m.interpretation)
        assertNotNull(m.unknownOpenSource)
        assertTrue(m.actions.none { it is DetailAction.OpenSource })
        assertEquals(SituationDetailMapper.NOT_SURE, m.facts.first { it.label == SituationDetailMapper.CONFIDENCE }.value)
        assertNull(m.callout)
        assertClean(m)
        // A recognised one says so in words, never a number.
        assertEquals(SituationDetailMapper.RECOGNISED, map(sit()).facts.first { it.label == SituationDetailMapper.CONFIDENCE }.value)
        assertNull(map(sit()).unknownOpenSource)
    }

    // ------------------------------------------------------------------------------------------------ callouts, details

    @Test fun callout_changedProgressedSettled_needsYouIsThePill() {
        val change = DioChange("e:test", DioChangeType.CHANGED, "Trip", "Gate changed", now - 20 * MIN, "TRAVEL_DELIVERY")
        val changed = map(sit(changeType = DioChangeType.CHANGED, status = "Gate changed"), change = change)
        assertEquals(DetailCallout(DioChangeType.CHANGED, "Changed", "Gate changed", now - 20 * MIN), changed.callout)
        // No matching change since lastLooked: the status line, and no time is invented.
        val progressed = map(sit(changeType = DioChangeType.PROGRESSED))
        assertEquals(DetailCallout(DioChangeType.PROGRESSED, "Moved forward", "Out for delivery", null), progressed.callout)
        assertEquals("Settled", map(sit(changeType = DioChangeType.SETTLED, grammar = DioGrammar.SETTLED)).callout?.label)
        assertNull(map(sit(changeType = DioChangeType.NEEDS_YOU, grammar = DioGrammar.NEEDS_ME)).callout)
        assertNull(map(sit(changeType = null)).callout)
        // A change of another type or situation is not borrowed.
        assertNull(map(sit(changeType = DioChangeType.PROGRESSED), change = change).callout?.at)
    }

    @Test fun details_evidenceCoverageWords() {
        assertEquals("Based on 1 notification", SituationDetailMapper.evidence(1))
        assertEquals("Based on 4 notifications", SituationDetailMapper.evidence(4))
        val f = map(sit(coverage = DioCoverage.PARTIAL, evidence = 2)).facts.associate { it.label to it.value }
        // A18: no Coverage row for COVERED or PARTIAL ("Observed throughout" / "only part of this time" were removed); only blind-now is worded.
        assertEquals(listOf("Started", "Updated", "Evidence", "Confidence"), map(sit()).facts.map { it.label })
        assertEquals("Based on 2 notifications", f["Evidence"])
        assertFalse(f.containsKey("Coverage"))
        assertEquals(SituationDetailMapper.NOT_OBSERVED_LINE, SituationDetailMapper.coverageLine(DioCoverage.NOT_OBSERVED))
        assertEquals(null, SituationDetailMapper.coverageLine(DioCoverage.COVERED))
        assertEquals(null, SituationDetailMapper.coverageLine(DioCoverage.PARTIAL))
        assertEquals(listOf("Started", "Updated", "Evidence", "Coverage", "Confidence"), map(sit(coverage = DioCoverage.NOT_OBSERVED)).facts.map { it.label })
        // Missing data is never called quiet, peaceful or nothing.
        DioCoverage.entries.forEach { assertFalse(Regex("(?i)quiet|peaceful|nothing happened").containsMatchIn(SituationDetailMapper.coverageLine(it).orEmpty())) }
        assertEquals(mapOf("Shop" to lead.packageName), map(sit()).sourcePackages)
    }

    @Test fun hideNames_conversationTitledByItsApp() {
        val chat = Fixtures.note(app = "WhatsApp", pkg = Msg.WHATSAPP, sender = "Asha")
        val s = sit(type = DioSituationType.CONVERSATION, title = "Asha", status = "1 new message")
        assertEquals("Asha", map(s, SituationLead(chat)).title)
        assertEquals("WhatsApp", map(s, SituationLead(chat), hide = true).title)
        // Other types keep Riyo's label.
        assertEquals("Package delivery", map(sit(), hide = true).title)
    }

    @Test fun layout_verticalLifecycleOnNarrowWidthsOrLargeFont() {
        assertFalse(SituationDetailLayout.verticalLifecycle(360f, 5, 1f))
        assertTrue(SituationDetailLayout.verticalLifecycle(320f, 5, 1.15f))
        assertTrue(SituationDetailLayout.verticalLifecycle(600f, 5, 1.3f))
        assertTrue(SituationDetailLayout.verticalLifecycle(280f, 5, 1f))
        assertFalse(SituationDetailLayout.verticalLifecycle(360f, 0, 2f))
    }

    // ------------------------------------------------------------------------------------------------ real pipeline

    private var nextId = 91_000L
    private fun RiyoNotification.uniq() = copy(id = nextId++)
    private val amazon = "in.amazon.mShop.android.shopping"
    private fun amazon(title: String, text: String, minutesAgo: Long) = Msg.run(Msg.app(amazon, "Amazon", title, text, minutesAgo)).uniq()
    private fun flight(title: String, text: String, minutesAgo: Long) = Msg.run(Msg.app("in.goindigo.android", "IndiGo", title, text, minutesAgo)).uniq()
    private val today: LocalDate = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    private fun endOfToday() = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
    private fun dm(from: String, minutesAgo: Long, text: String, codes: Set<Reason> = emptySet()) =
        Fixtures.note(level = PriorityLevel.IMPORTANT, space = Category.PERSONAL, minutesAgo = minutesAgo, title = from, text = text, app = "WhatsApp",
            pkg = Msg.WHATSAPP, sender = from).copy(reasonCodes = codes).uniq()

    private fun world(rules: List<Rule> = listOf(Msg.prioritizePerson("Asha")), prefs: RiyoSettings = RiyoSettings()): Pair<DioSource, DioWorld> {
        val all = listOf(
            amazon("Shipped", "Order #402-5551234-7654321 has been shipped", 2 * 24 * 60),
            amazon("Arriving today", "Your package is out for delivery. Order #402-5551234-7654321", 30),
            flight("Booking confirmed", "PNR K7LM2Q, 6E 2134 BLR to DEL", 2 * 24 * 60),
            flight("Gate changed", "6E 2134 now departs from gate 14", 20),
            amazon("Shipped", "Order #402-5559999-1111111 has been shipped", 26 * 60),
            amazon("Delivered", "Your package was delivered. Order #402-5559999-1111111", 15),
            Fixtures.note(title = "Electricity bill", text = "Electricity bill of Rs 1200 due", pkg = "com.synthetic.power", app = "PowerCo",
                event = Fixtures.event(EventType.BILL_DUE, amount = 1200.0, dueAt = endOfToday()), minutesAgo = 120).uniq(),
            dm("Asha", 5, "can you call me", setOf(Reason.REACH_OUT_ASK)),
            dm("Ravi", 40, "see you"),
        ) + (1..3).map { i ->
            Fixtures.note(level = PriorityLevel.IMPORTANT, space = Category.WORK, minutesAgo = 20L * 60 + i, title = "Portal $i", text = "Item $i",
                app = "Portal", pkg = "com.example.portal$i").uniq()
        }
        val s = DioSource(all, SpaceCatalog.EMPTY, now, rules, prefs, emptyMap(), zone)
        return s to DioWorldModel.of(s, now, zone, now - HOUR, DioObservation(VisibilityState.OBSERVING, emptyList(), 1L))
    }

    @Test fun realWorld_everySituationMaps_leadsResolveToTheModelsLead_wordingClean() {
        val (s, w) = world()
        assertTrue("fixture builds several situations", w.situations.size >= 4)
        val byId = s.all.associateBy { it.id }
        w.situations.forEach { sit ->
            val st = SituationDetailMapper.state(sit.id, w, s, paused = false)
            assertTrue("${sit.id} is found", st is SituationDetailState.Ready)
            val m = (st as SituationDetailState.Ready).model
            assertEquals(sit.stages, m.stages)
            assertEquals(sit.interpretation?.takeIf { sit.grammar != DioGrammar.UNKNOWN }, m.interpretation)
            assertClean(m)
            // Every wired action points at a stored notification; Handled/Not important only on an OPEN lead.
            m.actions.forEach { a ->
                when (a) {
                    is DetailAction.Handled -> assertEquals(AttentionState.OPEN, byId.getValue(a.notificationId).state)
                    is DetailAction.NotImportant -> assertEquals(AttentionState.OPEN, byId.getValue(a.notificationId).state)
                    is DetailAction.OpenInRiyo -> (a.target as? RiyoTarget.Item)?.let { assertNotNull(byId[it.notificationId]) }
                    is DetailAction.OpenSource -> assertTrue(s.all.any { it.key == a.notificationKey })
                }
            }
            // The model lists nothing this screen can't explain.
            assertEquals(sit.actions.distinct().size, m.actions.size + m.omitted.size + (if (m.unknownOpenSource != null) 1 else 0))
        }
        // An event's lead is the event's latest stored update (DioSituations / DioWorldModel rule).
        val delivery = w.situations.first { it.id.startsWith("e:") && it.grammar != DioGrammar.SETTLED && it.type == DioSituationType.DELIVERY }
        val thread = EventThreads.link(s.all).values.first { DioSituations.eventKey(it) == delivery.id }
        assertEquals(thread.latest.id, SituationLeadResolver.resolve(delivery.id, s, now, zone).notification?.id)
    }

    @Test fun realWorld_unknownPath_isNeutralAndNeverNeedsMe() {
        val (s, w) = world()
        val unknown = w.situations.filter { it.grammar == DioGrammar.UNKNOWN }
        assertTrue("the untyped Portal items surface as UNKNOWN", unknown.isNotEmpty())
        unknown.forEach { u ->
            val m = (SituationDetailMapper.state(u.id, w, s, false) as SituationDetailState.Ready).model
            assertTrue(m.unknown); assertEquals(DioTone.NEUTRAL, m.pillTone); assertNull(m.interpretation)
            assertEquals(SituationDetailMapper.NOT_SURE, m.facts.first { it.label == SituationDetailMapper.CONFIDENCE }.value)
        }
    }

    @Test fun realWorld_hideNamesFromSettings_noPersonNameOnScreen() {
        PrivacyPresentationPolicy.hideNames = true
        val (s, w) = world(prefs = RiyoSettings(hideNames = true))
        w.situations.filter { it.type == DioSituationType.CONVERSATION }.forEach { c ->
            val m = (SituationDetailMapper.state(c.id, w, s, false) as SituationDetailState.Ready).model
            listOf("Asha", "Ravi").forEach { name -> assertFalse("'$name' hidden in ${m.title}", m.title.contains(name)) }
        }
    }

    @Test fun notFound_unknownOrExpiredIdOrMalformed() {
        val (s, w) = world()
        listOf("e:gone", "c:nobody", "d:999999999", "h:missing", "garbage", "").forEach { id ->
            assertEquals(SituationDetailState.NotFound(id), SituationDetailMapper.state(id, w, s, false))
            assertNull(SituationLeadResolver.resolve(id, s, now, zone).notification)
        }
        // The not-found copy is honest (no claim it never existed, no blame) and clean.
        assertFalse(banned.containsMatchIn(SituationDetailMapper.NOT_FOUND_TITLE + SituationDetailMapper.NOT_FOUND_BODY))
    }
}
