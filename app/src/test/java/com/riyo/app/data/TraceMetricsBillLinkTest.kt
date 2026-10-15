package com.riyo.app.data

import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionInputs
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.engine.DecisionTracer
import com.riyo.app.domain.engine.Obligations
import com.riyo.app.domain.engine.ValidationMetrics
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.RiyoNotification
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
 * The PD-4 AutoPay chain (one payment, three alerts; placeholder digits only, as in BillAutopayChainTest): after "Same
 * bill", Home plans one obligation, and the trace and the validation counts, built from the real stores, say the same.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TraceMetricsBillLinkTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container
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

    private fun alerts(amount: Int) = listOf(
        RawNotification("tm-amazon-$amount", AMAZON, "Amazon", "Your AutoPay for Mobile Recharge will happen in the next 24 hours.",
            "Your payment of INR $amount towards Mobile Recharge is due on ${due.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH))} and will be automatically paid from the UPI ending in 0000. Please keep sufficient funds in your account.",
            postedAt = at(7, 21)),
        RawNotification("tm-idfc-$amount", MESSAGES, "Messages", "JM-IDFCFB-S",
            "Your account will be debited with Rs $amount towards Amazon India for the Jio on ${due.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))}. Pause mandate to stop execution. IDFC FIRST Bank",
            postedAt = at(8, 0)),
        RawNotification("tm-rbl-$amount", MESSAGES, "Messages", "JD-RBLBNK-S",
            "Dear Customer, your A/C will be debited for Rs $amount for the Jio mandate to Amazon India on ${due.format(DateTimeFormatter.ofPattern("dd-MM-yy"))}. Kind Regards, Amazon -RBL bank",
            postedAt = at(7, 22)),
    )

    @After fun stop() { runCatching { c.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() } }

    private suspend fun inputs(all: List<RiyoNotification>, now: Long) =
        AttentionInputs.of(all, now, c.settings.current(), c.repository.observeReminders().first(), c.repository.observeRules().first())

    @Test fun linkedBillsAreOneObligation_inTheTraceAndTheCountsAsOnHome() = runBlocking {
        alerts(401).forEach { assertNotNull(c.repository.ingest(it)) }
        val all = c.repository.observeAll().first()
        val dueDay = at(10, 9)
        var asked = 0
        while (true) {
            val links = c.settings.current().billLinks
            val q = Obligations.Index(all, zone) { raw -> links[com.riyo.app.data.local.IdHash.of(raw)] }.question(dueDay) { it.title } ?: break
            c.settings.linkBills(q.pairKey, true); check(++asked <= 3)
        }
        val inputs = inputs(all, dueDay)
        val plan = Dashboard.build(all, dueDay, zone, mode = ModeContext.NORMAL, reminders = inputs.reminders,
            billLinks = inputs.billLinks, known = inputs.known).plan
        assertEquals("Home: one obligation in NOW", 1, plan[AttentionBucket.NOW].size)

        val r = ValidationMetrics.compute(all, emptyList(), dueDay, zone, inputs = inputs)
        assertEquals("the report counts Home's NOW", 1, r.now)
        assertEquals(3, ValidationMetrics.compute(all, emptyList(), dueDay, zone, inputs = AttentionInputs.NONE).now)   // the old count

        val inNow = all.filter { n -> plan[AttentionBucket.NOW].any { it.id == n.id } }
        all.forEach { n ->
            val result = DecisionTracer.trace(n, all, emptyList(), dueDay, zone, inputs = inputs).result
            if (n in inNow) assertTrue("Home shows it in NOW: $result", result.startsWith("NOW"))
            else assertTrue("Home has one entry for the bill, not this one: $result", !result.startsWith("NOW"))
        }
    }
}
