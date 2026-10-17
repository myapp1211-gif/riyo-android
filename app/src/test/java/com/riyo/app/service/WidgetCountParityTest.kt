package com.riyo.app.service

import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.engine.AttentionInputs
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.engine.GlanceSummary
import com.riyo.app.domain.engine.Obligations
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.ui.HomeUiModel
import com.riyo.app.ui.Protection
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
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import java.time.ZoneId

/**
 * The widget and the calm summary say Home's count from the real stores (owner 2026-10-11). The PD-4 AutoPay chain (one
 * payment announced by three alerts; see BillAutopayChainTest, placeholder digits only) is three NOW items until the user
 * answers "Same bill", then one, on Home and in the widget alike.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetCountParityTest {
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
    private val MESSAGES = "com.google.android.apps.messaging"; private val AMAZON = "in.amazon.mShop.android.shopping"

    /** The three alerts, worded as received, for a payment due on [due] (default the device's 10 Oct: day 10 above). */
    private fun alerts(amount: Int, due: LocalDate = day7.plusDays(3), posted: Long = at(7, 21)) = listOf(
        RawNotification("par-amazon-$amount", AMAZON, "Amazon", "Your AutoPay for Mobile Recharge will happen in the next 24 hours.",
            "Your payment of INR $amount towards Mobile Recharge is due on ${due.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH))} and will be automatically paid from the UPI ending in 0000. Please keep sufficient funds in your account.",
            postedAt = posted),
        RawNotification("par-idfc-$amount", MESSAGES, "Messages", "JM-IDFCFB-S",
            "Your account will be debited with Rs $amount towards Amazon India for the Jio on ${due.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))}. Pause mandate to stop execution. IDFC FIRST Bank",
            postedAt = posted + 3 * 60_000),
        RawNotification("par-rbl-$amount", MESSAGES, "Messages", "JD-RBLBNK-S",
            "Dear Customer, your A/C will be debited for Rs $amount for the Jio mandate to Amazon India on ${due.format(DateTimeFormatter.ofPattern("dd-MM-yy"))}. Kind Regards, Amazon -RBL bank",
            postedAt = posted + 60_000),
    )

    @After fun stop() { runCatching { c.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() } }

    private suspend fun ingested(amount: Int, raws: List<RawNotification> = alerts(amount)): List<RiyoNotification> {
        raws.forEach { assertNotNull("ingested: ${it.key}", c.repository.ingest(it)) }
        return c.repository.observeAll().first()
    }

    /** The inputs exactly as Home's view model and the widget build them, from the real stores. */
    private suspend fun inputs(all: List<RiyoNotification>, now: Long) =
        AttentionInputs.of(all, now, c.settings.current(), c.repository.observeReminders().first(), c.repository.observeRules().first())

    private fun home(all: List<RiyoNotification>, now: Long, inputs: AttentionInputs): Int {
        val snap = Dashboard.build(all, now, zone, mode = ModeContext.NORMAL, reminders = inputs.reminders, billLinks = inputs.billLinks, known = inputs.known)
        return HomeUiModel.build(snap, all, now, { "t" }, "g", "u", AttentionMode.NORMAL, Protection.ON, null,
            model = inputs.model, billLinks = inputs.billLinks).urgent.size
    }

    @Test fun linkedBillsCountOnce_onHomeAndInTheWidget() = runBlocking {
        val all = ingested(301)
        val dueDay = at(10, 9)
        val before = inputs(all, dueDay)
        assertEquals("three alerts, not yet linked: three on Home", 3, home(all, dueDay, before))
        assertEquals("and three in the widget", 3, GlanceSummary.of(all, dueDay, zone = zone, inputs = before).needYou)
        // The user answers every "Same bill?" with yes, the way the Centre does.
        var asked = 0
        while (true) {
            val links = c.settings.current().billLinks
            val q = Obligations.Index(all, zone) { raw -> links[com.riyo.app.data.local.IdHash.of(raw)] }.question(dueDay) { it.title } ?: break
            c.settings.linkBills(q.pairKey, true); check(++asked <= 3)
        }
        val after = inputs(all, dueDay)
        assertEquals("one bill: one on Home", 1, home(all, dueDay, after))
        assertEquals("and one in the widget", 1, GlanceSummary.of(all, dueDay, zone = zone, inputs = after).needYou)
        assertEquals("the old default inputs still said three (the 11 Oct mismatch)", 3, GlanceSummary.of(all, dueDay, zone = zone).needYou)
    }

    @Test fun theWidgetsOwnSummarySaysHomesCount() = runBlocking {
        // Due today (the real clock), so the payment is NOW whatever day the test runs: the comparison is never 0 = 0.
        val all = ingested(302, alerts(302, LocalDate.now(zone), System.currentTimeMillis() - 2 * 3_600_000))
        val s = summary(app)
        val now = System.currentTimeMillis()
        assertTrue("something to compare", s.needYou >= 1)
        assertEquals("the widget's and calm summary's own path (real stores, real clock) says Home's count",
            home(all, now, inputs(all, now)), s.needYou)
    }
}
