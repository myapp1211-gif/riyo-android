package com.riyo.app.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.riyo.app.domain.shortcuts.Shortcuts
import com.riyo.app.domain.shortcuts.TileKnown
import com.riyo.app.domain.shortcuts.TileRequestOutcome
import com.riyo.app.ui.screens.ShortcutsCard
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Settings → Shortcuts: prompts only on a tap, truthful status, manual fallbacks. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShortcutsCardTest {
    @get:Rule val compose = createComposeRule()

    private var widgetAsks = 0
    private var tileAsks = 0

    private fun show(placed: Int = 0, pinSupported: Boolean = true, requested: Boolean = false, sdk: Int = 34,
                     known: TileKnown = TileKnown.UNKNOWN, outcome: TileRequestOutcome? = null) {
        compose.setContent {
            RiyoTheme {
                ShortcutsCard(
                    widget = Shortcuts.widgetView(placed, pinSupported, requested),
                    tile = Shortcuts.tileView(sdk, known, outcome),
                    onAddWidget = { widgetAsks++ },
                    onAddTile = { tileAsks++ },
                )
            }
        }
    }

    @Test fun showingTheCardNeverPromptsOnItsOwn() {
        show()
        compose.waitForIdle()
        assertEquals(0, widgetAsks)
        assertEquals(0, tileAsks)
    }

    @Test fun eachButtonPromptsOncePerTap() {
        show()
        compose.onNodeWithText("Add to Home screen").performClick()
        compose.onNodeWithText("Add to Quick Settings").performClick()
        assertEquals(1, widgetAsks)
        assertEquals(1, tileAsks)
    }

    @Test fun placedWidgetAndConfirmedTileOfferNoButtons() {
        show(placed = 1, known = TileKnown.CONFIRMED)
        compose.onAllNodesWithText("Add to Home screen").assertCountEquals(0)
        compose.onAllNodesWithText("Add to Quick Settings").assertCountEquals(0)
        compose.onAllNodesWithText("Ask again").assertCountEquals(0)
        compose.onNodeWithText("On your Home screen", substring = true).assertExists()
        compose.onNodeWithText("Android last reported the tile as added", substring = true).assertExists()
    }

    @Test fun afterRefusalManualStepsShowAndOnlyAnExplicitTapAsksAgain() {
        show(known = TileKnown.DECLINED)
        compose.onAllNodesWithText("Add to Quick Settings").assertCountEquals(0)
        compose.onNodeWithText("drag Riyo’s", substring = true).assertExists()
        assertEquals(0, tileAsks)
        compose.onNodeWithText("Ask again").performClick()
        assertEquals(1, tileAsks)
    }

    @Test fun beforeAndroid13TheTileHasManualStepsOnly() {
        show(sdk = 32)
        compose.onAllNodesWithText("Add to Quick Settings").assertCountEquals(0)
        compose.onAllNodesWithText("Ask again").assertCountEquals(0)
        compose.onNodeWithText("drag Riyo’s", substring = true).assertExists()
    }

    @Test fun unknownTileIsSaidToBeUnknown() {
        show(known = TileKnown.UNKNOWN)
        compose.onNodeWithText("doesn’t know whether the tile is there", substring = true).assertExists()
    }

    @Test fun unsupportedLauncherOrAcceptedRequestGetsManualStepsNotAPlacementClaim() {
        show(pinSupported = false)
        compose.onAllNodesWithText("Add to Home screen").assertCountEquals(0)
        compose.onNodeWithText("Touch and hold an empty spot", substring = true).assertExists()
        compose.onAllNodesWithText("On your Home screen", substring = true).assertCountEquals(0)
    }

    @Test fun afterACancelledWidgetRequestTheUserCanTapTryAgain() {
        show(requested = true)
        compose.onNodeWithText("tap Try again", substring = true).assertExists()
        compose.onNodeWithText("Touch and hold an empty spot", substring = true).assertExists()
        compose.onAllNodesWithText("On your Home screen", substring = true).assertCountEquals(0)
        assertEquals(0, widgetAsks)
        compose.onNodeWithText("Try again").performClick()
        assertEquals(1, widgetAsks)
    }

    @Test fun theTileExplanationIsShownOnce() {
        show()
        compose.onAllNodesWithText("moves Riyo to the next attention mode", substring = true).assertCountEquals(1)
    }
}
