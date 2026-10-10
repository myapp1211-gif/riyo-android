package com.riyo.app.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.Lifecycle
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.shortcuts.TileKnown
import com.riyo.app.service.RiyoWidget
import com.riyo.app.ui.screens.SettingsScreen
import com.riyo.app.ui.screens.SettingsSection
import com.riyo.app.ui.screens.ShortcutsSection
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The Shortcuts section re-reads the launcher on return, and appears in Settings → System in place of the old tip. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShortcutsSectionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun returningToSettingsPicksUpAWidgetPlacedMeanwhile() {
        val widgets = shadowOf(AppWidgetManager.getInstance(compose.activity))
        widgets.setRequestPinAppWidgetSupported(true)
        compose.setContent { RiyoTheme { ShortcutsSection(tileKnown = TileKnown.UNKNOWN, onTileOutcome = {}) } }
        compose.onNodeWithText("Add to Home screen").assertExists()

        // The user goes to the launcher and places the widget; nothing changes until they come back.
        widgets.bindAppWidgetId(7, ComponentName(compose.activity, RiyoWidget::class.java))
        compose.waitForIdle()
        compose.onAllNodesWithText("On your Home screen", substring = true).assertCountEquals(0)

        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        compose.onNodeWithText("On your Home screen", substring = true).assertExists()
        compose.onAllNodesWithText("Add to Home screen").assertCountEquals(0)
    }

    @Test fun settingsSystemShowsTheShortcutsSectionAndNotTheOldTip() {
        val app = ApplicationProvider.getApplicationContext<RiyoApplication>()
        val vm = SettingsViewModel(app.container)
        compose.setContent {
            RiyoTheme { SettingsScreen(Nav(rememberNavController()), vm, SettingsSection.SYSTEM) }
        }
        compose.waitUntil(10_000) { vm.settings.value != null }
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Shortcuts"))
        compose.onNodeWithText("Shortcuts").assertExists()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Quick Settings tile"))
        compose.onNodeWithText("Quick Settings tile").assertExists()
        compose.onAllNodesWithText("Tip: add Riyo's", substring = true).assertCountEquals(0)
    }
}
