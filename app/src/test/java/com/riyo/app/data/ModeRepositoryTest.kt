package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.SpaceTreatment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The mode is a user setting: NORMAL by default, persisted, and restored after a restart. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ModeRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    /** Opens a repository on [file] the way the app does after a restart: a fresh DataStore instance. */
    private fun <T> withRepo(file: File, block: suspend (SettingsRepository) -> T): T {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val store = PreferenceDataStoreFactory.create(scope = scope) { file }
            return runBlocking { block(SettingsRepository(ApplicationProvider.getApplicationContext(), store)) }
        } finally {
            // Wait until the old DataStore has really let go of the file: a plain cancel() finishes later, and reopening
            // the same file before then fails ("multiple DataStores active") depending on timing.
            runBlocking { scope.coroutineContext[kotlinx.coroutines.Job]!!.cancelAndJoin() }
        }
    }

    private fun file() = File(tmp.root, "modes-${System.nanoTime()}.preferences_pb")

    @Test fun defaultIsNormal() {
        val mode = withRepo(file()) { it.current().mode }
        assertEquals(AttentionMode.NORMAL, mode.mode)
        assertEquals(SpaceTreatment.LET_THROUGH, mode.settings.treatmentFor(AttentionMode.NORMAL, Category.SOCIAL.name))
    }

    @Test fun modeSurvivesARestart() {
        val f = file()
        withRepo(f) { assertTrue(it.setMode(AttentionMode.FOCUS, at = 1234L)) }
        val restored = withRepo(f) { it.current().mode }
        assertEquals(AttentionMode.FOCUS, restored.mode)
        assertEquals(1234L, restored.since)
    }

    @Test fun settingTheSameModeIsNotAChange() {
        withRepo(file()) {
            assertTrue(it.setMode(AttentionMode.WORK))
            assertFalse(it.setMode(AttentionMode.WORK))
            assertTrue(it.setMode(AttentionMode.NORMAL))
        }
    }

    @Test fun spaceTreatmentsPersistAndReset() {
        val f = file()
        withRepo(f) {
            it.setSpaceTreatment(AttentionMode.FOCUS, Category.SOCIAL.name, SpaceTreatment.LET_THROUGH)
            it.setSpaceTreatment(AttentionMode.WORK, "custom:abc", SpaceTreatment.QUIET)
        }
        withRepo(f) {
            val s = it.current().mode.settings
            assertEquals(SpaceTreatment.LET_THROUGH, s.treatmentFor(AttentionMode.FOCUS, Category.SOCIAL.name))
            assertTrue(s.isAdjusted(AttentionMode.FOCUS, Category.SOCIAL.name))
            assertEquals(SpaceTreatment.QUIET, s.treatmentFor(AttentionMode.WORK, "custom:abc"))
            // Other modes keep their defaults.
            assertEquals(SpaceTreatment.QUIET, s.treatmentFor(AttentionMode.SLEEP, Category.SOCIAL.name))
            it.setSpaceTreatment(AttentionMode.FOCUS, Category.SOCIAL.name, null)
            assertEquals(SpaceTreatment.QUIET, it.current().mode.settings.treatmentFor(AttentionMode.FOCUS, Category.SOCIAL.name))
        }
    }

    @Test fun normalCannotBeAdjusted() {
        withRepo(file()) {
            it.setSpaceTreatment(AttentionMode.NORMAL, Category.SOCIAL.name, SpaceTreatment.QUIET)
            assertEquals(SpaceTreatment.LET_THROUGH, it.current().mode.settings.treatmentFor(AttentionMode.NORMAL, Category.SOCIAL.name))
        }
    }
}
