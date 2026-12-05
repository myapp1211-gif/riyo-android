package com.riyo.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Master Contract v2.3 #54: "Proof, not promises" never shows an unknown as 0 and never claims more than Android counted. */
class SentProofTest {
    @Test fun zeroIsShownAsZeroBytesSent() {
        val l = SentProof.lines(0)
        assertEquals("0 bytes sent", l.headline)
        assertTrue(l.counted)
        assertTrue(l.detail.startsWith("Since your phone last started"))
    }

    @Test fun unsupportedShowsNoNumber() {
        val l = SentProof.lines(SentProof.UNSUPPORTED)
        assertFalse(l.counted)
        assertEquals("Your phone can't report this", l.headline)
        assertFalse((l.headline + l.detail).any { it.isDigit() })
    }

    @Test fun anyNegativeValueIsTreatedAsUnsupported() = assertFalse(SentProof.lines(-42).counted)

    @Test fun aNonZeroCountIsShownExactlyAndSaysItShouldBeZero() {
        val l = SentProof.lines(2048)
        assertEquals("2,048 bytes sent", l.headline)
        assertTrue(l.detail.contains("2,048 bytes"))
        assertTrue(l.detail.endsWith("so this should be 0."))
    }

    @Test fun oneByteIsSingular() = assertEquals("1 byte", SentProof.bytes(1))

    @Test fun neverClaimsSinceInstall() {
        listOf(0L, 5L, SentProof.UNSUPPORTED).forEach { n ->
            val l = SentProof.lines(n)
            assertFalse((l.headline + l.detail).contains("install", ignoreCase = true))
        }
    }
}
