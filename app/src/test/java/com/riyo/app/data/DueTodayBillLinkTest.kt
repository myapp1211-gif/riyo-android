package com.riyo.app.data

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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * OWNER-DUETODAY-PARITY with PD-4: one AutoPay announced by three alerts (placeholder digits only, as in
 * BillAutopayChainTest) is one bill due today in the widget, as on Home, once the user says "Same bill".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DueTodayBillLinkTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container
    private val zone: ZoneId = ZoneId.systemDefault()
    private fun at(day: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 10, day, h, m).atZone(zone).toInstant().toEpochMilli()
    private val MESSAGES = "com.google.android.apps.messaging"; private val AMAZON = "in.amazon.mShop.android.shopping"

    private fun alerts(amount: Int) = listOf(
        RawNotification("dt-amazon-$amount", AMAZON, "Amazon", "Your AutoPay for Mobile Recharge will happen in the next 24 hours.",
            "Your payment of INR $amount towards Mobile Recharge is due on 10 October 2026 and will be automatically paid from the UPI ending in 0000. Please keep sufficient funds in your account.",
            postedAt = at(7, 21)),
        RawNotification("dt-idfc-$amount", MESSAGES, "Messages", "JM-IDFCFB-S",
            "Your account will be debited with Rs $amount towards Amazon India for the Jio on 10/10/2026. Pause mandate to stop execution. IDFC FIRST Bank",
            postedAt = at(8, 0)),
        RawNotification("dt-rbl-$amount", MESSAGES, "Messages", "JD-RBLBNK-S",
            "Dear Customer, your A/C will be debited for Rs $amount for the Jio mandate to Amazon India on 10-10-26. Kind Regards, Amazon -RBL bank",
            postedAt = at(7, 22)),
    )

    @After fun stop() { runCatching { c.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() } }

    private suspend fun inputs(all: List<RiyoNotification>, now: Long) =
        AttentionInputs.of(all, now, c.settings.current(), c.repository.observeReminders().first(), c.repository.observeRules().first())

    private fun homeDueToday(all: List<RiyoNotification>, now: Long, inputs: AttentionInputs): Int {
        val snap = Dashboard.build(all, now, zone, mode = ModeContext.NORMAL, reminders = inputs.reminders, billLinks = inputs.billLinks, known = inputs.known)
        return HomeUiModel.build(snap, all, now, { "t" }, "g", "u", AttentionMode.NORMAL, Protection.ON, null,
            snoozed = AttentionInputs.activeSnoozes(inputs.reminders, now), billLinks = inputs.billLinks)
            .upcoming.count { it.whenLine == "Today" || it.overdue }
    }

    @Test fun linkedBillsAreOneDueToday_inTheWidgetAsOnHome() = runBlocking {
        alerts(501).forEach { assertNotNull(c.repository.ingest(it)) }
        val all = c.repository.observeAll().first()
        val dueDay = at(10, 9)
        var asked = 0
        while (true) {
            val links = c.settings.current().billLinks
            val q = Obligations.Index(all, zone) { raw -> links[com.riyo.app.data.local.IdHash.of(raw)] }.question(dueDay) { it.title } ?: break
            c.settings.linkBills(q.pairKey, true); check(++asked <= 3)
        }
        val inputs = inputs(all, dueDay)
        assertEquals("Home: one bill due today", 1, homeDueToday(all, dueDay, inputs))
        assertEquals("the widget agrees", 1, GlanceSummary.of(all, dueDay, zone = zone, inputs = inputs).dueToday)
        assertEquals("knowing no answers, the widget counted every alert: the old mismatch", 3,
            GlanceSummary.of(all, dueDay, zone = zone, inputs = AttentionInputs.NONE).dueToday)
    }
}
