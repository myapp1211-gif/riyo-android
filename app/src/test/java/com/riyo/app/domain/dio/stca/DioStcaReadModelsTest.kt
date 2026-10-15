package com.riyo.app.domain.dio.stca

import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.Fixtures.DAY
import com.riyo.app.domain.Fixtures.MIN
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg
import com.riyo.app.domain.engine.AttentionInputs
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.EventStage
import com.riyo.app.domain.engine.HistoryFilter
import com.riyo.app.domain.engine.LedgerEvent
import com.riyo.app.domain.engine.LiveEvents
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.dio.archive.DioArchive
import com.riyo.app.domain.engine.dio.changes.DioChangeType
import com.riyo.app.domain.engine.dio.changes.DioChanges
import com.riyo.app.domain.engine.dio.situations.DioPlace
import com.riyo.app.domain.engine.dio.situations.DioSituationGroup
import com.riyo.app.domain.engine.dio.situations.DioSituationKind
import com.riyo.app.domain.engine.dio.situations.DioSituations
import com.riyo.app.domain.engine.dio.threads.DioThreads
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.InstanceEnd
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * DIO prototype, stream stca: the Situations / Threads / Changes / Archive read-models map REAL stored rows through the
 * existing engines, invent nothing, show no message text, and never use banned or Home-only words. Synthetic data only.
 */
class DioStcaReadModelsTest {
    private var nextId = 50_000L
    private fun RiyoNotification.uniq() = copy(id = nextId++)
    private val place: (RiyoNotification) -> DioPlace? = { DioPlace(it.category.name, it.category.label) }
    private val inputs = AttentionInputs.NONE

    private val amazon = "in.amazon.mShop.android.shopping"
    private val indigo = "in.goindigo.android"
    private fun amazon(title: String, text: String, minutesAgo: Long) = Msg.run(Msg.app(amazon, "Amazon", title, text, minutesAgo)).uniq()
    private fun flight(title: String, text: String, minutesAgo: Long) = Msg.run(Msg.app(indigo, "IndiGo", title, text, minutesAgo)).uniq()
    private fun uber(title: String, minutesAgo: Long) = Msg.run(Msg.app(Msg.UBER, "Uber", title, "", minutesAgo)).uniq()
    private fun dm(minutesAgo: Long, text: String, from: String = "Asha", codes: Set<Reason> = emptySet(), state: AttentionState = AttentionState.OPEN) =
        Fixtures.note(level = PriorityLevel.IMPORTANT, space = Category.PERSONAL, minutesAgo = minutesAgo, title = from, text = text, app = "WhatsApp",
            pkg = "com.whatsapp", sender = from, state = state).copy(reasonCodes = codes).uniq()
    private fun endOf(day: LocalDate): Long = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
    private fun bill(due: LocalDate, amount: Double, minutesAgo: Long) =
        Fixtures.note(title = "Electricity bill", text = "Electricity bill of Rs $amount due", pkg = "com.synthetic.power", app = "PowerCo",
            event = Fixtures.event(EventType.BILL_DUE, amount = amount, dueAt = endOf(due)), minutesAgo = minutesAgo).uniq()

    private val order = "#402-5551234-7654321"
    private fun parcel() = listOf(
        amazon("Order placed", "Thanks for your order $order", 3 * 24 * 60),
        amazon("Shipped", "Order $order has been shipped", 2 * 24 * 60),
        amazon("Arriving today", "Your package is out for delivery. Order $order", 180),
    )

    // Freeze §18 + M6 stems, Home-only vocabulary (V4:340), D3, W-49/W-75, #49/AD-15.
    private val banned = Regex("""(?i)\b(quiet|calm|busy|busier|peace|activity|needs you|need you|waiting on you|waiting for you|nothing happened|""" +
        """awareness|escalat|score|streak|badge|AI|finished|went quiet|urgent|now band)\b""")

    private fun assertClean(strings: List<String>, vararg content: String) = strings.forEach { s ->
        assertFalse("banned word in: $s", banned.containsMatchIn(s))
        content.forEach { c -> assertFalse("message content leaked in: $s", s.contains(c, ignoreCase = true)) }
    }

    @After fun names() { PrivacyPresentationPolicy.hideNames = false }

    // ------------------------------------------------------------------------------------------------ situations

    @Test fun situationsAreUncappedUnlikeHome() {
        val orders = (1..6).flatMap { i ->
            val id = "#402-555123$i-765432$i"
            listOf(amazon("Shipped", "Order $id has been shipped", 300L + i), amazon("Arriving today", "Your package is out for delivery. Order $id", 60L + i))
        }
        assertEquals("Home's live layer stays capped at 4", 4, LiveEvents.of(orders, now).size)
        val s = DioSituations.of(orders, now, zone, inputs, place)
        assertEquals(6, s.count { it.kind == DioSituationKind.EVENT })
        s.forEach { assertEquals("Out for delivery", it.stage); assertEquals(DioSituationGroup.TODAY, it.group); assertEquals(3, it.pathIndex) }
        assertClean(s.flatMap(DioSituations::strings), "5551231", "#402")
    }

    @Test fun staleEventIsNoRecentUpdateNeverFinished() {
        val old = listOf(amazon("Shipped", "Order $order has been shipped", 6 * 24 * 60),
            amazon("Arriving today", "Your package is out for delivery. Order $order", 2 * 24 * 60))
        val s = DioSituations.of(old, now, zone, inputs, place).single()
        assertEquals(DioSituationGroup.NO_RECENT_UPDATE, s.group)
        assertEquals("Out for delivery", s.stage)
        assertTrue(s.open)
        assertTrue(s.whenLine.startsWith("Last update on "))
    }

    @Test fun settledAndNotImportantEventsAreNotOpenSituations() {
        val done = parcel() + amazon("Delivered", "Your package was delivered. Order $order", 5)
        assertTrue(DioSituations.of(done, now, zone, inputs, place).none { it.kind == DioSituationKind.EVENT })
        val dismissed = parcel().mapIndexed { i, n -> if (i == 2) n.copy(state = AttentionState.DISMISSED) else n }
        assertTrue(DioSituations.of(dismissed, now, zone, inputs, place).isEmpty())
    }

    @Test fun eventSituationHasItsPathAndStepsInRiyosWords() {
        val rows = parcel()
        val s = DioSituations.of(rows, now, zone, inputs, place).single()
        assertEquals("Package delivery", s.title)
        assertEquals(listOf("Order placed", "Shipped", "In transit", "Out for delivery", "Delivered"), s.path)
        assertEquals(listOf("Order placed", "Shipped", "Out for delivery"), s.steps.map { it.label })
        assertEquals("Amazon", s.appName)
        assertEquals(s, DioSituations.find(s.key, rows, now, zone, inputs, place))
        assertNull(DioSituations.find("e:gone", rows, now, zone, inputs, place))
        assertClean(DioSituations.strings(s), "thanks for your order", "5551234")
    }

    @Test fun datedBillIsComingUpWithoutAmount() {
        val due = LocalDate.of(2026, 10, 2)
        val s = DioSituations.of(listOf(bill(due, 4820.0, 60)), now, zone, inputs, place).single()
        assertEquals(DioSituationKind.DATED, s.kind)
        assertEquals(DioSituationGroup.COMING_UP, s.group)
        assertEquals("Bill", s.title)
        assertTrue(s.stage, s.stage.startsWith("Due "))
        assertClean(DioSituations.strings(s), "4820", "4,820")
    }

    @Test fun conversationThatReachedOutIsHedgedAndNamesFollowHideNames() {
        val rows = listOf(dm(30, "Hey"), dm(5, "Call me when you can", codes = setOf(Reason.REACH_OUT_ASK)))
        val s = DioSituations.of(rows, now, zone, inputs, place).single()
        assertEquals(DioSituationKind.CONVERSATION, s.kind)
        assertEquals("Asha", s.title)
        assertEquals("2 new messages", s.stage)
        assertEquals("Appears to be trying to reach you", s.note)
        assertNotNull(s.conversationId)
        assertClean(DioSituations.strings(s), "call me", "hey")
        PrivacyPresentationPolicy.hideNames = true
        assertEquals("WhatsApp", DioSituations.of(rows, now, zone, inputs, place).single().title)
    }

    @Test fun handledConversationIsNotASituation() {
        val rows = listOf(dm(30, "Hey", state = AttentionState.HANDLED), dm(5, "Thanks", state = AttentionState.HANDLED))
        assertTrue(DioSituations.of(rows, now, zone, inputs, place).isEmpty())
        assertTrue(DioSituations.of(emptyList(), now, zone, inputs, place).isEmpty())
    }

    // ------------------------------------------------------------------------------------------------ changes

    @Test fun stageMovesAreChangesWithinThePeriod() {
        val week = DioChanges.of(parcel(), now, zone, 7, inputs, place)
        assertEquals(listOf("Shipped → Out for delivery", "Order placed → Shipped"), week.map { it.line })
        assertTrue(week.all { it.type == DioChangeType.NEXT_STAGE && it.title == "Package delivery" && it.situationKey != null })
        assertEquals(listOf("Shipped → Out for delivery"), DioChanges.of(parcel(), now, zone, 1, inputs, place).map { it.line })
        val delivered = DioChanges.of(parcel() + amazon("Delivered", "Your package was delivered. Order $order", 5), now, zone, 1, inputs, place)
        assertEquals(DioChangeType.LAST_STAGE, delivered.first().type)
        assertEquals("Out for delivery → Delivered", delivered.first().line)
        week.forEach { assertClean(DioChanges.strings(it), "5551234", "thanks for your order") }
    }

    @Test fun planChangesAndDueDateUpdatesNeverShowAmounts() {
        val trip = listOf(flight("Booking confirmed", "PNR K7LM2Q, 6E 2134 BLR to DEL", 2 * 24 * 60), flight("Gate changed", "6E 2134 now departs from gate 14", 40))
        val gate = DioChanges.of(trip, now, zone, 1, inputs, place).single()
        assertEquals(DioChangeType.PLAN_CHANGE, gate.type)
        assertEquals("Booked → Gate changed", gate.line)
        assertClean(DioChanges.strings(gate), "K7LM2Q", "2134", "gate 14")

        val bills = listOf(bill(LocalDate.of(2026, 10, 10), 1200.0, 3 * 24 * 60), bill(LocalDate.of(2026, 10, 12), 1450.0, 60))
        val ch = DioChanges.of(bills, now, zone, 7, inputs, place)
        assertTrue(ch.toString(), ch.any { it.type == DioChangeType.DUE_DATE && it.line == "Due date changed to 12 Oct" })
        ch.forEach { assertClean(DioChanges.strings(it), "1450", "1200") }
    }

    @Test fun noUpdateMeansNoChangeAndViewingCreatesNothing() {
        val single = listOf(amazon("Shipped", "Order $order has been shipped", 60))
        assertTrue(DioChanges.of(single, now, zone, 7, inputs, place).isEmpty())
        assertTrue(DioChanges.of(emptyList(), now, zone, 7, inputs, place).isEmpty())
        val rows = parcel()
        DioChanges.of(rows, now, zone, 7, inputs, place)
        assertTrue("read-only: no instance written", rows.all { it.instanceId == null && it.instanceEnd == null })
    }

    @Test fun replacedOnlyWithARecordedNewerUpdate() {
        val older = Fixtures.note(title = "Code", text = "123456 is your code", app = "Bank", pkg = "com.bank", minutesAgo = 20,
            event = Fixtures.event(EventType.OTP)).copy(instanceEnd = InstanceEnd.SUPERSEDED).uniq()
        assertTrue("no newer row: nothing said", DioChanges.of(listOf(older), now, zone, 1, inputs, place).isEmpty())
        val newer = Fixtures.note(title = "Code", text = "654321 is your code", app = "Bank", pkg = "com.bank", minutesAgo = 2,
            event = Fixtures.event(EventType.OTP)).uniq()
        val c = DioChanges.of(listOf(older, newer), now, zone, 1, inputs, place).single()
        assertEquals(DioChangeType.REPLACED, c.type)
        assertEquals(newer.postedAt, c.at)
        assertClean(DioChanges.strings(c), "123456", "654321")
    }

    @Test fun changesGroupByLocalDay() {
        val days = DioChanges.byDay(DioChanges.of(parcel(), now, zone, 7, inputs, place), now, zone)
        assertEquals("Today", days.first().label)
        assertEquals(2, days.size)
    }

    // ------------------------------------------------------------------------------------------------ threads

    @Test fun threadsAreOnlyRealGroupingsNeverAcrossKinds() {
        val trip = listOf(flight("Booking confirmed", "PNR K7LM2Q, 6E 2134 BLR to DEL", 2 * 24 * 60), flight("Now boarding", "6E 2134 is now boarding at gate 14", 30))
        val ride = listOf(uber("Your Uber is booked", 20), uber("Your driver has been assigned", 15))
        val chat = listOf(dm(90, "Hey"), dm(10, "See you"))
        val m = DioThreads.of(trip + ride + chat + parcel(), now, zone, inputs, place)
        assertEquals(setOf(EventKind.TRAVEL, EventKind.RIDE, EventKind.DELIVERY), m.events.map { it.eventKind }.toSet())
        assertEquals("one item per real event, never a trip grouping", 3, m.events.size)
        assertTrue(m.events.all { it.appNames.size == 1 })
        assertEquals(1, m.conversations.size)
        assertEquals("Conversation · 2 messages in one day", m.conversations.single().line)
        val parcelThread = m.events.single { it.eventKind == EventKind.DELIVERY }
        assertTrue(parcelThread.line, parcelThread.line.startsWith("3 updates · Order placed → Out for delivery"))
        (m.events + m.conversations).forEach { assertClean(DioThreads.strings(it), "K7LM2Q", "5551234", "see you") }
        assertTrue(DioThreads.of(listOf(amazon("Shipped", "Order $order has been shipped", 60)), now, zone, inputs, place).isEmpty)
    }

    // ------------------------------------------------------------------------------------------------ archive

    @Test fun archiveHoldsEndedEventsLedgerAndHistoryCountsWithinRetention() {
        val done = parcel() + amazon("Delivered", "Your package was delivered. Order $order", 5)
        val keptIds = done.map { it.id }.toSet()
        val ledger = listOf(
            LedgerEvent(1, EventKind.DELIVERY, EventStage.DELIVERED, amazon, "Amazon", now - 4 * DAY, now - 5 * MIN, 4, true, keptIds),
            LedgerEvent(2, EventKind.RIDE, EventStage.RIDE_COMPLETED, Msg.UBER, "Uber", now - 40 * DAY, now - 40 * DAY, 3, true, setOf(1L, 2L)),
            LedgerEvent(3, EventKind.TRAVEL, EventStage.BOARDING, indigo, "IndiGo", now - 20 * DAY, now - 20 * DAY, 2, false, setOf(3L)),
            LedgerEvent(4, EventKind.RIDE, EventStage.RIDE_COMPLETED, Msg.UBER, "Uber", now - 95 * DAY, now - 95 * DAY, 3, true, setOf(4L)),
        )
        val handled = dm(30, "ok", state = AttentionState.HANDLED)
        val m = DioArchive.of(done + handled, ledger, now, zone, 7, place)
        assertEquals("Delivered", m.settled.single().stage)
        assertEquals(4, m.settled.single().updates)
        assertEquals("only the done ledger event whose notifications are gone, within 90 days", listOf("l:2"), m.earlier.map { it.key })
        assertEquals(1, m.counts.single { it.filter == HistoryFilter.HANDLED }.count)
        val line = DioArchive.retentionLine(7)
        assertTrue(line, line.contains("7 days") && line.contains("90 days"))
        (m.settled + m.earlier).forEach { assertClean(DioArchive.strings(it), "5551234") }
        assertClean(listOf(line))
    }

    @Test fun cancelledTripIsArchivedAsNotCompleted() {
        val trip = listOf(flight("Booking confirmed", "PNR K7LM2Q, 6E 2134 BLR to DEL", 2 * 24 * 60), flight("Flight cancelled", "6E 2134 has been cancelled", 30))
        val a = DioArchive.of(trip, emptyList(), now, zone, 7, place).settled.single()
        assertTrue(a.cancelled)
        assertEquals("Cancelled", a.stage)
        assertNull(DioSituations.of(trip, now, zone, inputs, place).firstOrNull { it.kind == DioSituationKind.EVENT })
    }
}
