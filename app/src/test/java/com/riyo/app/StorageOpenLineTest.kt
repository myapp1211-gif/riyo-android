package com.riyo.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * X3 step 1 (KEY_SIDE_FINDINGS_X1_X4_2026-11-25 section 4.4) with Y3 step 1 (Y1_Y5_CHECK_2026-11-25 section 4.3; Y3-1 replaces
 * X3-1 to X3-3 with the two added numbers): the start-up storage open health line is numbers only. Plain JUnit.
 */
class StorageOpenLineTest {
    @Test fun x3_1_y3_1_aFastOpen_leavesNoLine() {
        assertNull(storageOpenLine(1_999, 1_500, 300, 100))
        assertNull(storageOpenLine(0, 0, 0, 0))
    }

    @Test fun x3_2_y3_1_aSlowOpen_leavesTheMillisecondsOnly() {
        assertEquals("total_ms=2500 salt_ms=2100 open_ms=300 room_ms=100", storageOpenLine(2_500, 2_100, 300, 100))
        assertEquals("the threshold itself counts", "total_ms=2000 salt_ms=0 open_ms=0 room_ms=0", storageOpenLine(SLOW_STORAGE_OPEN_MS, 0, 0, 0))
    }

    @Test fun x3_3_y3_1_everyLine_isNumbersOnly() {
        val shape = Regex("^total_ms=\\d+ salt_ms=\\d+ open_ms=\\d+ room_ms=\\d+$")
        listOf(listOf(2_000L, 1L, 0L, 0L), listOf(2_001L, 2_000L, 1L, 0L), listOf(65_000L, 64_000L, 500L, 400L), listOf(3_600_000L, 10L, 20L, 30L)).forEach { (t, s, o, r) ->
            val l = storageOpenLine(t, s, o, r)!!
            assertTrue(l, shape.matches(l))
        }
    }
}
