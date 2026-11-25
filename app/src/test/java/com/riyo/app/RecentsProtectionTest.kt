package com.riyo.app

import android.app.Activity
import android.view.WindowManager
import androidx.activity.ComponentActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Hardening D-8 (option C): thumbnail hidden on Android 13+, FLAG_SECURE below it, nothing in debug builds. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecentsProtectionTest {
    private fun activity(): Activity = Robolectric.buildActivity(ComponentActivity::class.java).create().get()
    private fun secure(a: Activity) = (a.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0

    @Test fun modeBySdk_releaseAndDebug() {
        assertEquals(RecentsProtection.Mode.SECURE_FLAG, RecentsProtection.modeFor(26, debuggable = false))
        assertEquals(RecentsProtection.Mode.SECURE_FLAG, RecentsProtection.modeFor(32, debuggable = false))
        assertEquals(RecentsProtection.Mode.HIDE_RECENTS_THUMBNAIL, RecentsProtection.modeFor(33, debuggable = false))
        assertEquals(RecentsProtection.Mode.HIDE_RECENTS_THUMBNAIL, RecentsProtection.modeFor(35, debuggable = false))
        listOf(26, 32, 33, 35).forEach { assertEquals("debug: $it", RecentsProtection.Mode.NONE, RecentsProtection.modeFor(it, debuggable = true)) }
    }

    @Test fun android13Plus_hidesTheThumbnail_withoutBlockingScreenshots() {
        val a = activity(); var hidden = 0
        val mode = RecentsProtection.apply(a, sdk = 34, debuggable = false, hideThumbnail = { hidden++ })
        assertEquals(RecentsProtection.Mode.HIDE_RECENTS_THUMBNAIL, mode)
        assertEquals(1, hidden)
        assertFalse("screenshots stay possible on 13+", secure(a))
    }

    @Test fun olderAndroid_setsFlagSecure() {
        val a = activity(); var hidden = 0
        assertEquals(RecentsProtection.Mode.SECURE_FLAG, RecentsProtection.apply(a, sdk = 31, debuggable = false, hideThumbnail = { hidden++ }))
        assertTrue(secure(a)); assertEquals(0, hidden)
    }

    @Test fun debugBuild_changesNothing() {
        val a = activity(); var hidden = 0
        assertEquals(RecentsProtection.Mode.NONE, RecentsProtection.apply(a, sdk = 26, debuggable = true, hideThumbnail = { hidden++ }))
        assertEquals(RecentsProtection.Mode.NONE, RecentsProtection.apply(a, sdk = 34, debuggable = true, hideThumbnail = { hidden++ }))
        assertFalse(secure(a)); assertEquals(0, hidden)
    }

    @Test fun ifTheApiIsRefused_itFallsBackToTheStrongerFlag() {
        val a = activity()
        RecentsProtection.apply(a, sdk = 34, debuggable = false, hideThumbnail = { error("refused") })
        assertTrue(secure(a))
    }

    /** Core Amendment D clause (9) and Q-D3: the window follows the switches; a refused thumbnail call protects more. */
    @Test fun appLock_update_setsAndClearsTheFlag_andHidesThePicture() {
        val a = activity(); val hidden = mutableListOf<Boolean>()
        RecentsProtection.update(a, RecentsProtection.Protection(secureFlag = true, hideThumbnail = true), sdk = 34) { _, h -> hidden += h }
        assertTrue(secure(a)); assertEquals(listOf(true), hidden)
        RecentsProtection.update(a, RecentsProtection.Protection(secureFlag = false, hideThumbnail = false), sdk = 34) { _, h -> hidden += h }
        assertFalse(secure(a)); assertEquals(listOf(true, false), hidden)
        RecentsProtection.update(a, RecentsProtection.Protection(secureFlag = false, hideThumbnail = true), sdk = 34) { _, _ -> error("refused") }
        assertTrue("refused: protect more", secure(a))
        RecentsProtection.update(a, RecentsProtection.Protection(secureFlag = true, hideThumbnail = false), sdk = 31) { _, _ -> error("not called below 33") }
        assertTrue(secure(a))
        RecentsProtection.update(a, RecentsProtection.Protection(secureFlag = false, hideThumbnail = false), sdk = 31) { _, _ -> error("not called below 33") }
        assertFalse(secure(a))
    }

    @Test fun theRealActivityCallsIt_andTheTestAppIsDebuggable() {
        val src = java.io.File("src/main/java/com/riyo/app/MainActivity.kt").takeIf { it.exists() } ?: java.io.File("app/src/main/java/com/riyo/app/MainActivity.kt")
        assertTrue(src.readText().contains("RecentsProtection.apply(this)"))
        val a = Robolectric.buildActivity(MainActivity::class.java).get()
        assertTrue("the unit-test build is a debug build, so no flag", (a.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0)
    }
}
