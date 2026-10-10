package com.riyo.app.domain

import android.app.StatusBarManager
import com.riyo.app.domain.shortcuts.Shortcuts
import com.riyo.app.domain.shortcuts.TileKnown
import com.riyo.app.domain.shortcuts.TileRequestOutcome
import com.riyo.app.domain.shortcuts.TileStatus
import com.riyo.app.domain.shortcuts.WidgetStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Shortcuts: evidence-based status, API branching and refusal handling (pure rules, no Android runtime). */
class ShortcutsTest {

    @Test fun outcomeCodesMatchThePlatformConstants() {
        assertEquals(TileRequestOutcome.ADDED, TileRequestOutcome.of(StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED))
        assertEquals(TileRequestOutcome.ALREADY_ADDED, TileRequestOutcome.of(StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED))
        assertEquals(TileRequestOutcome.NOT_ADDED, TileRequestOutcome.of(StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED))
        listOf(
            StatusBarManager.TILE_ADD_REQUEST_ERROR_MISMATCHED_PACKAGE, StatusBarManager.TILE_ADD_REQUEST_ERROR_REQUEST_IN_PROGRESS,
            StatusBarManager.TILE_ADD_REQUEST_ERROR_BAD_COMPONENT, StatusBarManager.TILE_ADD_REQUEST_ERROR_NOT_CURRENT_USER,
            StatusBarManager.TILE_ADD_REQUEST_ERROR_APP_NOT_IN_FOREGROUND, StatusBarManager.TILE_ADD_REQUEST_ERROR_NO_STATUS_BAR_SERVICE, 99,
        ).forEach { assertEquals("code $it", TileRequestOutcome.ERROR, TileRequestOutcome.of(it)) }
    }

    @Test fun addedOrAlreadyAddedConfirmsAndRefusalIsRemembered() {
        TileKnown.entries.forEach { prev ->
            assertEquals(TileKnown.CONFIRMED, Shortcuts.afterRequest(prev, TileRequestOutcome.ADDED))
            assertEquals(TileKnown.CONFIRMED, Shortcuts.afterRequest(prev, TileRequestOutcome.ALREADY_ADDED))
            assertEquals(TileKnown.DECLINED, Shortcuts.afterRequest(prev, TileRequestOutcome.NOT_ADDED))
        }
    }

    @Test fun anErrorSaysNothingAboutThePanel() {
        TileKnown.entries.forEach { prev -> assertEquals(prev, Shortcuts.afterRequest(prev, TileRequestOutcome.ERROR)) }
    }

    @Test fun theTilePromptRuleIsAndroid13() {
        assertEquals(android.os.Build.VERSION_CODES.TIRAMISU, Shortcuts.TILE_REQUEST_MIN_SDK)
        listOf(26, 30, 32).forEach { assertFalse("$it", Shortcuts.tileRequestSupported(it)) }
        listOf(33, 34, 36).forEach { assertTrue("$it", Shortcuts.tileRequestSupported(it)) }
    }

    @Test fun storedNamesRoundTripAndAnythingElseIsUnknown() {
        TileKnown.entries.forEach { assertEquals(it, TileKnown.fromName(it.name)) }
        assertEquals(TileKnown.UNKNOWN, TileKnown.fromName(null))
        assertEquals(TileKnown.UNKNOWN, TileKnown.fromName("ADDED_FOR_SURE"))
    }

    @Test fun beforeAndroid13ThereIsNoPromptOnlyManualSteps() {
        listOf(TileKnown.UNKNOWN, TileKnown.REMOVED, TileKnown.DECLINED).forEach { k ->
            val v = Shortcuts.tileView(sdk = 32, known = k)
            assertFalse("$k", v.askPrimary)
            assertFalse("$k", v.askAgain)
            assertTrue("$k", v.manual)
        }
    }

    @Test fun fromAndroid13UnknownOrRemovedOffersThePrompt() {
        listOf(TileKnown.UNKNOWN, TileKnown.REMOVED).forEach { k ->
            val v = Shortcuts.tileView(sdk = 33, known = k)
            assertTrue("$k", v.askPrimary)
            assertFalse("$k", v.manual)
        }
        assertEquals(TileStatus.REMOVED, Shortcuts.tileView(33, TileKnown.REMOVED).status)
        assertEquals(TileStatus.UNKNOWN, Shortcuts.tileView(36, TileKnown.UNKNOWN).status)
    }

    @Test fun confirmedTileIsNotOfferedAgain() {
        listOf(32, 33, 36).forEach { sdk ->
            val v = Shortcuts.tileView(sdk, TileKnown.CONFIRMED)
            assertEquals(TileStatus.CONFIRMED, v.status)
            assertFalse(v.askPrimary || v.askAgain || v.manual)
        }
    }

    @Test fun afterRefusalManualStepsLeadAndAskingAgainIsOnlyASecondaryChoice() {
        val v = Shortcuts.tileView(33, TileKnown.DECLINED)
        assertEquals(TileStatus.DECLINED, v.status)
        assertFalse(v.askPrimary)
        assertTrue(v.askAgain)
        assertTrue(v.manual)
    }

    @Test fun anErrorIsShownWithManualStepsButNeverHidesAConfirmation() {
        val err = Shortcuts.tileView(33, TileKnown.UNKNOWN, TileRequestOutcome.ERROR)
        assertEquals(TileStatus.ERROR, err.status)
        assertTrue(err.manual)
        assertFalse(err.askPrimary)
        assertEquals(TileStatus.CONFIRMED, Shortcuts.tileView(33, TileKnown.CONFIRMED, TileRequestOutcome.ERROR).status)
    }

    @Test fun widgetPlacementComesOnlyFromTheLauncherCount() {
        val placed = Shortcuts.widgetView(placedCount = 1, pinSupported = false, requested = false)
        assertEquals(WidgetStatus.PLACED, placed.status)
        assertFalse(placed.ask || placed.manual)
        // An accepted request is not placement: still not placed, manual help shown, and the user may tap Try again.
        val requested = Shortcuts.widgetView(placedCount = 0, pinSupported = true, requested = true)
        assertEquals(WidgetStatus.REQUESTED, requested.status)
        assertTrue(requested.ask)
        assertTrue(requested.manual)
    }

    @Test fun unsupportedLauncherGetsManualStepsAndSupportedOneGetsTheButton() {
        val unsupported = Shortcuts.widgetView(0, pinSupported = false, requested = false)
        assertEquals(WidgetStatus.UNSUPPORTED, unsupported.status)
        assertFalse(unsupported.ask)
        assertTrue(unsupported.manual)
        val ready = Shortcuts.widgetView(0, pinSupported = true, requested = false)
        assertEquals(WidgetStatus.NOT_PLACED, ready.status)
        assertTrue(ready.ask)
        assertFalse(ready.manual)
    }
}
