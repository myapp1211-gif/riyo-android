package com.riyo.app.domain

import com.riyo.app.domain.engine.RelayHealth
import com.riyo.app.domain.engine.RelayHealth.Block
import com.riyo.app.domain.engine.VisibilityState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** MC-1 health gate (OWNER-CAPTURE-RULINGS-2 (2), OWNER-MC-DIRECTIVE-1012): every condition must hold to clear an original. */
class RelayHealthTest {
    private val healthy = RelayHealth.Input(listenerConnected = true, visibility = VisibilityState.OBSERVING, storageHealthy = true,
        ingestHeld = false, rowReadBack = true, canNotify = true)

    @Test fun allConditionsHold_mayClear() {
        assertTrue(RelayHealth.mayClearOriginal(healthy))
        assertTrue(RelayHealth.blocks(healthy).isEmpty())
    }

    @Test fun anyConditionFails_keepsTheOriginal() {
        val cases = listOf(
            healthy.copy(listenerConnected = false) to Block.NOT_CONNECTED,
            healthy.copy(storageHealthy = false) to Block.STORAGE,
            healthy.copy(ingestHeld = true) to Block.INGEST_FAILED,
            healthy.copy(rowReadBack = false) to Block.ROW_UNREAD,
            healthy.copy(canNotify = false) to Block.CANNOT_NOTIFY,
        )
        cases.forEach { (input, block) ->
            assertFalse("$block", RelayHealth.mayClearOriginal(input))
            assertEquals(listOf(block), RelayHealth.blocks(input))
        }
    }

    /** Only OBSERVING is healthy: paused, no access, disconnected, unknown (incl. reconciling) all keep the original. */
    @Test fun everyVisibilityButObserving_keepsTheOriginal() {
        VisibilityState.entries.filter { it != VisibilityState.OBSERVING }.forEach { v ->
            assertEquals("$v", listOf(Block.NOT_OBSERVING), RelayHealth.blocks(healthy.copy(visibility = v)))
        }
    }

    @Test fun severalFailures_allReported() {
        val all = RelayHealth.Input(false, VisibilityState.UNKNOWN, false, true, false, false)
        assertEquals(Block.entries.toList(), RelayHealth.blocks(all))
    }

    // ------------------------------------------------------------------ S1: IngestHold

    @Test fun oneFailureHolds_threeGoodSavesRelease() {
        val h = com.riyo.app.domain.engine.IngestHold()
        assertFalse(h.holding)
        assertEquals(null, h.succeeded())
        assertEquals(com.riyo.app.domain.engine.IngestHold.Change.HELD, h.failed())
        assertTrue(h.holding)
        assertEquals(null, h.succeeded()); assertEquals(null, h.succeeded())
        assertTrue("two good saves are not enough", h.holding)
        assertEquals(com.riyo.app.domain.engine.IngestHold.Change.RELEASED, h.succeeded())
        assertFalse(h.holding)
    }

    @Test fun aFailureInBetween_resetsTheCount() {
        val h = com.riyo.app.domain.engine.IngestHold()
        h.failed(); h.succeeded(); h.succeeded()
        assertEquals("already held: no second HELD line", null, h.failed())
        h.succeeded(); h.succeeded()
        assertTrue(h.holding)
        assertEquals(com.riyo.app.domain.engine.IngestHold.Change.RELEASED, h.succeeded())
    }

    @Test fun resetOnConnect_startsClean() {
        val h = com.riyo.app.domain.engine.IngestHold()
        h.failed(); h.reset()
        assertFalse(h.holding)
    }
}
