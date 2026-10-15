package com.riyo.app.ui.dio.home

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Home boundary switch: unset, JVM tests see the shipped Home (so RiyoUiTest's Home assertions hold) while a device
 * or emulator shows the prototype; the visible toggles change it in memory only (no new persistent store).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PrototypeHomeToggleTest {
    @After fun clear() = PrototypeHome.reset()

    @Test fun unset_isOffUnderRobolectric_onOnADevice() {
        PrototypeHome.reset()
        assertFalse(PrototypeHome.wasChosen())
        assertFalse("JVM tests keep the shipped Home", PrototypeHome.isCalm())
        assertTrue("a device or emulator shows the prototype by default", PrototypeHome.defaultOn("google/sdk_gphone64_x86_64/emu64x:15/AE3A.240806.005/12228598:userdebug/dev-keys"))
        assertFalse(PrototypeHome.defaultOn("robolectric"))
    }

    @Test fun theTogglesSwitchHome() {
        PrototypeHome.setCalm(true)
        assertTrue(PrototypeHome.isCalm()); assertTrue(PrototypeHome.wasChosen())
        PrototypeHome.setCalm(false)
        assertFalse(PrototypeHome.isCalm()); assertTrue(PrototypeHome.wasChosen())
        PrototypeHome.reset()
        assertFalse(PrototypeHome.wasChosen())
    }
}
