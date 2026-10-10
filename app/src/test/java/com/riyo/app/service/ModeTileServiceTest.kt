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
