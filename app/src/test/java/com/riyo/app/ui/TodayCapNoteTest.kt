package com.riyo.app.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.riyo.app.ui.screens.TodayCapNote
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F1: once the Today list is opened with "Show all", Riyo Centre says when it is capped (only then) and leads to History. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TodayCapNoteTest {
    @get:Rule val compose = createComposeRule()

    @Test fun expandedCappedListExplainsAndLeadsToHistory() {
        var opened = 0
        compose.setContent { RiyoTheme { TodayCapNote(total = 75, shown = 60, expanded = true) { opened++ } } }
        compose.onNodeWithText("Showing the newest 60 of 75 from the last 24 hours. History has them all.").assertExists()
        compose.onNodeWithText("History has them all", substring = true).performClick()
        assertEquals(1, opened)
    }

    @Test fun hiddenWhileTheListIsCollapsed_evenWhenCapped() {
        compose.setContent { RiyoTheme { TodayCapNote(total = 75, shown = 60, expanded = false) {} } }
        compose.onAllNodesWithText("Showing the newest", substring = true).assertCountEquals(0)
    }

    @Test fun nothingIsShownWhenEverythingIsListed() {
        compose.setContent { RiyoTheme { TodayCapNote(total = 60, shown = 60, expanded = true) {} } }
        compose.onAllNodesWithText("Showing the newest", substring = true).assertCountEquals(0)
    }

    @Test fun nothingIsShownUnderTheCap() {
        compose.setContent { RiyoTheme { TodayCapNote(total = 12, shown = 12, expanded = true) {} } }
        compose.onAllNodesWithText("Showing the newest", substring = true).assertCountEquals(0)
    }
}
