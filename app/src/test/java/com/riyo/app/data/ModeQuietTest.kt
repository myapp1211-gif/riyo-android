package com.riyo.app.data

import com.riyo.app.domain.engine.DigestGenerator
import com.riyo.app.domain.engine.History
import com.riyo.app.domain.engine.HistoryFilter
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.ModeContext
import com.riyo.app.domain.model.SpaceCatalog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Quiet ≠ Don't collect: what a mode holds back is captured, kept, findable and counted. Synthetic data only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ModeQuietTest {
    private val f = RepoFixture()
    @After fun tearDown() = f.close()

    private val youtube = "com.google.android.youtube"
    private val sms = "com.google.android.apps.messaging"
    private val focus = ModeContext(AttentionMode.FOCUS, since = 0L)

    @Test fun heldItemsAreStoredWithTheirArrivalMode() = runBlocking {
        f.mode = focus
        val id = f.ingest(youtube, "YouTube", "New video", "A channel you follow posted")
        val n = f.get(id)
        assertTrue(n.heldByMode)
        assertEquals(AttentionMode.FOCUS, n.modeAtArrival)
        assertEquals(AttentionState.OPEN, n.state)                     // quiet is a treatment, not a state
        assertEquals(1, f.all().size)                                   // captured, not dropped
    }

    @Test fun normalModeHoldsNothingBack() = runBlocking {
        val id = f.ingest(youtube, "YouTube", "New video", "A channel you follow posted")
        val n = f.get(id)
        assertFalse(n.heldByMode)
        assertEquals(AttentionMode.NORMAL, n.modeAtArrival)
    }

    @Test fun heldItemsAreInHistoryAndTheDigest() = runBlocking {
        f.mode = focus
        f.ingest(youtube, "YouTube", "New video", "A channel you follow posted")
        f.ingest(youtube, "YouTube", "Live now", "A creator is live")
        val all = f.all()
        val now = System.currentTimeMillis()
        assertEquals(2, History.select(all, HistoryFilter.ALL, "", now).size)
        assertEquals(2, History.select(all, HistoryFilter.KEPT_QUIET, "", now).size)
        val q = DigestGenerator().build(all, 0L, now, catalog = SpaceCatalog.EMPTY).modeQuiet
        assertNotNull(q); q!!
        assertEquals("While you were in Focus", q.title)
        assertEquals(2, q.total)
        assertFalse(q.breakdown.contains("channel"))                     // counts only, never message text
    }

    @Test fun digestHasNoModeCardWhenNothingWasHeld() = runBlocking {
        f.ingest(youtube, "YouTube", "New video", "A channel you follow posted")
        assertNull(DigestGenerator().build(f.all(), 0L, System.currentTimeMillis()).modeQuiet)
    }

    @Test fun countersTrackQuietProtectedAndOverrides() = runBlocking {
        f.mode = focus
        val video = f.ingest(youtube, "YouTube", "New video", "A channel you follow posted")
        val fraud = f.ingest(sms, "Messages", "AX-SBIINB", "Suspicious transaction of Rs 9,999 on your card XX1234. If not done by you, call the bank.")
        assertFalse(f.get(fraud).heldByMode)                          // safety floor sits above the mode
        f.repo.setPinned(video, true)
        f.repo.countModeChange()
        val stats = f.repo.observeStats().first()
        assertEquals(1, stats.sumOf { it.quietedByMode })
        assertEquals(1, stats.sumOf { it.surfacedDespiteMode })
        assertEquals(1, stats.sumOf { it.overridesAfterMode })
        assertEquals(1, stats.sumOf { it.modeChanges })
    }
}
