package com.riyo.app.ui.dio.dial

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasText
import com.riyo.app.ui.dio.dial.home.DioLookCopy
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.ui.RiyoApp
import com.riyo.app.ui.dio.dial.home.DialText
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/**
 * C1, in the real app with the real bottom bar and the device configuration: on a device the Dio tab shows the dial home
 * (PrototypeHome.defaultOn() is true unless the build fingerprint is "robolectric"), Home shows the calm Home (owner decision OWNER-CALM-HOME-1017). Tapping Home
 * from any tab, after the dial's own state was changed, must show Home and not the dial.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class HomeTabWithDialTest {
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private var fingerprint: String? = null

    @Before fun asDevice() {
        com.riyo.app.ui.dio.PrototypeMarkers.shownByDefault = true
        fingerprint = android.os.Build.FINGERPRINT
        ReflectionHelpers.setStaticField(android.os.Build::class.java, "FINGERPRINT", "google/emulator/generic:14/test-keys")
    }

    @After fun restore() {
        com.riyo.app.ui.dio.PrototypeMarkers.shownByDefault = false
        ReflectionHelpers.setStaticField(android.os.Build::class.java, "FINGERPRINT", fingerprint) }

    private fun start() {
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "${app.packageName}/com.riyo.app.service.RiyoNotificationListener")
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(true, System.currentTimeMillis())
        runBlocking {
            app.container.settings.setOnboardingDone(true); app.container.profile.save("Test", java.time.LocalDate.of(1990, 1, 1))
            app.container.repository.loadDemoData()
            kotlinx.coroutines.withTimeout(30_000) { app.container.settings.settings.first { it.processingEnabled } }
        }
        compose.setContent { RiyoTheme(dark = false) { RiyoApp() } }
        compose.mainClock.advanceTimeBy(1_500)
    }

    private fun tab(label: String) {
        // The bottom bar may not be composed yet right after start() under load: wait for it (bounded) instead of a fixed advance.
        // Restated in the Look 2 build (Look 2 plan R5 P-05): by the slot's tag and spoken name (the bounded wait is kept).
        com.riyo.app.look2.Look2Bar.tap(compose, label)
        compose.mainClock.advanceTimeBy(1_500)
    }

    private fun texts(): String = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().flatMap { r ->
        fun w(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            (n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.map { it.text }.orEmpty()) + n.children.flatMap { w(it) }
        w(r)
    }.take(60).joinToString(" | ")

    /**
     * The dial home is showing. Its header may be scrolled out of the lazy list (the tab keeps its scroll on purpose), so
     * look for it, scrolling back up a few times, before saying it is not there.
     */
    private fun onDial(): Boolean {
        repeat(6) {
            if (compose.onAllNodes(hasText(DialText.INFO_LABEL)).fetchSemanticsNodes().isNotEmpty()) return true
            runCatching { compose.onAllNodes(androidx.compose.ui.test.hasScrollAction()).onFirst().performScrollToNode(hasText(DialText.INFO_LABEL)) }
            compose.mainClock.advanceTimeBy(300)
        }
        return compose.onAllNodes(hasText(DialText.INFO_LABEL)).fetchSemanticsNodes().isNotEmpty()
    }

    @Test fun homeTabShowsHomeNotTheDial() {
        start()
        assertTrue("Home first", !onDial())
        tab("Dio")
        compose.waitUntil(30_000) { onDial() }
        // change the dial's own screen state (the emulator run kept this state): scroll down and open the settled group
        compose.mainClock.advanceTimeBy(2_000)
        runCatching {
            compose.onNode(androidx.compose.ui.test.hasScrollAction()).performScrollToNode(hasText(DioLookCopy.QUIETLY_HANDLED))
            compose.onNode(hasText(DioLookCopy.QUIETLY_HANDLED)).performClick()
        }
        listOf("Fio", "Lio", "Mio", "Dio").forEach { other ->
            tab(other)
            tab("Home")
            assertEquals("Home from $other still shows the dial: ${texts()}", false, onDial())
            tab("Dio")
            assertTrue("Dio tab shows the dial again after $other: ${texts()}", onDial())
        }
        tab("Home")
        assertEquals("Home straight from Dio", false, onDial())
    }

    private fun back() { compose.activity.onBackPressedDispatcher.onBackPressed(); compose.mainClock.advanceTimeBy(1_500) }

    /** Waits (bounded, generous) for the lazy list to compose [label], scrolling to it; retries because load can delay the content. */
    private fun scrollTo(label: String) {
        repeat(40) {
            if (compose.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty()) return
            runCatching {
                compose.onAllNodes(androidx.compose.ui.test.hasScrollAction()).onFirst().performScrollToNode(hasText(label))
            }
            compose.mainClock.advanceTimeBy(500)
            compose.waitForIdle()
            Thread.sleep(250)   // real time too: the data behind the list loads off the UI thread, slower when the machine is busy
        }
        org.junit.Assert.fail("never found '$label': ${texts()}")
    }

    /** The doors (Areas, Apps, ...) live in the Dio tab's overflow menu now. */
    private fun clickEntry(label: String) {
        compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("More Dio options")).onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasText(label)).onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()
    }

    /** The emulator route: go deep inside the Dio tab, come back, hop through other tabs, then Home. */
    @Test fun homeTabAfterDeepWalkInsideDio() {
        start()
        tab("Dio")
        compose.waitUntil(30_000) { onDial() }
        // the content (entries, rows) only exists once the world has loaded
        compose.waitUntil(60_000) { compose.onAllNodes(hasText(DialText.LOADING)).fetchSemanticsNodes().isEmpty() }
        compose.onNode(hasText(DialText.INFO_LABEL)).performClick()                 // the guide sheet
        compose.waitUntil(30_000) { compose.onAllNodes(hasText("Done")).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(hasText("Done")).onLast().performClick()
        repeat(4) { compose.mainClock.advanceTimeBy(500); compose.waitForIdle() }          // let the sheet leave; not asserted
        clickEntry("Areas")
        back()
        clickEntry("Search")
        back()
        listOf("Fio", "Lio", "Mio", "Dio", "Fio").forEach { tab(it) }
        tab("Home")
        assertEquals("Home after a deep walk: ${texts()}", false, onDial())
        back()
        assertEquals("Back from Home leaves the app, never Dio: ${texts()}", false, onDial())
    }

    /**
     * Pins the CURRENT device behaviour so a later change is deliberate: with a device fingerprint the Home tab is the Calm
     * Home (with its way-back link to the signed Home) and the Dio tab is the Day Dial home.
     */
    @Test fun deviceBehaviourIsPinned_homeIsTheCalmHome_dioIsTheDial() {
        start()
        compose.waitUntil(60_000) { compose.onAllNodes(hasText(com.riyo.app.ui.dio.home.CalmHome.SHOW_SIGNED)).fetchSemanticsNodes().isNotEmpty() || compose.onAllNodes(hasText(com.riyo.app.ui.dio.home.CalmHome.MARKER)).fetchSemanticsNodes().isNotEmpty() }
        assertTrue("Home tab = Calm Home: ${texts()}", !onDial())
        tab("Dio")
        compose.waitUntil(30_000) { onDial() }
        tab("Home")
        assertTrue("Home tab is still the Calm Home after Dio", compose.onAllNodes(hasText(com.riyo.app.ui.dio.home.CalmHome.MARKER)).fetchSemanticsNodes().isNotEmpty() ||
            compose.onAllNodes(hasText(com.riyo.app.ui.dio.home.CalmHome.SHOW_SIGNED)).fetchSemanticsNodes().isNotEmpty())
    }
}
