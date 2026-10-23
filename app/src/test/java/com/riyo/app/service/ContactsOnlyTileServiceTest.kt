package com.riyo.app.service

import android.os.Looper
import android.service.quicksettings.Tile
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.engine.ContactsOnly
import com.riyo.app.domain.engine.TimerChoice
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A19-10: a second tile, separate from the mode tile; a tap toggles (subject to the precondition); a reading, not a proof. C-39, C-70 (unit part). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ContactsOnlyTileServiceTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container
    private lateinit var tile: ContactsOnlyTileService
    private val healthy = ContactsOnly.Health(relayOn = true, notificationAccess = true, watching = true, canNotify = true, storageOk = true)

    @Before fun setUp() {
        ContactsOnlyTileService.healthOverride = { healthy }
        runBlocking { c.settings.setContactsOnly(false, 0L, TimerChoice.UNTIL_OFF) }
        tile = Robolectric.buildService(ContactsOnlyTileService::class.java).create().get()
    }

    @After fun tearDown() {
        join()
        ContactsOnlyTileService.healthOverride = null
        runBlocking { c.settings.setContactsOnly(false, 0L, TimerChoice.UNTIL_OFF) }
    }

    private fun join() {
        val f = ContactsOnlyTileService::class.java.getDeclaredField("scope").apply { isAccessible = true }
        val job = (f.get(tile) as kotlinx.coroutines.CoroutineScope).coroutineContext[kotlinx.coroutines.Job]!!
        val deadline = System.currentTimeMillis() + 10_000
        while (job.children.any { it.isActive } && System.currentTimeMillis() < deadline) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) }
    }

    private fun <T> awaitStored(expected: T, read: suspend () -> T) = runBlocking {
        withTimeout(10_000) { while (read() != expected) { shadowOf(Looper.getMainLooper()).idle(); kotlinx.coroutines.delay(10) } }
    }

    @Test fun tapSwitchesOn_withTheDefaultChoice_untilITurnItOff() {
        tile.onClick()
        awaitStored(true) { c.settings.current().contactsOnly.enabled }
        assertEquals(0L, runBlocking { c.settings.current().contactsOnly.untilAt })
    }

    @Test fun tapUsesTheLastUsedChoice() {
        runBlocking { c.settings.setContactsOnly(false, 0L, TimerChoice.ONE_HOUR) }
        val before = System.currentTimeMillis()
        tile.onClick()
        awaitStored(true) { c.settings.current().contactsOnly.enabled }
        val until = runBlocking { c.settings.current().contactsOnly.untilAt }
        assertTrue(until >= before + 3_600_000L && until <= System.currentTimeMillis() + 3_600_000L)
    }

    @Test fun tapSwitchesOff() {
        runBlocking { c.settings.setContactsOnly(true, 0L, null) }
        tile.onClick()
        awaitStored(false) { c.settings.current().contactsOnly.enabled }
    }

    @Test fun tapRefuses_whenRelayIsOff_andChangesNothing() {
        ContactsOnlyTileService.healthOverride = { healthy.copy(relayOn = false) }
        tile.onClick()
        join(); shadowOf(Looper.getMainLooper()).idle()
        assertFalse(runBlocking { c.settings.current().contactsOnly.enabled })
    }

    @Test fun render_showsOnOffAndNotWorking_withoutAnyPermissionOrDialog() {
        tile.onStartListening(); join(); shadowOf(Looper.getMainLooper()).idle()
        assertEquals(Tile.STATE_INACTIVE, tile.qsTile.state)
        runBlocking { c.settings.setContactsOnly(true, 0L, null) }
        tile.onStartListening(); join(); shadowOf(Looper.getMainLooper()).idle()
        assertEquals(Tile.STATE_ACTIVE, tile.qsTile.state)
        ContactsOnlyTileService.healthOverride = { healthy.copy(watching = false) }
        tile.onStartListening(); join(); shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Not working", tile.qsTile.subtitle.toString())
    }
}
