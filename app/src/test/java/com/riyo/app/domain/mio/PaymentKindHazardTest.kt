package com.riyo.app.domain.mio

import com.riyo.app.domain.Msg
import com.riyo.app.domain.engine.EventStage
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Master decision (2026-10-23): the Dio PAYMENT "processing then successful" thread used to key on the amount and the same app
 * within 10 days, with no merchant check. Amount alone never joins payments (owner Q2 A). A pair joins only when nothing
 * conflicts (merchant, account last-4, reference id) AND the stage relationship is clear: the same merchant named on both sides,
 * or a shared reference id, or (a merchant missing on one side) the success within the 10 minute lifecycle window.
 */
class PaymentKindHazardTest {
    private val bank = "com.synthetic.bank"
    private var seq = 50_000L
    private fun msg(title: String, text: String, ago: Long): RiyoNotification =
        Msg.run(Msg.app(bank, "Synthetic Bank", title, text, ago)).copy(id = seq++)

    private fun pending(to: String, ago: Long, extra: String = "") = msg("Payment pending", "Your payment of Rs.2,400.00 to $to is processing.$extra", ago)
    private fun ok(to: String?, ago: Long, extra: String = "") =
        msg("Payment successful", "Rs.2,400.00 paid successfully${to?.let { " to $it" } ?: ""}.$extra", ago)

    private fun joined(a: RiyoNotification, b: RiyoNotification): Boolean {
        val t = EventThreads.link(listOf(a, b))
        return t[a.id]?.key != null && t[a.id]?.key == t[b.id]?.key
    }

    @Test fun samePaymentWithTheSameMerchantStillCloses() {
        val p = pending("Lantern Store", 30); val s = ok("Lantern Store", 10)
        assertEquals(EventStage.PAYMENT_SUCCEEDED, EventThreads.link(listOf(p, s)).getValue(s.id).stage)
    }

    @Test fun aSameAmountPaymentAtAnotherMerchantIsASeparateThread() {
        val p = pending("Lantern Store", 30); val s = ok("Other Shop", 10)
        assertNotEquals(EventStage.PAYMENT_SUCCEEDED, EventThreads.link(listOf(p, s))[s.id]?.stage)
        assertEquals(false, joined(p, s))
    }

    @Test fun aConflictingAccountOrReferenceKeepsThemApart() {
        assertEquals(false, joined(pending("Lantern Store", 30, " A/c XX1234"), ok("Lantern Store", 10, " A/c XX9999")))
        assertEquals(false, joined(pending("Lantern Store", 30, " Ref 111111111"), ok("Lantern Store", 10, " Ref 222222222")))
    }

    @Test fun aSharedReferenceTiesThemEvenWithoutAMerchant() {
        assertEquals(true, joined(pending("Lantern Store", 300, " Ref 111111111"), ok(null, 10, " Ref 111111111")))
    }

    @Test fun withoutAMerchantOnOneSideOnlyTheTenMinuteLifecycleWindowJoins() {
        assertEquals(true, joined(pending("Lantern Store", 12), ok(null, 5)))
        assertEquals(false, joined(pending("Lantern Store", 60), ok(null, 5)))
    }

    @Test fun twoOpenPendingPaymentsMakeTheSuccessAmbiguousSoItJoinsNeither() {
        val a = pending("Lantern Store", 12); val b = pending("Other Shop", 8); val s = ok(null, 4)
        val t = EventThreads.link(listOf(a, b, s))
        assertNotEquals(EventStage.PAYMENT_SUCCEEDED, t[s.id]?.stage)
        assertEquals(false, t[s.id]?.key == t[a.id]?.key || t[s.id]?.key == t[b.id]?.key)
    }
}
