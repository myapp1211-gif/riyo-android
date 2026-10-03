package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.event
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.ComingUp
import com.riyo.app.domain.engine.Obligations
import com.riyo.app.domain.engine.Obligations.Match
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * One bill, many apps (approved 2026-10-04): the IDFC card bill announced by the IDFC app, PhonePe, Paytm and Amazon Pay
 * is ONE obligation. Cross-verified on last digits, issuer, amount and due date; conflicts never merge; when unsure,
 * kept apart and asked once, and the answer is remembered. Synthetic alerts only.
 */
class BillAcrossAppsTest {
    private val zone: ZoneId = ZoneId.of("Asia/Kolkata")
    private val due: LocalDate = LocalDate.of(2026, 10, 10)
    private fun at(day: LocalDate, h: Int = 10): Long = day.atTime(LocalTime.of(h, 0)).atZone(zone).toInstant().toEpochMilli()
    private fun endOf(day: LocalDate): Long = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1

    private val IDFC = "com.idfcfirstbank.optimus"; private val PHONEPE = "com.phonepe.app"; private val PAYTM = "net.one97.paytm"
    private val AMAZON = "in.amazon.mShop.android.shopping"; private val HDFC = "com.snapwork.hdfc"

    private fun alert(pkg: String, app: String, title: String, text: String, amount: Double?, dueDay: LocalDate? = due, hoursAgo: Long = 0,
                      type: EventType = EventType.CARD_DUE, state: AttentionState = AttentionState.OPEN): RiyoNotification =
        note(title = title, text = text, pkg = pkg, app = app, state = state,
            event = event(type, title = if (type == EventType.CARD_DUE) "Credit card payment" else "Electricity bill", amount = amount, dueAt = dueDay?.let { endOf(it) }))
            .copy(postedAt = at(due.minusDays(5)) - hoursAgo * 3_600_000L)

    private fun idfcApp(h: Long = 4) = alert(IDFC, "IDFC FIRST", "Credit card statement", "Total due Rs 12,345.00 on your card ending 4321. Pay by 10 Oct.", 12345.0, hoursAgo = h)
    private fun phonePe(h: Long = 3) = alert(PHONEPE, "PhonePe", "IDFC FIRST Credit Card bill due", "Rs 12,345 due on 10 Oct for card XX4321", 12345.0, hoursAgo = h)
    private fun paytm(h: Long = 2) = alert(PAYTM, "Paytm", "Credit card bill reminder", "Your IDFC card ending 4321: minimum due Rs 618, due 10 Oct", 618.0, hoursAgo = h)
    private fun amazon(h: Long = 1) = alert(AMAZON, "Amazon", "Pay your IDFC FIRST credit card bill", "Rs 12,345 due on 10 Oct", 12345.0, hoursAgo = h)

    private fun upcoming(items: List<RiyoNotification>, day: LocalDate, learned: (String) -> Boolean? = { null }, snoozed: Set<Long> = emptySet()) =
        ComingUp.of(items, at(day), zone, days = 30, snoozed = snoozed, obligations = Obligations.Index(items, zone, learned))
    private fun planned(items: List<RiyoNotification>, day: LocalDate) =
        AttentionPlanner.planWithGuard(items, at(day), zone).buckets.values.flatten()
    private fun ev(n: RiyoNotification) = Obligations.evidence(n, zone)!!

    @Test fun theSameCardBillInFourApps_isOneObligation_oneNeedsYou() {
        val all = listOf(idfcApp(), phonePe(), paytm(), amazon())
        assertEquals("issuer", "idfc", ev(all[1]).issuer); assertEquals("digits", "4321", ev(all[2]).digits)
        val up = upcoming(all, due)
        assertEquals("one entry, not four", 1, up.size)
        assertEquals(setOf("IDFC FIRST", "PhonePe", "Paytm", "Amazon") - up.single().appName, up.single().alsoFrom.toSet())
        assertEquals("one object in the plan", 1, planned(all, due).size)
        assertNull("nothing to ask: the evidence agrees", Obligations.Index(all, zone).question(at(due)) { "x" })
    }

    @Test fun twoCardsOfTheSameBank_stayTwo() {
        val other = alert(IDFC, "IDFC FIRST", "Credit card statement", "Total due Rs 2,000.00 on your card ending 9876. Pay by 10 Oct.", 2000.0, hoursAgo = 5)
        assertEquals(Match.DIFFERENT, Obligations.match(ev(idfcApp()), ev(other)))
        assertEquals(2, upcoming(listOf(idfcApp(), phonePe(), other), due).size)
    }

    @Test fun twoBanksOnTheSameDayAndAmount_stayTwo() {
        val hdfc = alert(HDFC, "HDFC Bank", "HDFC Bank credit card", "Rs 12,345 due on 10 Oct", 12345.0, hoursAgo = 6)
        assertEquals(Match.DIFFERENT, Obligations.match(ev(phonePe()), ev(hdfc)))
        assertEquals(2, upcoming(listOf(phonePe(), hdfc), due).size)
    }

    @Test fun aChainNeverJoinsTwoCards() {
        // PhonePe names only the issuer; it agrees with both IDFC cards, but the two cards never become one obligation.
        val card1 = idfcApp()
        val bare = alert(PHONEPE, "PhonePe", "IDFC FIRST Credit Card bill due", "Rs 12,345 due on 10 Oct", 12345.0, hoursAgo = 3)
        val card2 = alert(PHONEPE, "PhonePe", "IDFC FIRST Credit Card bill due", "Rs 2,000 due on 10 Oct for card XX9876", 2000.0, hoursAgo = 2)
        val index = Obligations.Index(listOf(card1, bare, card2), zone)
        assertFalse(index.groupOf(card1) == index.groupOf(card2))
    }

    @Test fun unsure_isKeptApart_askedOnce_andTheAnswerIsRemembered() {
        // No issuer, no digits; the same amount and date in two apps: maybe one bill, maybe two.
        val a = alert(PHONEPE, "PhonePe", "Credit card bill due", "Rs 4,560 due on 10 Oct", 4560.0, hoursAgo = 2)
        val b = alert(PAYTM, "Paytm", "Credit card bill reminder", "Rs 4,560 due on 10 Oct", 4560.0, hoursAgo = 1)
        assertEquals(Match.UNSURE, Obligations.match(ev(a), ev(b)))
        assertEquals("kept apart until answered", 2, upcoming(listOf(a, b), due).size)
        val q = Obligations.Index(listOf(a, b), zone).question(at(due)) { "a card payment" }
        assertNotNull(q); assertEquals("Same bill?", q!!.title)
        assertTrue("the evidence is shown", q.evidence.contains("the same due date") && q.evidence.contains("the same amount"))
        val key = Obligations.pairKey(ev(a), ev(b))
        assertEquals("answered: same", 1, upcoming(listOf(a, b), due, learned = { if (it == key) true else null }).size)
        assertEquals("answered: different", 2, upcoming(listOf(a, b), due, learned = { if (it == key) false else null }).size)
        assertNull("never asked again once answered", Obligations.Index(listOf(a, b), zone) { if (it == key) false else null }.question(at(due)) { "x" })
        // The answer generalises to the next alerts with the same signatures (the next cycle, say).
        val a2 = alert(PHONEPE, "PhonePe", "Credit card bill due", "Rs 3,100 due on 9 Nov", 3100.0, dueDay = LocalDate.of(2026, 11, 9))
        val b2 = alert(PAYTM, "Paytm", "Credit card bill reminder", "Rs 3,100 due on 9 Nov", 3100.0, dueDay = LocalDate.of(2026, 11, 9))
        assertEquals(key, Obligations.pairKey(ev(a2), ev(b2)))
    }

    @Test fun sameIssuerDifferentDates_inTwoApps_isAsked() {
        val a = alert(PHONEPE, "PhonePe", "IDFC FIRST Credit Card bill due", "Rs 12,345 due on 10 Oct", 12345.0)
        val b = alert(PAYTM, "Paytm", "IDFC card bill", "Rs 9,000 due on 12 Oct", 9000.0, dueDay = due.plusDays(2))
        assertEquals(Match.UNSURE, Obligations.match(ev(a), ev(b)))
    }

    @Test fun paidInOneApp_closesItEverywhere() {
        val all = listOf(idfcApp().copy(state = AttentionState.HANDLED), phonePe(), paytm(), amazon())
        assertTrue(upcoming(all, due).isEmpty())
        assertTrue(planned(all, due).isEmpty())
    }

    @Test fun snoozedInOneApp_holdsTheWholeObligation() {
        val p = phonePe()
        val all = listOf(idfcApp(), p, paytm(), amazon())
        assertTrue(upcoming(all, due.minusDays(1), snoozed = setOf(p.id)).isEmpty())
    }

    @Test fun anAggregatorsTwoDifferentBills_areNotMerged() {
        val home = alert(PHONEPE, "PhonePe", "Electricity bill due", "Rs 1,200 due on 10 Oct", 1200.0, type = EventType.BILL_DUE)
        val office = alert(PHONEPE, "PhonePe", "Electricity bill due", "Rs 3,450 due on 14 Oct", 3450.0, dueDay = due.plusDays(4), type = EventType.BILL_DUE, hoursAgo = 1)
        assertEquals(Match.UNSURE, Obligations.match(ev(home), ev(office)))
        assertEquals(2, upcoming(listOf(home, office), due.minusDays(1)).size)
    }

    @Test fun aBillersOwnUpdates_stillUpdateInPlace_OD1() {
        // OD-1 J: one biller app moving its own date and amount is the same obligation.
        val first = alert("com.synthetic.power", "PowerCo", "Electricity bill", "Rs 1,200 due 10 Oct", 1200.0, type = EventType.BILL_DUE, hoursAgo = 30)
        val moved = alert("com.synthetic.power", "PowerCo", "Electricity bill", "Rs 1,450 due 8 Oct", 1450.0, dueDay = due.minusDays(2), type = EventType.BILL_DUE)
        assertEquals(Match.SAME, Obligations.match(ev(first), ev(moved)))
        assertEquals(listOf(moved.id), upcoming(listOf(first, moved), due.minusDays(4)).map { it.leadId })
    }
}
