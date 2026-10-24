package com.riyo.app.service

import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.model.RawNotification
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The riyo_settings DataStore is shared by every test in the JVM. Erase Everything leaves capture LOCKED, and a locked capture
 * stores nothing. This pins the cause of the order dependency between SetupReconcileTest and ShadeComputeCostTest: a test that
 * depends on capture must set it itself, and doing so after the polluting state really does let an ingest land.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsLeakGuardTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container

    private fun ingestOne(key: String) = runBlocking {
        c.repository.ingest(RawNotification(key, "com.whatsapp", "WhatsApp", "Asha", "hello", sender = "Asha", androidCategory = "msg",
            postedAt = System.currentTimeMillis() - 60_000L, messageAt = System.currentTimeMillis() - 60_000L))
    }

    @Test fun aLockedCaptureStoresNothing_andPreparingTheSettingsLetsItLand() {
        runBlocking { c.settings.eraseAll() }                 // the state the leaking test used to leave behind
        assertEquals("locked capture stores nothing", null, ingestOne("leak-1"))
        ShadeComputeCostTest.prepareSettings(c)               // what the dependent test now does for itself
        assertEquals(true, ingestOne("leak-2") != null)
        runBlocking { c.settings.eraseAll(); c.settings.setCaptureLocked(false) }
    }
}
