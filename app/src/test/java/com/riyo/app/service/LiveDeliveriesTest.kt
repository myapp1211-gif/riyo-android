package com.riyo.app.service

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * MC-5 D3 de-duplication and N2 (FABLE-MC5-ALERTFIX-LANDED-1016 review): a second delivery of the same post is still dropped,
 * but when its text differs from the first (D4: one binding may read it redacted) that is told apart, content-free.
 */
class LiveDeliveriesTest {
    @Before fun setUp() = LiveDeliveries.clearForTests()
    @After fun tearDown() = LiveDeliveries.clearForTests()

    private val fpA = LiveDeliveries.fingerprint("Asha", "Are we still on for dinner?")
    private val fpB = LiveDeliveries.fingerprint("Asha", "Contents hidden")

    @Test fun sameText_isADuplicate() {
        assertEquals(LiveDeliveries.Delivery.FIRST, LiveDeliveries.check("k", 100L, 1_000L, fpA))
        assertEquals(LiveDeliveries.Delivery.DUPLICATE, LiveDeliveries.check("k", 100L, 2_000L, fpA))
    }

    @Test fun differentText_isADuplicate_thatIsToldApart() {
        assertEquals(LiveDeliveries.Delivery.FIRST, LiveDeliveries.check("k", 100L, 1_000L, fpA))
        assertEquals(LiveDeliveries.Delivery.DUPLICATE_TEXT_DIFFERS, LiveDeliveries.check("k", 100L, 2_000L, fpB))
        // The first delivery still wins (behaviour unchanged): a third copy is compared with the first.
        assertEquals(LiveDeliveries.Delivery.DUPLICATE, LiveDeliveries.check("k", 100L, 3_000L, fpA))
    }

    @Test fun newPostTime_orBeyondTheWindow_isANewDelivery() {
        assertEquals(LiveDeliveries.Delivery.FIRST, LiveDeliveries.check("k", 100L, 1_000L, fpA))
        assertEquals(LiveDeliveries.Delivery.FIRST, LiveDeliveries.check("k", 200L, 2_000L, fpB))
        assertEquals(LiveDeliveries.Delivery.FIRST, LiveDeliveries.check("k", 200L, 2_000L + LiveDeliveries.WINDOW_MS + 1, fpB))
    }

    @Test fun textDiffers_isReportedOncePerConnection_separatelyFromPlainDuplicates() {
        assertTrue(LiveDeliveries.reportOnce())
        assertTrue(LiveDeliveries.reportTextDiffersOnce())
        assertFalse(LiveDeliveries.reportTextDiffersOnce())
        LiveDeliveries.connected()
        assertTrue(LiveDeliveries.reportTextDiffersOnce())
    }

    @Test fun fingerprint_coversTitleAndText() {
        assertEquals(fpA, LiveDeliveries.fingerprint("Asha", "Are we still on for dinner?"))
        assertNotEquals(fpA, fpB)
        assertNotEquals(LiveDeliveries.fingerprint("Asha", "x"), LiveDeliveries.fingerprint("Ravi", "x"))
        assertNotEquals(LiveDeliveries.fingerprint("ab", "c"), LiveDeliveries.fingerprint("a", "bc"))
        assertEquals(LiveDeliveries.fingerprint(null, null), LiveDeliveries.fingerprint(null, null))
    }
}
