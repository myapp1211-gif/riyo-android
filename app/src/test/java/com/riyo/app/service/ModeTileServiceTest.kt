package com.riyo.app.service

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.shortcuts.TileKnown
import com.riyo.app.domain.shortcuts.TileRequestOutcome
import com.riyo.app.ui.SettingsViewModel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The tile's added / removed callbacks, its unchanged mode switch, and recording an add-tile request's outcome. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ModeTileServiceTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container
    private lateinit var tile: ModeTileService

    @Before fun setUp() = runBlocking {
        c.settings.setTileKnown(TileKnown.UNKNOWN)
        c.settings.setMode(AttentionMode.NORMAL)
        tile = Robolectric.buildService(ModeTileService::class.java).create().get()
    }

    /**
     * Wait (bounded) until the tile's own background work has finished, so none of it outlives this test and runs
     * against the next test's (or a torn-down) database. Its render step hops to the main thread, so keep that moving.
     */
    private fun joinTileWork() {
        val field = ModeTileService::class.java.getDeclaredField("scope").apply { isAccessible = true }
        val job = (field.get(tile) as kotlinx.coroutines.CoroutineScope).coroutineContext[kotlinx.coroutines.Job]!!
        val deadline = System.currentTimeMillis() + 10_000
        while (job.children.any { it.isActive } && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        check(job.children.none { it.isActive }) { "the tile's background work did not finish" }
    }

    @After fun tearDown() {
        joinTileWork()
        runBlocking { c.settings.setMode(AttentionMode.NORMAL) }      // the settings store is shared by every test
    }

    /** The callbacks write on background threads; wait (bounded) until the stored value is what's expected. */
    private fun <T> awaitStored(expected: T, read: suspend () -> T) = runBlocking {
        withTimeout(10_000) {
            while (read() != expected) {
                shadowOf(Looper.getMainLooper()).idle()
                kotlinx.coroutines.delay(25)
            }
        }
        assertEquals(expected, read())
    }

    @Test fun addingTheTileRecordsConfirmed() {
        tile.onTileAdded()
        awaitStored(TileKnown.CONFIRMED) { c.settings.current().tileKnown }
    }

    @Test fun removingTheTileRecordsRemoved() {
        tile.onTileAdded()
        awaitStored(TileKnown.CONFIRMED) { c.settings.current().tileKnown }
        tile.onTileRemoved()
        awaitStored(TileKnown.REMOVED) { c.settings.current().tileKnown }
    }

    /**
     * Regression (intermittent UI-test failures, 11 Oct): a tap's work ran on the tile's own scope with no exception
     * handler, so when its database write failed (here: the database is gone, as after a test's teardown) the exception
     * escaped as an uncaught coroutine failure. kotlinx-coroutines-test then reported it to the next test scope
     * (UncaughtExceptionsBeforeTest in an unrelated Compose UI test). A failure must be contained, like the app scope's.
     */
    @Test fun aFailedTapIsContained_neverEscapesToTheNextTest() {
        kotlinx.coroutines.test.runTest { }      // as in a full run: an earlier test scope has enabled the coroutine-test collector
        c.database.openHelper.writableDatabase.execSQL("DROP TABLE daily_stats")      // the tap's stats write will fail
        tile.onClick()
        joinTileWork()
        kotlinx.coroutines.test.runTest { }      // throws UncaughtExceptionsBeforeTest if the failure escaped
    }

    @Test fun aTapStillMovesToTheNextModeAndWrapsAround() {
        tile.onClick()
        awaitStored(AttentionMode.WORK) { c.settings.current().mode.mode }
        runBlocking { c.settings.setMode(AttentionMode.entries.last()) }
        tile.onClick()
        awaitStored(AttentionMode.NORMAL) { c.settings.current().mode.mode }
    }

    @Test fun tileCallbacksDoNotChangeTheMode() {
        tile.onTileAdded()
        awaitStored(TileKnown.CONFIRMED) { c.settings.current().tileKnown }
        assertEquals(AttentionMode.NORMAL, runBlocking { c.settings.current().mode.mode })
    }

    @Test fun recordingAnErrorKeepsWhatWasKnownAndNotAddedIsDeclined() {
        val vm = SettingsViewModel(c)
        runBlocking { c.settings.setTileKnown(TileKnown.CONFIRMED) }
        vm.recordTileRequest(TileRequestOutcome.ERROR)
        shadowOf(Looper.getMainLooper()).idle()
        awaitStored(TileKnown.CONFIRMED) { c.settings.current().tileKnown }

        vm.recordTileRequest(TileRequestOutcome.NOT_ADDED)
        awaitStored(TileKnown.DECLINED) { c.settings.current().tileKnown }

        vm.recordTileRequest(TileRequestOutcome.ALREADY_ADDED)
        awaitStored(TileKnown.CONFIRMED) { c.settings.current().tileKnown }
    }
}
