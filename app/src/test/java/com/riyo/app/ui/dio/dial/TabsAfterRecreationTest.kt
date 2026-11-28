package com.riyo.app.ui.dio.dial

import android.provider.Settings
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.MainActivity
import com.riyo.app.RiyoApplication
import com.riyo.app.ui.dio.dial.home.DialText
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/**
 * C4-1: the verifier saw Home and Fio "bounce to Lio" once, after the Dio gallery, a theme switch, a font-scale change and a
 * night-mode change (each recreates the activity) and several Backs. The real MainActivity is launched with ActivityScenario,
 * recreated in several ways, and every tab is tapped: each must show its own screen and be the selected one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class TabsAfterRecreationTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private var fingerprint: String? = null
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun asDevice() {
        fingerprint = android.os.Build.FINGERPRINT
        ReflectionHelpers.setStaticField(android.os.Build::class.java, "FINGERPRINT", "google/emulator/generic:14/test-keys")
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "${app.packageName}/com.riyo.app.service.RiyoNotificationListener")
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(true, System.currentTimeMillis())
        runBlocking {
            app.container.settings.setOnboardingDone(true); app.container.profile.save("Test", java.time.LocalDate.of(1990, 1, 1))
            app.container.repository.loadDemoData()
            kotlinx.coroutines.withTimeout(30_000) { app.container.settings.settings.first { it.processingEnabled } }
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitForIdle()
    }

    @After fun restore() {
        runCatching { scenario?.close() }
        ReflectionHelpers.setStaticField(android.os.Build::class.java, "FINGERPRINT", fingerprint)
        RuntimeEnvironment.setFontScale(1f)
        runCatching { app.container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
        Thread.sleep(600)
    }

    // ---- helpers

    private fun settle() { repeat(3) { compose.mainClock.advanceTimeBy(500); compose.waitForIdle() } }
    private fun has(label: String) = compose.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(label: String) {
        repeat(40) {
            if (has(label)) return
            runCatching { compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(label)) }
            settle()
        }
        org.junit.Assert.fail("never found '$label': ${texts()}")
    }

    private fun texts(): String = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().flatMap { r ->
        fun w(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            (n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.map { it.text }.orEmpty()) + n.children.flatMap { w(it) }
        w(r)
    }.take(50).joinToString(" | ")

    // Restated in the Look 2 build (Look 2 plan R5 P-06): the slot by tag, spoken name and selectability.
    private fun bar(label: String) = androidx.compose.ui.test.hasTestTag("nav-slot-${com.riyo.app.look2.Look2Bar.index(label)}") and
        androidx.compose.ui.test.hasContentDescription(label) and isSelectable()

    private fun tapTab(label: String) {
        compose.onAllNodes(bar(label)).onLast().performClick()
        settle()
    }

    private fun clickText(label: String) {
        waitFor(label)
        compose.onAllNodes(hasText(label)).onFirst().performClick()
        settle()
    }

    private fun back() { scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }; settle() }

    /** Every tab shows its own screen, is the selected one, and none shows another tab's screen. */
    private fun assertEveryTabIsItself(note: String) {
        val markers = mapOf(
            "Fio" to "How your attention moved today.",
            "Lio" to "Real-life moments, remembered only when you say so.",
            "Mio" to "MIO Home",                                  // Restated at equal strength under the owner's standing build delegation (Master's pin P-03 of the MB-2 plan) (K-1). Was: "Mio" to "UNDER CONSTRUCTION"
        )
        listOf("Home", "Fio", "Lio", "Mio", "Dio", "Fio", "Home", "Lio", "Home", "Fio", "Fio", "Home", "Home").forEach { t ->
            tapTab(t)
            compose.onAllNodes(bar(t)).onLast().assertIsSelected()
            markers.forEach { (tab, text) ->
                if (tab == t) assertTrue("$note: $t shows its own screen", has(text))
                else assertTrue("$note: $t must not show $tab's screen", !has(text))
            }
            if (t != "Dio") assertTrue("$note: $t must not show the dial", !has(DialText.INFO_LABEL))
        }
    }

    private fun toGallery() {
        tapTab("Dio")
        waitFor(DialText.INFO_LABEL)
        compose.waitUntil(60_000) { !has(DialText.LOADING) }
        compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("More Dio options")).onFirst().performClick()
        settle()
        clickText("Apps")
        clickText("Dio settings")
        clickText("Dial samples (prototype)")
        waitFor("Component gallery · sample values")
    }

    // ---- variants

    @Test fun v0_noRecreationBaseline() {
        assertEveryTabIsItself("baseline")
    }

    @Test fun v1_galleryThenRecreateThenBackThenTabs() {
        toGallery()
        scenario!!.recreate(); settle()
        repeat(3) { back() }
        assertEveryTabIsItself("v1")
    }

    @Test fun v2_galleryThemeSwitchThenRecreateTwiceThenBackThenTabs() {
        toGallery()
        clickText("Dawn")
        scenario!!.recreate(); settle()
        clickText("Night")
        scenario!!.recreate(); settle()
        repeat(4) { back() }
        assertEveryTabIsItself("v2")
    }

    @Test fun v3_fontScaleAndNightModeChangesWhileOnGallery() {
        toGallery()
        RuntimeEnvironment.setFontScale(1.6f); settle()
        RuntimeEnvironment.setQualifiers("+night"); settle()
        scenario!!.recreate(); settle()
        repeat(3) { back() }
        assertEveryTabIsItself("v3")
    }

    @Test fun v4_tabsHoppedBeforeAndAfterRecreationInsideDio() {
        tapTab("Fio"); tapTab("Lio"); tapTab("Dio")
        scenario!!.recreate(); settle()
        tapTab("Home"); tapTab("Fio"); tapTab("Lio")
        scenario!!.recreate(); settle()
        back(); back()
        assertEveryTabIsItself("v4")
    }
}
