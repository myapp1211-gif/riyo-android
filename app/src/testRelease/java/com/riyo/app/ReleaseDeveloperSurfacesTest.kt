package com.riyo.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.ui.dio.freeze.isDebuggableBuild
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Runs only against the RELEASE variant (`./gradlew testReleaseUnitTest --tests "*ReleaseDeveloperSurfacesTest"`): the release
 * build is not debuggable (so every developer-surface gate is closed) and its Diagnostics screen is the empty stub.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReleaseDeveloperSurfacesTest {
    @Test fun theReleaseBuildIsNotDebuggable_soEveryDeveloperSurfaceGateIsClosed() {
        assertFalse(isDebuggableBuild(ApplicationProvider.getApplicationContext<Application>()))
    }

    @Test fun diagnosticsScreenIsTheEmptyStub_inRelease() {
        val methods = Class.forName("com.riyo.app.ui.screens.DiagnosticsScreenKt").declaredMethods.map { it.name }.filterNot { it.contains('$') }.toSet()
        assertEquals("only the stub composable exists in release", setOf("DiagnosticsScreen"), methods)
    }
}
