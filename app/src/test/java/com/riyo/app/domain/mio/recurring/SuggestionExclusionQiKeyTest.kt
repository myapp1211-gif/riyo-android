package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.mio.recurring.RecurringTestKit.CFG
import com.riyo.app.domain.mio.recurring.RecurringTestKit.d
import com.riyo.app.domain.mio.recurring.RecurringTestKit.monthly23
import com.riyo.app.domain.mio.recurring.RecurringTestKit.series
import com.riyo.app.domain.mio.recurring.RecurringTestKit.zone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mio MB-2 T-14 (plan R5; E-4, OQ-9 a): a kept record left with an old key (a failed re-key) is not suggested again, by the Q-I
 * key of its own name worked out in memory. Nothing is written (a pure function), and no old key is kept.
 */
class SuggestionExclusionQiKeyTest {
    private val payments = series("Prime Shop", d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23))
    private val notice = AutopayNotice("prime shop", "Prime Shop", d(2026, 11, 20))

    @Test fun aRecordWithAnOldKeyStillExcludesItsShop() {
        val old = monthly23("p", "Prime Shop").copy(merchantKey = "primeshop")
        val s = RecurringSuggestions.compute(payments, listOf(notice), listOf(old), { false }, CFG, zone)
        assertTrue(s.subscriptions.isEmpty())
        assertTrue(s.autopay.isEmpty())
        assertEquals("primeshop", old.merchantKey)                                             // the stored key is not changed here
    }

    @Test fun negativeControl_aRecordOfAnotherNameDoesNotExclude() {
        val other = monthly23("o", "Other Shop").copy(merchantKey = "primeshop")
        val s = RecurringSuggestions.compute(payments, listOf(notice), listOf(other), { false }, CFG, zone)
        assertEquals(listOf("prime shop"), s.subscriptions.map { it.merchantKey })
        assertEquals(listOf("prime shop"), s.autopay.map { it.merchantKey })
    }
}
