package com.riyo.app.service

import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.engine.RebindPolicy
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

/** 0.57.2: the real listener asks to be bound again on disconnect, and only when it should. Synthetic state only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RebindOnDisconnectTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val requests = AtomicInteger()
    private var now = 1_000_000L
    private lateinit var originalRequester: (android.content.Context) -> Unit
    private lateinit var originalPolicy: RebindPolicy

    @Before fun setUp() {
        originalRequester = RebindControl.requester; originalPolicy = RebindControl.policy
        RebindControl.requester = { requests.incrementAndGet() }
        RebindControl.policy = RebindPolicy { now }
        RebindControl.rebindOnDisconnect = true
    }

    @After fun tearDown() { RebindControl.requester = originalRequester; RebindControl.policy = originalPolicy; RebindControl.rebindOnDisconnect = true }

    private fun grant(on: Boolean) {
        val flat = android.content.ComponentName(app, RiyoNotificationListener::class.java).flattenToString()
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", if (on) flat else "")
    }

    private fun state(processing: Boolean, locked: Boolean) = runBlocking {
        app.container.settings.setProcessingEnabled(processing); app.container.settings.setCaptureLocked(locked)
    }

    private fun disconnectAndWait(expectRequest: Boolean): Int {
        val listener = Robolectric.buildService(RiyoNotificationListener::class.java).create().get()
        listener.onListenerDisconnected()
        val until = System.currentTimeMillis() + (if (expectRequest) 5_000 else 700)
        while (requests.get() == 0 && System.currentTimeMillis() < until) Thread.sleep(25)
        Thread.sleep(150)     // let a wrongly-made second request show up
        return requests.get()
    }

    @Test fun accessGranted_running_requestsOneRebind() {
        grant(true); state(processing = true, locked = false)
        assertEquals(1, disconnectAndWait(true))
    }

    @Test fun accessRevoked_requestsNothing() {
        grant(false); state(processing = true, locked = false)
        assertEquals(0, disconnectAndWait(false))
    }

    @Test fun pausedByTheUser_requestsNothing() {
        grant(true); state(processing = false, locked = false)
        assertEquals(0, disconnectAndWait(false))
    }

    @Test fun captureLocked_beforeSetupOrDuringErase_requestsNothing() {
        grant(true); state(processing = true, locked = true)
        assertEquals(0, disconnectAndWait(false))
    }

    @Test fun aConnectResetsTheBackOff() {
        repeat(5) { RebindControl.policy.tryRequest(); now += 30_000 }
        assertFalse(RebindControl.policy.tryRequest() != null)
        RebindControl.connected()
        assertTrue(RebindControl.policy.tryRequest() != null)
    }

    @Test fun logsOnlyReasonAndCount_noPackageOrContent() {
        grant(true); state(processing = true, locked = false)
        disconnectAndWait(true)
        val e = PilotLog.read().last { it.kind == "rebind_requested" }
        assertEquals("disconnected n=1", e.detail)
    }
}
