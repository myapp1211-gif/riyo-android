package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.prefs.SettingsRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** D-8 (OWNER-D8-1017): the one narrow boundary value. Write-once, absent = unknown (0), removed by Erase everything. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ObservingSinceSettingsTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var settings: SettingsRepository

    @Before fun setUp() {
        val store = PreferenceDataStoreFactory.create { File(tmp.root, "prefs.preferences_pb") }
        settings = SettingsRepository(ApplicationProvider.getApplicationContext<android.app.Application>(), store)
    }

    @Test fun absentIsUnknown_firstWriteWins_secondIgnored() = runBlocking {
        assertEquals(0L, settings.current().observingSince)
        settings.recordObservingSince(1_000L)
        settings.recordObservingSince(2_000L)
        assertEquals(1_000L, settings.current().observingSince)
        settings.recordObservingSince(0L)
        assertEquals(1_000L, settings.current().observingSince)
    }

    @Test fun invalidInstantIsNeverStored() = runBlocking {
        settings.recordObservingSince(-5L); settings.recordObservingSince(0L)
        assertEquals(0L, settings.current().observingSince)
    }

    @Test fun eraseEverythingClearsIt() = runBlocking {
        settings.recordObservingSince(1_000L)
        settings.eraseAll()
        assertEquals(0L, settings.current().observingSince)
        settings.recordObservingSince(3_000L)
        assertEquals("a fresh start after erase records its own instant", 3_000L, settings.current().observingSince)
    }
}
