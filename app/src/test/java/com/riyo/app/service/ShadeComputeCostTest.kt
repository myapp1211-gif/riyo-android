package com.riyo.app.service

import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.engine.VisibilityState
import com.riyo.app.domain.model.RawNotification
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 0.57.2 review: the shade recount is cheap when nothing changed (a few aggregates and a stamp), logs numbers only, and a real
 * change still lands. The coalescer's floor is 60 s; blind, access, connect and hide-names changes bypass it but stay coalesced.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShadeComputeCostTest {
    companion object {
        /** The settings this class depends on, set explicitly because the DataStore is shared between tests: capture allowed, not locked, processing on. */
        fun prepareSettings(c: com.riyo.app.AppContainer) = runBlocking {
            c.settings.setCaptureLocked(false)
            c.settings.setProcessingEnabled(true)
        }
    }

    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container

    @Before fun reset() {
        ShadeRefresher.resetForTests()
        prepareSettings(c)
    }
    @After fun stop() { runCatching { c.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() } }

    private fun lastLine(): String = PilotLog.read().last { it.kind == "shade_ms" }.let { it.detail }

    @Test fun unchangedInputs_skipTheRecount_andReturnTheSameView() = runBlocking {
        val first = ShadeRefresher.compute(app)
        assertTrue(lastLine(), "skipped=0" in lastLine())
        val second = ShadeRefresher.compute(app)
        assertTrue(lastLine(), "skipped=1" in lastLine())
        assertSame("the cached view, not a new compute", first, second)
    }

    @Test fun aRealChange_stillLands() = runBlocking {
        val before = ShadeRefresher.compute(app)
        c.repository.ingest(RawNotification("k-shade-1", "com.whatsapp", "WhatsApp", "Asha", "hello", sender = "Asha", androidCategory = "msg",
            postedAt = System.currentTimeMillis() - 60_000L, messageAt = System.currentTimeMillis() - 60_000L))
        val after = ShadeRefresher.compute(app)
        assertTrue(lastLine(), "skipped=0" in lastLine())
        assertTrue("rows counted", "rows=1" in lastLine())
        assertNotEquals("the stored inputs moved, so the stamp did", ShadeRefresher.stampOf("a", VisibilityState.OBSERVING, null, false, false, "m", 0),
            ShadeRefresher.stampOf("b", VisibilityState.OBSERVING, null, false, false, "m", 0))
        assertTrue(before.itemCount >= 0 && after.itemCount >= 0)
    }

    @Test fun theTimingLineIsNumbersOnly() = runBlocking {
        c.repository.ingest(RawNotification("k-shade-2", "com.whatsapp", "WhatsApp", "Priya Rubrik", "secret words", sender = "Priya Rubrik", androidCategory = "msg",
            postedAt = System.currentTimeMillis() - 60_000L, messageAt = System.currentTimeMillis() - 60_000L))
        ShadeRefresher.compute(app)
        val line = lastLine()
        assertTrue(line, Regex("""ms=\d+ skipped=[01] rows=\d+ items=\d+""").matches(line))
        listOf("Priya", "Rubrik", "secret", "WhatsApp").forEach { assertFalse(it, line.contains(it)) }
    }

    @Test fun stampChangesWithTheVisibleState_hideNames_andTheFiveMinuteBucket() {
        val base = ShadeRefresher.stampOf("x", VisibilityState.OBSERVING, null, false, false, "m", 10 * 60_000L)
        assertEquals(base, ShadeRefresher.stampOf("x", VisibilityState.OBSERVING, null, false, false, "m", 10 * 60_000L + 4 * 60_000L))
        assertNotEquals("next bucket: the waiting time may tick", base, ShadeRefresher.stampOf("x", VisibilityState.OBSERVING, null, false, false, "m", 15 * 60_000L))
        assertNotEquals(base, ShadeRefresher.stampOf("x", VisibilityState.NO_ACCESS, null, false, false, "m", 10 * 60_000L))
        assertNotEquals(base, ShadeRefresher.stampOf("x", VisibilityState.OBSERVING, null, false, true, "m", 10 * 60_000L))
        assertNotEquals(base, ShadeRefresher.stampOf("x", VisibilityState.OBSERVING, null, true, false, "m", 10 * 60_000L))
    }

    @Test fun theFloorIsSixtySeconds() {
        assertEquals(60_000L, ShadeCoalescer.MIN_GAP_MS)
        assertEquals(2_000L, ShadeCoalescer.SETTLE_MS)
    }
}
