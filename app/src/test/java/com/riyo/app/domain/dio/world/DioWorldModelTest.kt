package com.riyo.app.domain.dio.world

import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.Fixtures.DAY
import com.riyo.app.domain.Fixtures.HOUR
import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg
import com.riyo.app.domain.engine.AttentionInputs
import com.riyo.app.domain.engine.BlindPeriod
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.engine.Horizon
import com.riyo.app.domain.engine.Moment
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.SpaceLenses
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.engine.dio.world.DioChangeType
import com.riyo.app.domain.engine.dio.world.DioCoverage
import com.riyo.app.domain.engine.dio.world.DioGrammar
import com.riyo.app.domain.engine.dio.world.DioLastLooked
import com.riyo.app.domain.engine.dio.world.DioObservation
import com.riyo.app.domain.engine.dio.world.DioSituationType
import com.riyo.app.domain.engine.dio.world.DioWorld
import com.riyo.app.domain.engine.dio.world.DioWorldModel
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.Reminder
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.ui.FlowBand
import com.riyo.app.ui.HomeFlow
import com.riyo.app.ui.HomeUiModel
import com.riyo.app.ui.Protection
import com.riyo.app.ui.dio.DioSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * DIO design freeze, Stream 1: the shared world model. NEEDS_ME parity with Home (per area and in total), UNKNOWN never
 * NEEDS_ME, the four change types since lastLooked, lastLooked persistence, coverage from Visibility periods (never
 * COVERED when not observed), determinism, and wording. Synthetic data only.
 */
class DioWorldModelTest {
    private var nextId = 70_000L
    private fun RiyoNotification.uniq() = copy(id = nextId++)

    private val amazon = "in.amazon.mShop.android.shopping"
    private val indigo = "in.goindigo.android"
    private fun amazon(title: String, text: String, minutesAgo: Long) = Msg.run(Msg.app(amazon, "Amazon", title, text, minutesAgo)).uniq()
    private fun flight(title: String, text: String, minutesAgo: Long) = Msg.run(Msg.app(indigo, "IndiGo", title, text, minutesAgo)).uniq()
    private fun endOf(day: LocalDate): Long = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
    private val today: LocalDate = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()

    private fun parcel(order: String, lastMinutesAgo: Long) = listOf(
        amazon("Shipped", "Order $order has been shipped", 2 * 24 * 60),
        amazon("Arriving today", "Your package is out for delivery. Order $order", lastMinutesAgo),
    )
    private fun delivered(order: String, minutesAgo: Long) = listOf(
        amazon("Shipped", "Order $order has been shipped", 26 * 60),
        amazon("Delivered", "Your package was delivered. Order $order", minutesAgo),
    )
    private fun gateChange(minutesAgo: Long) = listOf(
        flight("Booking confirmed", "PNR K7LM2Q, 6E 2134 BLR to DEL", 2 * 24 * 60),
        flight("Gate changed", "6E 2134 now departs from gate 14", minutesAgo),
    )
    private fun fraud(minutesAgo: Long) = Fixtures.note(level = PriorityLevel.CRITICAL, title = "Bank", text = "Suspicious transaction on card 4421",
        minutesAgo = minutesAgo, event = Fixtures.event(EventType.SUSPICIOUS)).uniq()
    private fun billDueToday(minutesAgo: Long) = Fixtures.note(title = "Electricity bill", text = "Electricity bill of Rs 1200 due", pkg = "com.synthetic.power",
        app = "PowerCo", event = Fixtures.event(EventType.BILL_DUE, amount = 1200.0, dueAt = endOf(today)), minutesAgo = minutesAgo).uniq()
    private fun dm(from: String, minutesAgo: Long, text: String = "hello there", codes: Set<Reason> = emptySet()) =
        Fixtures.note(level = PriorityLevel.IMPORTANT, space = Category.PERSONAL, minutesAgo = minutesAgo, title = from, text = text, app = "WhatsApp",
            pkg = Msg.WHATSAPP, sender = from).copy(reasonCodes = codes).uniq()

    private fun source(all: List<RiyoNotification>, rules: List<Rule> = emptyList(), prefs: RiyoSettings = RiyoSettings(),
                       reminders: Map<Long, Reminder> = emptyMap()) = DioSource(all, SpaceCatalog.EMPTY, now, rules, prefs, reminders, zone)

    private val observing = DioObservation(VisibilityState.OBSERVING, emptyList(), 1L)
    private fun world(s: DioSource, lastLooked: Long? = null, obs: DioObservation = observing) = DioWorldModel.of(s, now, zone, lastLooked, obs)

    /** Home, built independently here exactly as HomeViewModel + HomeScreen build it. */
    private fun homeBands(s: DioSource): List<FlowBand> {
        val p = s.prefs
        val snap = Dashboard.build(s.all, now, zone, catalog = s.catalog, mode = p.mode, reminders = s.reminders,
            billLinks = AttentionInputs.billLinks(p), known = AttentionInputs.known(s.rules))
        val ui = HomeUiModel.build(snap, s.all, now, { "t" }, "Good morning", "", p.mode.mode, Protection.ON, null,
            model = AttentionInputs.model(s.all, now, p), moment = Moment(p.mode.mode), lastSeenAt = p.lastSeenAt, rules = s.rules,
            declined = p.noticedDeclined, zone = zone, snoozed = AttentionInputs.activeSnoozes(s.reminders, now), billLinks = AttentionInputs.billLinks(p))
        return HomeFlow.of(ui.live.filter { Horizon.isNow(it) }, ui.live.filter { !Horizon.isNow(it) }, ui.urgent, ui.waiting, ui.people,
            ui.upcoming, ui.asks, now = now, zone = zone)
    }

    private fun mixed(): DioSource {
        val asha = dm("Asha", 5, "can you call me", setOf(Reason.REACH_OUT_ASK))
        val all = parcel("#402-5551234-7654321", 30) + gateChange(20) + fraud(10) + billDueToday(120) + asha +
            dm("Ravi", 40, "see you") + delivered("#402-5559999-1111111", 15)
        return source(all, rules = listOf(Msg.prioritizePerson("Asha")))
    }

    // Freeze §18 + M6 stems, Home-only vocabulary, #49/AD-15 (replies are not observable), presence.
    private val banned = Regex("""(?i)\b(quiet|calm|busy|busier|needs you|need you|waiting on you|waiting for you|awaiting your reply|""" +
        """typing|online|awareness|escalat|score|streak|badge|AI|went quiet|urgent|activity)\b""")

    @After fun names() { PrivacyPresentationPolicy.hideNames = false }

    // ------------------------------------------------------------------------------------------------ (2) NEEDS_ME parity

    @Test fun needsMeBadgesEqualHomesNeedsYouSet_perAreaAndInTotal() {
        val s = mixed()
        val bands = homeBands(s)
        val homeTotal = HomeFlow.needsYou(bands)
        assertTrue("fixture puts several things in Home's needs-you set", homeTotal >= 3)
        val byId = s.all.associateBy { it.id }
        val homeByArea = bands.flatMap { it.objects }.filter { it.needsYou }
            .groupingBy { o -> SpaceLenses.spaceOf(byId.getValue(DioWorldModel.leadOf(o)!!)) }.eachCount()

        val w = world(s)
        assertEquals("total badge = Home's needs-you count", homeTotal, w.areas.sumOf { it.needsMeCount })
        assertEquals(homeTotal, w.situations.count { it.grammar == DioGrammar.NEEDS_ME })
        w.areas.forEach { a ->
            assertEquals("area ${a.areaId}", homeByArea[a.areaId] ?: 0, a.needsMeCount)
            assertEquals("alias", a.needsMeCount, a.needsMe)
            assertEquals(a.settledRecentCount, a.settled)
            assertEquals(a.activityLevel, a.activity, 0f)
        }
        assertEquals(homeByArea, DioWorldModel.homeNeedsYouByArea(s, now, zone))
    }

    @Test fun parityHoldsWithSnoozesAndNothingKnown() {
        val f = fraud(10)
        val s = source(listOf(f, billDueToday(60)), reminders = mapOf(f.id to Reminder(1, f.id, null, now + HOUR, com.riyo.app.domain.model.ReminderKind.SNOOZE)))
        val w = world(s)
        assertEquals(HomeFlow.needsYou(homeBands(s)), w.areas.sumOf { it.needsMeCount })
        assertTrue("a snoozed alert is not NEEDS_ME", w.situations.none { it.grammar == DioGrammar.NEEDS_ME && f.id.toString() in it.id })
    }

    @Test fun emptyWorldHasAreasAndNothingInvented() {
        val w = world(source(emptyList()))
        assertTrue(w.situations.isEmpty())
        assertTrue(w.changesSince.isEmpty())
        assertEquals(Category.DEFAULT_SPACES.map { it.name }, w.areas.map { it.areaId })
        w.areas.forEach { assertEquals(0, it.needsMeCount); assertEquals(0f, it.activityLevel, 0f); assertNull(it.lastChanged) }
    }

    // ------------------------------------------------------------------------------------------------ (3) UNKNOWN

    @Test fun unknownIsNeverNeedsMe_andHasNoConfidence() {
        // An important item with no detector (no event, not a conversation), old enough to sit in Home's later bands.
        val plain = (1..3).map { i ->
            Fixtures.note(level = PriorityLevel.IMPORTANT, space = Category.WORK, minutesAgo = 20L * 60 + i, title = "Portal $i", text = "Item $i",
                app = "Portal", pkg = "com.example.portal$i").uniq()
        }
        val s = source(plain + mixed().all, rules = listOf(Msg.prioritizePerson("Asha")))
        val w = world(s)
        w.situations.filter { it.grammar == DioGrammar.UNKNOWN }.forEach {
            assertEquals(0f, it.confidence, 0f)
            assertEquals(DioSituationType.OTHER, it.type)
            assertEquals(DioWorldModel.UNKNOWN_LINE, it.interpretation)
        }
        w.situations.filter { it.grammar == DioGrammar.NEEDS_ME }.forEach { assertEquals(1f, it.confidence, 0f) }
        // Badges count NEEDS_ME only, never UNKNOWN.
        val needs = w.situations.groupingBy { it.areaId }.fold(0) { acc, x -> acc + if (x.grammar == DioGrammar.NEEDS_ME) 1 else 0 }
        w.areas.forEach { assertEquals(needs[it.areaId] ?: 0, it.needsMeCount) }
        assertEquals(HomeFlow.needsYou(homeBands(s)), w.areas.sumOf { it.needsMeCount })
    }

    // ------------------------------------------------------------------------------------------------ (4) changes since lastLooked

    @Test fun changesSinceLastLooked_haveTheFourTypes() {
        val lastLooked = now - 60 * MIN
        val expired = dm("Ravi", 48 * 60 + 30, "see you")                         // expires 30 min ago (48 h window)
        val beforeBill = billDueToday(120)                                         // entered needs-you before lastLooked
        val all = parcel("#402-5551234-7654321", 30) + gateChange(20) + fraud(10) + beforeBill + expired + delivered("#402-5559999-1111111", 15)
        val w = world(source(all), lastLooked)
        val types = w.changesSince.groupBy { it.type }

        val progressed = types[DioChangeType.PROGRESSED].orEmpty()
        assertTrue("stage move", progressed.any { it.line == "Shipped → Out for delivery" && it.at == now - 30 * MIN })
        assertTrue("gate change", types[DioChangeType.CHANGED].orEmpty().any { it.line.endsWith("Gate changed") && it.at == now - 20 * MIN })
        val settled = types[DioChangeType.SETTLED].orEmpty()
        assertTrue("delivered", settled.any { it.title == "Package delivery" && it.line.endsWith("Delivered") && it.at == now - 15 * MIN })
        assertTrue("expired conversation", settled.any { it.line == "Expired" && it.at == expired.postedAt + 2 * DAY })
        val needs = types[DioChangeType.NEEDS_YOU].orEmpty()
        assertTrue("new needs-you", needs.any { it.at == now - 10 * MIN })
        assertTrue("the bill entered needs-you before lastLooked", needs.none { it.title == "Bill" })
        // The settled delivery's stage move is replaced by the settling (one change per moment).
        assertTrue(progressed.none { it.line == "Shipped → Delivered" })
        w.changesSince.forEach { c ->
            assertTrue(c.at > lastLooked && c.at <= now)
            assertTrue("every change opens a situation", w.situations.any { it.id == c.situationId && it.areaId == c.areaId })
        }
        assertEquals("newest first", w.changesSince.sortedByDescending { it.at }.map { it.at }, w.changesSince.map { it.at })
        // Each situation's changeType is its latest change.
        val parcelSit = w.situations.single { it.title == "Package delivery" && it.grammar == DioGrammar.HAPPENING }
        assertEquals(DioChangeType.PROGRESSED, parcelSit.changeType)
    }

    @Test fun noLastLooked_noChangesSince() {
        val w = world(mixed(), lastLooked = null)
        assertTrue(w.changesSince.isEmpty())
        assertNull(w.lastLooked)
        assertTrue("changeType still reflects the latest recorded change", w.situations.any { it.changeType != null })
    }

    // ------------------------------------------------------------------------------------------------ situations

    @Test fun deliveryHasItsLifecycleAndExpectedNext_noEta() {
        val w = world(mixed())
        val p = w.situations.single { it.type == DioSituationType.DELIVERY && it.grammar == DioGrammar.HAPPENING }
        assertEquals("Out for delivery", p.statusLine)
        assertEquals(listOf("Order placed", "Shipped", "In transit", "Out for delivery", "Delivered"), p.stages.map { it.label })
        assertEquals(listOf(true, true, true, true, false), p.stages.map { it.reached })
        assertEquals(listOf(false, false, false, true, false), p.stages.map { it.current })
        assertEquals(now - 30 * MIN, p.stages[3].at)
        assertNull("not recorded", p.stages[2].at)
        assertEquals("Delivered", p.expectedNext)
        assertEquals("Your package: out for delivery.", p.interpretation)
        assertEquals(listOf("Amazon"), p.sources)
        assertEquals(2, p.evidenceCount)
        assertTrue(p.actions.containsAll(listOf("Open in Amazon", DioWorldModel.HANDLED, DioWorldModel.NOT_IMPORTANT)))
        assertEquals(1f, p.confidence, 0f)

        val gate = w.situations.single { it.type == DioSituationType.TRAVEL_BOOKING }
        assertEquals(DioGrammar.NEEDS_ME, gate.grammar)
        assertEquals("Gate changed", gate.statusLine)
        assertNull("off the path: nothing guessed", gate.expectedNext)
        assertTrue("FLIGHT is never inferred", w.situations.none { it.type == DioSituationType.FLIGHT })

        val done = w.situations.single { it.grammar == DioGrammar.SETTLED && it.type == DioSituationType.DELIVERY }
        assertEquals(DioWorldModel.RESOLVED, done.state)
        assertTrue(done.stages.last().reached && done.stages.last().current)
        assertFalse(DioWorldModel.HANDLED in done.actions)
    }

    @Test fun conversationNeedsMeUsesRiyosHedgedWords() {
        val w = world(mixed())
        val asha = w.situations.single { it.id.startsWith("c:") && it.grammar == DioGrammar.NEEDS_ME }
        // Home's people-waiting object stays one NEEDS_ME situation, titled by who, never "waiting on you".
        val waiting = w.situations.single { it.id == "h:waiting" }
        assertEquals(DioGrammar.NEEDS_ME, waiting.grammar)
        assertEquals("2 people", waiting.title)
        assertEquals("Longest 40m", waiting.statusLine)
        assertEquals("Appears to be trying to reach you", asha.interpretation)
        assertNotEquals(DioWorldModel.UNKNOWN_LINE, asha.interpretation)
    }

    @Test fun wordingIsRiyosOwn_noMessageText() {
        val s = mixed()
        val w = world(s)
        w.situations.flatMap(DioWorldModel::strings).forEach { line ->
            assertFalse("banned: $line", banned.containsMatchIn(line))
            listOf("can you call me", "4421", "1200", "#402", "K7LM2Q", "see you", "gate 14").forEach { c ->
                assertFalse("content leaked: $line", line.contains(c, ignoreCase = true))
            }
        }
        (w.changesSince + world(s, now - 3 * DAY).changesSince).forEach { c ->
            assertFalse("banned: ${c.line}", banned.containsMatchIn(c.line))
            assertFalse(c.line.contains("1200"))
        }
        assertTrue(w.situations.none { it.state in setOf("NEW", "ACTIVE", "WAITING", "ESCALATING") && it.grammar == DioGrammar.SETTLED })
    }

    // ------------------------------------------------------------------------------------------------ (6) coverage

    @Test fun coverageComesFromVisibilityPeriods_neverCoveredWhenNotObserved() {
        val s = mixed()
        val gap = BlindPeriod(1, now - 3 * HOUR, now - 2 * HOUR, "ACCESS_LOST")
        val tiny = BlindPeriod(2, now - 5 * HOUR, now - 5 * HOUR + 9 * 60_000L, "UNEXPLAINED")   // under 10 minutes: recorded, but not a gap that counts (A18)
        val w = world(s, obs = DioObservation(VisibilityState.OBSERVING, listOf(gap, tiny), 1L))
        assertEquals(listOf(gap.start..gap.end!!), w.coverageGaps)
        w.areas.forEach { assertEquals(DioCoverage.PARTIAL, it.coverage) }
        val parcel = w.situations.single { it.type == DioSituationType.DELIVERY && it.grammar == DioGrammar.HAPPENING }
        assertEquals("its span crosses the gap", DioCoverage.PARTIAL, parcel.coverage)
        val fraud = w.situations.single { it.title.contains("Security alert") || it.type == DioSituationType.OTHER && it.grammar == DioGrammar.NEEDS_ME }
        assertEquals("started after the gap", DioCoverage.COVERED, fraud.coverage)

        val blind = world(s, obs = DioObservation(VisibilityState.NO_ACCESS, listOf(BlindPeriod(3, now - HOUR, null, "ACCESS_LOST")), 1L))
        assertEquals(listOf((now - HOUR)..now), blind.coverageGaps)
        blind.areas.forEach { assertEquals(DioCoverage.NOT_OBSERVED, it.coverage) }
        blind.situations.filter { it.grammar != DioGrammar.SETTLED }.forEach { assertEquals(DioCoverage.NOT_OBSERVED, it.coverage) }

        val unknown = world(s, obs = DioObservation.NOT_PROVIDED)
        assertTrue(unknown.coverageGaps.isEmpty())
        (unknown.areas.map { it.coverage } + unknown.situations.map { it.coverage }).forEach { assertEquals("can't vouch", DioCoverage.PARTIAL, it) }

        val clear = world(s)
        clear.areas.forEach { assertEquals(DioCoverage.COVERED, it.coverage) }
    }

    // ------------------------------------------------------------------------------------------------ (7) determinism

    @Test fun sameInputs_sameIdsAndOrder() {
        val s = mixed()
        val a = world(s, now - HOUR)
        val b = world(s, now - HOUR)
        assertEquals(a, b)
        assertEquals(a.situations.map { it.id }, a.situations.map { it.id }.distinct())
        val c = world(s.copy(all = s.all.reversed()), now - HOUR)
        assertEquals("ids do not depend on row order", a.situations.map { it.id }.toSet(), c.situations.map { it.id }.toSet())
        assertEquals(a.areas, c.areas)
    }

    @Test fun groupsAreOrderedNeedsMeHappeningUnknownSettled() {
        val w: DioWorld = world(mixed())
        val rank = w.situations.map { listOf(DioGrammar.NEEDS_ME, DioGrammar.HAPPENING, DioGrammar.UNKNOWN, DioGrammar.SETTLED).indexOf(it.grammar) }
        assertEquals(rank.sorted(), rank)
    }

    // ------------------------------------------------------------------------------------------------ (5) lastLooked store

    @Test fun lastLooked_memoryThenStore() = runBlocking {
        val stored = MutableStateFlow(0L)
        val writes = mutableListOf<Long>()
        val store = DioLastLooked(stored) { writes += it; stored.value = it }
        assertNull("never left the landing", store.value.first())
        store.markLeft(now)
        assertEquals(now, store.value.first())
        assertEquals(listOf(now), writes)
        assertEquals(now, store.inMemory.value)
        // A fresh process reads the stored value.
        assertEquals(now, DioLastLooked(stored) {}.value.first())
        assertNull(DioLastLooked.resolve(null, 0L))
        assertEquals(5L, DioLastLooked.resolve(5L, 3L))
    }

    @Test fun lastLookedKeyIsDisclosedInTheInventory() {
        assertTrue(com.riyo.app.data.local.DataInventory.settings.any { "dio_last_looked_at" in it.keys })
    }

    /** Q12 (0.57.2): the dial's NEEDS_YOU band is Home's needs-you set (HomeFlow.needsYou), also when urgent threads coexist with other needs-you objects. */
    @Test fun dialNeedsYouEqualsHomeHeroCount() {
        val bill4 = Fixtures.note(title = "Card bill", text = "Card bill of Rs 800 due", pkg = "com.synthetic.card", app = "CardCo",
            event = Fixtures.event(EventType.BILL_DUE, amount = 800.0, dueAt = endOf(today.plusDays(4))), minutesAgo = 90).uniq()
        val slack = Msg.run(Msg.app("com.Slack", "Slack", "Meeting moved", "Standup moved to 4 pm", 25)).uniq()
        val all = listOf(
            flight("Booking confirmed", "PNR K7LM2Q, 6E 2134 BLR to DEL", 2 * 24 * 60),
            flight("Boarding", "Now boarding 6E 2134 at gate 14", 5),
        ) + billDueToday(120) + bill4 + slack
        val s = source(all)
        val p = s.prefs
        val snap = Dashboard.build(s.all, now, zone, catalog = s.catalog, mode = p.mode, reminders = s.reminders,
            billLinks = AttentionInputs.billLinks(p), known = AttentionInputs.known(s.rules))
        val ui = HomeUiModel.build(snap, s.all, now, { "t" }, "Good morning", "", p.mode.mode, Protection.ON, null,
            model = AttentionInputs.model(s.all, now, p), moment = Moment(p.mode.mode), lastSeenAt = p.lastSeenAt, rules = s.rules,
            declined = p.noticedDeclined, zone = zone, snoozed = AttentionInputs.activeSnoozes(s.reminders, now), billLinks = AttentionInputs.billLinks(p))
        val bands = homeBands(s)
        val hero = HomeFlow.needsYou(bands)
        val spec = com.riyo.app.domain.engine.dio.dial.DialModel.project(world(s), now, zone)
        val detail = "hero=$hero urgent=${ui.urgent.map { it.thread.ids }} dial=${spec.needsYou.map { it.title + "/" + it.id }} all=${spec.arcs.map { it.title + ":" + it.band }}"
        assertTrue("fixture has something that needs you: $detail", hero > 0)
        assertEquals(detail, hero, spec.needsYou.size)
    }

    /** Q12 + matrix 30/36: the mixed case (an urgent thread AND a WAITING person AND dated items) gives ONE number everywhere. */
    @Test fun mixedCase_homeDioDialAndShadeShareOneNeedsYouSet() {
        val s = mixed()
        val bands = homeBands(s)
        val home = HomeFlow.needsYou(bands)
        assertTrue("fixture is mixed: more than one needs-you object", home >= 2)
        val w = world(s)
        val spec = com.riyo.app.domain.engine.dio.dial.DialModel.project(w, now, zone)
        val byId = s.all.associateBy { it.id }
        val items = com.riyo.app.domain.engine.Awareness.of(bands, { o -> DioWorldModel.leadOf(o)?.let(byId::get) }, false, now)
        val shade = com.riyo.app.service.ShadeRefresher.view(s, VisibilityState.OBSERVING, null, null)
        val detail = "home=$home dial=${spec.needsYou.size} neverMe=${w.situations.count { it.grammar == DioGrammar.NEEDS_ME }} awareness=${items.size} shade=${shade.itemCount}"
        assertEquals(detail, home, spec.needsYou.size)
        assertEquals(detail, home, w.situations.count { it.grammar == DioGrammar.NEEDS_ME })
        assertEquals(detail, home, items.size)
        assertEquals(detail, home, shade.itemCount)
        assertEquals("heroIds are exactly the NEEDS_ME situations", w.situations.filter { it.grammar == DioGrammar.NEEDS_ME }.map { it.id }.toSet(), w.heroIds)
        assertEquals("shade order is Home's order", bands.flatMap { it.objects }.filter { it.needsYou }.map { it.key }, items.map { it.key })
    }

    /** Matrix 34: raw volume never becomes the headline. 50 held-looking messages from people who are not waiting add nothing. */
    @Test fun rawVolumeNeverReachesTheShadeHeadline() {
        val noise = (1..60).map { dm("Friend$it", 600L + it, "hi") }
        val s = source(mixed().all + noise, rules = listOf(Msg.prioritizePerson("Asha")))
        val v = com.riyo.app.service.ShadeRefresher.view(s, VisibilityState.OBSERVING, null, null)
        assertEquals(HomeFlow.needsYou(homeBands(s)), v.itemCount)
        assertFalse(v.headline, Regex("""\d{3,}|waiting""").containsMatchIn(v.headline))
    }

    /**
     * 0.57.2 review: the widget, the calm summary, Home, Dio and the shade share ONE needs-you set and ONE calm state. "All clear"
     * is said only when nothing is on Home's list AND Riyo is fully observed; across the fixtures and every gap state.
     */
    @Test fun widgetCalmSummaryHomeDioShadeAgree_acrossFixturesAndGapStates() {
        val gaps = listOf<BlindPeriod?>(null,
            BlindPeriod(1, now - 5 * MIN, null, "x"),
            BlindPeriod(2, now - 2 * HOUR, now - HOUR, "x"),
            BlindPeriod(3, now - 3 * DAY, now - 3 * DAY + HOUR, "x"))
        listOf(mixed(), source(emptyList())).forEach { s ->
            val home = HomeFlow.needsYou(homeBands(s))
            val dial = com.riyo.app.domain.engine.dio.dial.DialModel.project(world(s), now, zone).needsYou.size
            assertEquals(home, dial)
            VisibilityState.values().forEach { st -> gaps.forEach { g ->
                val hold = com.riyo.app.domain.engine.Visibility.holdBack(listOfNotNull(g), now)
                val health = com.riyo.app.domain.engine.GlanceHealth.of(st, hold, null)
                val widget = com.riyo.app.service.glanceFor(s, health, s.inputs)
                val shade = com.riyo.app.service.ShadeRefresher.view(s, st, hold, null)
                val tag = "$st gap=$g needs=$home"
                assertEquals(tag, home, widget.needYou)
                assertEquals(tag, home, shade.itemCount)
                val widgetCalm = widget.title == "All clear"
                assertEquals(tag, widgetCalm, shade.tone == com.riyo.app.domain.engine.ShadeTone.CALM)
                if (home > 0) assertFalse("$tag: all clear while something needs you", widgetCalm)
                assertEquals(tag, com.riyo.app.domain.engine.Visibility.fullyObservedNow(st, listOfNotNull(g), now) && home == 0, widgetCalm)
            } }
        }
    }

    /** Review note: the two fullyObservedNow implementations (Visibility over periods, DioWorldModel over counted gaps) are pinned equal. */
    @Test fun fullyObservedNow_visibilityAndDioWorldModelAreEqualAcrossTheStateTable() {
        val periods = listOf<BlindPeriod?>(null,
            BlindPeriod(1, now - 5 * MIN, null, "x"),
            BlindPeriod(2, now - 2 * HOUR, now - 2 * HOUR + 9 * MIN, "x"),            // short: ignored by both
            BlindPeriod(3, now - 2 * HOUR, now - HOUR, "x"),                          // 1 h, ended inside the hold-back
            BlindPeriod(4, now - 25 * HOUR, now - 24 * HOUR - 1, "x"),                // just outside 24 h
            BlindPeriod(5, now - 25 * HOUR, now - 24 * HOUR, "x"),                    // boundary, inclusive
            BlindPeriod(6, now - 3 * DAY, now - 3 * DAY + HOUR, "x"))
        (VisibilityState.values().toList() + listOf(null)).forEach { st -> periods.forEach { p ->
            val ps = listOfNotNull(p)
            val dio = DioWorldModel.fullyObservedNow(st, DioWorldModel.coverageGaps(ps, now, 7), now)
            val core = st != null && com.riyo.app.domain.engine.Visibility.fullyObservedNow(st, ps, now)
            assertEquals("$st $p", core, dio)
        } }
    }
}
