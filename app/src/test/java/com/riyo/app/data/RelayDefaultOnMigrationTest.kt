package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.prefs.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * V4 Amendment A14 (DRAFT, MC-5): relay coverage moves from an allow-list ("Straight to Riyo" on, off by default) to an
 * opt-out model. On upgrade every app is covered: the user never turned one off. Pull mode keeps its own exceptions.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RelayDefaultOnMigrationTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private lateinit var store: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>
    private lateinit var settings: SettingsRepository

    @Before fun setUp() {
        store = PreferenceDataStoreFactory.create { File(tmp.root, "prefs.preferences_pb") }
        settings = SettingsRepository(context, store)
    }

    /** A14 rev 4 §2.1/§2.9: an upgrade moves nothing until the switch-on; the old per-app list is left stored but no longer a control. */
    @Test fun upgrade_nothingMovesUntilTheSwitchOn_oldListLeftAsIs() = runBlocking {
        store.edit { it[stringSetPreferencesKey("riyo_only_apps")] = setOf("com.whatsapp"); it[stringSetPreferencesKey("pull_exceptions")] = setOf("com.example.shop") }
        settings.migrateToV4()
        val s = settings.current()
        assertFalse("nothing moves before the switch-on, not even a chosen app", s.relayCovers("com.whatsapp"))
        assertFalse(s.relayActive)
        assertEquals(null, s.relayOnSince)
        val p = store.data.first()
        assertEquals("left as stored", setOf("com.whatsapp"), p[stringSetPreferencesKey("riyo_only_apps")])
        assertEquals("left as stored", setOf("com.example.shop"), p[stringSetPreferencesKey("pull_exceptions")])
    }

    /** §2.9 / §2.3: the switch-on (acknowledging the notice) covers every collected app; the first moment is kept. */
    @Test fun switchOn_coversEveryApp_once() = runBlocking {
        settings.acknowledgeRelayNotice(now = 1_000L)
        settings.acknowledgeRelayNotice(now = 5_000L)
        settings.migrateToV4()
        val s = settings.current()
        assertEquals("a later acknowledgement or start never moves it", 1_000L, s.relayOnSince)
        assertTrue(s.relayCovers("org.installed.later")); assertTrue(s.relayActive)
        assertEquals(1_000L, store.data.first()[androidx.datastore.preferences.core.longPreferencesKey("relay_default_on_at")])
    }

    /** §2.1: no per-app switch; Pull mode and its exceptions are no longer a control. */
    @Test fun noPerAppSwitch_pullExceptionsIgnored() = runBlocking {
        settings.acknowledgeRelayNotice(now = 1_000L)
        settings.setPullMode(true); settings.setPullException("com.example.shop", true)
        val s = settings.current()
        assertTrue(s.relayCovers("com.example.shop")); assertTrue(s.relayCovers("com.whatsapp"))
    }

    @Test fun missedCallsSetting_stillReadable() = runBlocking {
        store.edit { it[booleanPreferencesKey("relay_missed_calls")] = false }
        assertFalse("readable; no longer a control (missed calls move, §2.1)", settings.current().relayMissedCalls)
    }
}
