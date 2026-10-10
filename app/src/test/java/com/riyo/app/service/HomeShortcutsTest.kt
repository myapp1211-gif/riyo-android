package com.riyo.app.service

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.domain.shortcuts.TileKnown
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Widget presence from the launcher, pin support, API gate for the tile prompt, and the stored tile knowledge. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeShortcutsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun widgetCountFollowsWhatTheLauncherHolds() {
        assertEquals(0, HomeShortcuts.widgetCount(context))
        shadowOf(AppWidgetManager.getInstance(context)).bindAppWidgetId(42, ComponentName(context, RiyoWidget::class.java))
        assertEquals(1, HomeShortcuts.widgetCount(context))
    }

    @Test fun unsupportedLauncherIsReportedAndNoRequestIsAccepted() {
        shadowOf(AppWidgetManager.getInstance(context)).setRequestPinAppWidgetSupported(false)
        assertFalse(HomeShortcuts.canPinWidget(context))
        assertFalse(HomeShortcuts.requestPinWidget(context))
        assertEquals(0, HomeShortcuts.widgetCount(context))
    }

    @Test fun supportedLauncherIsReported() {
        shadowOf(AppWidgetManager.getInstance(context)).setRequestPinAppWidgetSupported(true)
        assertTrue(HomeShortcuts.canPinWidget(context))
    }

    @Test fun deviceCheckUsesTheSharedRule() {
        // Robolectric runs this test as API 34, so the device check must agree with the shared rule for 34.
        assertEquals(com.riyo.app.domain.shortcuts.Shortcuts.tileRequestSupported(34), HomeShortcuts.canAskForTile())
        assertTrue(HomeShortcuts.canAskForTile())
    }

    @Test fun tileKnowledgeIsStoredUnknownByDefaultAndClearedByErase() = runBlocking {
        val settings = SettingsRepository(context, PreferenceDataStoreFactory.create { tmp.newFile("s.preferences_pb") })
        assertEquals(TileKnown.UNKNOWN, settings.current().tileKnown)
        settings.setTileKnown(TileKnown.CONFIRMED)
        assertEquals(TileKnown.CONFIRMED, settings.current().tileKnown)
        settings.setTileKnown(TileKnown.REMOVED)
        assertEquals(TileKnown.REMOVED, settings.current().tileKnown)
        settings.eraseAll()
        assertEquals(TileKnown.UNKNOWN, settings.current().tileKnown)
    }
}
