package com.riyo.app.service

import com.riyo.app.domain.engine.GlanceHealth
import com.riyo.app.domain.engine.GlanceSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 2 honesty guard, widget and calm summary: a stale snapshot never says "All clear" once the stored inputs have moved. */
class StaleCalmGuardTest {
    private val clear = GlanceHealth.of(com.riyo.app.domain.engine.VisibilityState.OBSERVING, null, null)
    private fun title(n: Int, h: GlanceHealth) = GlanceSummary(n, 0, 0, 0, 0, h).title

    @Test fun calmSnapshotWithMovedInputs_becomesTheNoClaimWords() {
        assertTrue(clear.allClear)
        assertEquals("All clear", title(0, clear))
        val guarded = calmGuard(clear, needYou = 0, inputsChanged = true)
        assertFalse(guarded.allClear)
        assertEquals("Riyo", title(0, guarded)); assertEquals("Open Riyo", GlanceSummary(0, 0, 0, 0, 0, guarded).line)
    }

    @Test fun unchangedInputs_keepTheCalm() = assertSame(clear, calmGuard(clear, needYou = 0, inputsChanged = false))

    @Test fun aStaleCountViewIsUnchanged() {
        assertSame(clear, calmGuard(clear, needYou = 2, inputsChanged = true))
        assertEquals("2 things need you", title(2, calmGuard(clear, 2, true)))
    }

    @Test fun aBlindNowActionIsNeverReplaced() {
        val blind = GlanceHealth.of(com.riyo.app.domain.engine.VisibilityState.NO_ACCESS, null, null)
        assertSame(blind, calmGuard(blind, needYou = 0, inputsChanged = true))
    }
}
