package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.mio.recurring.RecurringTestKit.CFG
import com.riyo.app.domain.mio.recurring.RecurringTestKit.d
import com.riyo.app.domain.mio.recurring.RecurringTestKit.series
import com.riyo.app.domain.mio.recurring.RecurringTestKit.zone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mio MB-2 T-15 (plan R5; E-11, Q6-6 and Q-5 a): a shop whose name holds "@" (not a handle) is never offered, in either section. */
class AtShopNotOfferedTest {
    private val monthly = arrayOf(d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23))

    @Test fun anAtShopGivesNoSuggestionNoTwoPaymentLineAndNoAutopaySuggestion() {
        assertEquals("shop@home", merchantKeyOf("shop@home"))                                  // not a handle: it has a key
        val three = RecurringSuggestions.compute(series("shop@home", *monthly), emptyList(), emptyList(), { false }, CFG, zone)
        assertTrue(three.subscriptions.isEmpty())
        val two = RecurringSuggestions.compute(series("shop@home", d(2026, 9, 23), d(2026, 10, 23)), emptyList(), emptyList(), { false }, CFG, zone)
        assertTrue(two.insufficient.isEmpty())
        val auto = RecurringSuggestions.compute(emptyList(), listOf(AutopayNotice("shop@home", "shop@home", d(2026, 11, 20))), emptyList(), { false }, CFG, zone)
        assertTrue(auto.autopay.isEmpty())
    }

    @Test fun negativeControl_theSameShopWithoutTheAtIsOffered() {
        assertEquals(1, RecurringSuggestions.compute(series("shop home", *monthly), emptyList(), emptyList(), { false }, CFG, zone).subscriptions.size)
        assertEquals(1, RecurringSuggestions.compute(series("shop home", d(2026, 9, 23), d(2026, 10, 23)), emptyList(), emptyList(), { false }, CFG, zone).insufficient.size)
        assertEquals(1, RecurringSuggestions.compute(emptyList(), listOf(AutopayNotice("shop home", "shop home", d(2026, 11, 20))), emptyList(), { false }, CFG, zone).autopay.size)
    }

    @Test fun aPaymentHandleAlreadyGivesNoKey() {
        assertNull(merchantKeyOf("98765@ybl"))
    }
}
