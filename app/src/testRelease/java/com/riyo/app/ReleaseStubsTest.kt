package com.riyo.app

import androidx.test.core.app.ApplicationProvider
import com.riyo.app.service.PilotCrashHook
import com.riyo.app.service.PilotLog
import com.riyo.app.service.PilotUsage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Runs only against the RELEASE variant (`./gradlew testReleaseUnitTest --tests "*ReleaseStubsTest"`): the pilot stubs
 * from src/release are inert, and the content-free health log still works exactly as before.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ReleaseStubsTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test fun stubsAreInert_writeNothing_andCleanUpWhatAnOlderBuildLeft() {
        val usage = File(context.filesDir, "pilot/usage.tsv").apply { parentFile!!.mkdirs(); writeText("2026-10-01\topens\t3\n") }
        val report = File(context.cacheDir, "pilot/riyo-pilot.json").apply { parentFile!!.mkdirs(); writeText("{}") }
        PilotUsage.init(context); PilotUsage.started(); PilotUsage.screen("home"); PilotUsage.stopped(); PilotUsage.clear()
        assertFalse("an old usage log is removed", usage.exists())
        assertFalse("an old report folder is removed", report.parentFile!!.exists())
        PilotUsage.started(); PilotUsage.screen("people")
        assertFalse("nothing is written", usage.exists())
        assertFalse(File(context.cacheDir, "pilot").exists())
    }

    @Test fun crashHook_installsNoHandler() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        PilotCrashHook.install()
        assertSame(before, Thread.getDefaultUncaughtExceptionHandler())
    }

    @Test fun healthLog_stillWorksInRelease_asBefore() {
        PilotLog.init(context)
        PilotLog.event("listener_connected", "x")
        val kinds = PilotLog.read().map { it.kind }
        assertTrue(kinds.toString(), "app_start" in kinds && "listener_connected" in kinds)
        assertTrue(File(context.filesDir, "pilot/health.log").exists())
    }

    @Test fun reporterStub_offersOnlyTextAndShare_neitherBuildsAReport() {
        val names = com.riyo.app.data.repository.PilotReporter::class.java.declaredMethods.map { it.name.substringBefore('$') }.toSet()
        assertEquals(setOf("text", "share"), names)
    }
}
