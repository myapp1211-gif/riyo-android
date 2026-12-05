package com.riyo.app.domain

import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.data.local.IdHash
import com.riyo.app.domain.engine.ComingUp
import com.riyo.app.domain.engine.Obligations
import com.riyo.app.domain.engine.Obligations.Match
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.RiyoNotification
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * PD-4, AutoPay correction (owner OWNER-PD4-AUTOPAY, 2026-10-08; docs/PD4_AUTOPAY_ADDENDUM_2026-10-08.md).
 *
 * The real-device failure of 8 Oct: one Jio mobile-recharge AutoPay to Amazon India, due 10 Oct, was announced by the
 * Amazon app, an IDFC FIRST Bank SMS and an RBL Bank SMS. Several participants in one payment chain each announce the
 * same debit, naming different institutions and describing the payee differently. Riyo showed three entries and asked
 * nothing. The wording below is exactly what the three alerts said; every financial digit is a placeholder (masked), never
 * the real amount, account or UPI number. The alerts go through the REAL ingestion (classifier + FinancialParser), so the
 * extracted issuer, counterparty, amount and due date are what the device sees.
 *
 * Expected: the pairs are UNSURE (never merged automatically), "Same bill?" is asked, "Same bill" groups them into one
 * entry with "Also in …", "Different bills" keeps them apart. Card, bill and EMI matching are untouched.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BillAutopayChainTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    /**
     * The phone's own zone, as the app reads it. Ingestion dates a due day in ZoneId.systemDefault() (DateReader: 23:59 that
     * day), so the test must read it back in the same zone: a fixed Asia/Kolkata passed only where the machine's zone was
     * Kolkata (on UTC, 23:59 on the 28th reads as 05:29 on the 29th there). The device of 8 Oct was in India; every time below
     * keeps its time of day and weekday in whatever zone the test runs.
     */
    private val zone: ZoneId = ZoneId.systemDefault()
    /**
     * The device's Wednesday 7 Oct 2026, moved to a recent Wednesday (8 to 14 days before the real today) so that the
     * alerts stay inside observeAll()'s 30-day window, which is cut by the real clock, whatever day the test runs. Day N
     * below is N − 7 days after it; times of day, the weekday and every gap are the device's.
     */
    private val day7: LocalDate = LocalDate.now(zone).minusDays(8).with(TemporalAdjusters.previousOrSame(DayOfWeek.WEDNESDAY))
    private fun at(day: Int, h: Int, m: Int = 0) = day7.plusDays(day - 7L).atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private val due = day7.plusDays(3)                               // the device's 10 Oct

    private val MESSAGES = "com.google.android.apps.messaging"; private val AMAZON = "in.amazon.mShop.android.shopping"

    /**
     * The three alerts, worded exactly as received. Placeholder digits only: [amount] stands for the real amount (the three
     * real amounts were equal), UPI ending 0000, each date in the format as written (the day itself is [due]). Each test
     * uses its own placeholder amount so that the "Same bill?" answers one test stores (the settings store is process-wide)
     * never answer another test's question.
     */
    private fun alerts(amount: Int) = listOf(
        RawNotification("pd4-amazon-$amount", AMAZON, "Amazon", "Your AutoPay for Mobile Recharge will happen in the next 24 hours.",
            "Your payment of INR $amount towards Mobile Recharge is due on ${due.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH))} and will be automatically paid from the UPI ending in 0000. Please keep sufficient funds in your account.",
            postedAt = at(7, 21)),
        RawNotification("pd4-idfc-$amount", MESSAGES, "Messages", "JM-IDFCFB-S",
            "Your account will be debited with Rs $amount towards Amazon India for the Jio on ${due.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))}. Pause mandate to stop execution. IDFC FIRST Bank",
            postedAt = at(8, 0)),
        RawNotification("pd4-rbl-$amount", MESSAGES, "Messages", "JD-RBLBNK-S",
            "Dear Customer, your A/C will be debited for Rs $amount for the Jio mandate to Amazon India on ${due.format(DateTimeFormatter.ofPattern("dd-MM-yy"))}. Kind Regards, Amazon -RBL bank",
            postedAt = at(7, 22)),
    )

    @After fun stop() { runCatching { app.container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() } }

    /** The three alerts after real ingestion: Amazon, IDFC, RBL (in that order). */
    private suspend fun ingested(amount: Int): List<RiyoNotification> {
        val raws = alerts(amount)
        raws.forEach { assertNotNull("ingested: ${it.key}", app.container.repository.ingest(it)) }
        val all = app.container.repository.observeAll().first()
        return raws.map { r -> all.single { it.title == r.title && it.text == r.text } }
    }
    private fun ev(n: RiyoNotification) = Obligations.evidence(n, zone)!!
    /** The obligation index exactly as Home builds it: the user's stored "Same bill?" answers, looked up by hashed pair key. */
    private suspend fun index(items: List<RiyoNotification>): Obligations.Index {
        val links = app.container.settings.current().billLinks
        return Obligations.Index(items, zone) { raw -> links[IdHash.of(raw)] }
    }
    private val now get() = at(8, 1)

    /** Answers every "Same bill?" Riyo asks with [same], the way the Centre does (settings.linkBills), until none is left. */
    private suspend fun answerAll(items: List<RiyoNotification>, same: Boolean): Int {
        var asked = 0
        while (true) {
            val q = index(items).question(now) { it.title } ?: return asked
            app.container.settings.linkBills(q.pairKey, same); asked++
            check(asked <= 3) { "asked the same pair again" }
        }
    }

    @Test fun theRealAlerts_extractAsOneAutopay_sameAmountAndDueDay_differentInstitutionsAndPayeeWording() = runBlocking {
        val (a, i, r) = ingested(101)
        listOf(a, i, r).forEach { n ->
            assertEquals(EventType.AUTOPAY, n.event!!.type)
            assertEquals(due, ev(n).dueDay); assertEquals(101.0, ev(n).amount!!, 0.0)
        }
        // What made them DIFFERENT before the correction: two banks named, and the payee described two ways.
        assertEquals("idfc", ev(i).issuer); assertEquals("rbl", ev(r).issuer)
        assertEquals("mobile recharge", ev(a).counterparty); assertEquals("amazon india", ev(i).counterparty)
    }

    @Test fun compatibleAutopayAlerts_areUnsure_neverDifferent_neverMergedAutomatically() = runBlocking {
        val (a, i, r) = ingested(102)
        assertEquals(Match.UNSURE, Obligations.match(ev(i), ev(r)))
        assertEquals(Match.UNSURE, Obligations.match(ev(a), ev(i)))
        assertEquals(Match.UNSURE, Obligations.match(ev(a), ev(r)))
        val idx = index(listOf(a, i, r))
        assertEquals("kept apart until the user answers", 3, listOf(a, i, r).map { idx.groupOf(it) }.toSet().size)
    }

    @Test fun sameBillQuestion_isShown() = runBlocking {
        val items = ingested(103)
        val q = index(items).question(now) { it.title }
        assertNotNull("Riyo asks", q); assertEquals("Same bill?", q!!.title)
        assertTrue(q.evidence, q.evidence.contains("the same due date") && q.evidence.contains("the same amount"))
    }

    @Test fun answeringSameBill_groupsThemIntoOneEntry_withAlsoIn() = runBlocking {
        val items = ingested(104)
        assertTrue("asked at least once", answerAll(items, same = true) >= 1)
        val idx = index(items)
        assertEquals("one obligation", 1, items.map { idx.groupOf(it) }.toSet().size)
        assertNull("nothing left to ask", idx.question(now) { it.title })
        val up = ComingUp.of(items, now, zone, obligations = idx)
        assertEquals("one entry on Home, not three", 1, up.size)
        assertTrue("Also in …: ${up.single().alsoFrom}", up.single().alsoFrom.isNotEmpty())
        assertEquals("you said it's the same bill", up.single().matchedBy)
    }

    @Test fun answeringDifferentBills_keepsThemApart() = runBlocking {
        val items = ingested(105)
        assertEquals("each pair asked once", 3, answerAll(items, same = false))
        val idx = index(items)
        assertEquals(3, items.map { idx.groupOf(it) }.toSet().size)
        assertNull(idx.question(now) { it.title })
        assertEquals(3, ComingUp.of(items, now, zone, obligations = idx).size)
    }

    /** The correction is AutoPay-only and needs agreement on due day and amount; every other guard is unchanged. */
    @Test fun guards_stayDifferent_outsideTheNarrowAutopayCase() = runBlocking {
        val (a, i, _) = ingested(106)
        val ei = ev(i)
        assertEquals("different card or account digits", Match.DIFFERENT, Obligations.match(ev(a), ev(a).copy(digits = "9999", packageName = "x")))
        assertEquals("another due day", Match.DIFFERENT, Obligations.match(ei, ei.copy(issuer = "rbl", dueDay = due.plusDays(1), packageName = "x")))
        assertEquals("another amount", Match.DIFFERENT, Obligations.match(ei, ei.copy(issuer = "rbl", amount = 200.0, packageName = "x")))
        val card = ei.copy(type = EventType.CARD_DUE)
        assertEquals("card bills: two issuers never merge", Match.DIFFERENT, Obligations.match(card, card.copy(issuer = "rbl", packageName = "x")))
        val bill = ei.copy(type = EventType.BILL_DUE)
        assertEquals("bills: two payees stay different", Match.DIFFERENT, Obligations.match(bill, bill.copy(counterparty = "someone else", packageName = "x")))
        val emi = ei.copy(type = EventType.EMI_DUE)
        assertEquals("EMIs: two issuers never merge", Match.DIFFERENT, Obligations.match(emi, emi.copy(issuer = "rbl", packageName = "x")))
    }
}
