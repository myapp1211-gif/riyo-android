package com.riyo.app.look2

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.ui.Nav
import com.riyo.app.ui.Routes
import com.riyo.app.ui.look1
import com.riyo.app.ui.people.PeopleScreen
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Re-check R1 finding F1, the exact repro, through the real container and the real Look 1 route wrapper (so Rio's domain is in
 * force, as in the app): in Rio's Tell Riyo, type "Bina birthday is March 2", wait for the preview and Remember, type "5", see the
 * preview read 25 March, tap Remember, and read what was stored. 130 stored 25 March; 131 at 9dc12210 stored 2 March (Look 2's
 * shared pressable kept the first onClick; see Look2LatestOnClickTest). Made-up names only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look2TellRiyoLatestTextTest {
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()

    private fun nodes(): List<SemanticsNode> = compose.onAllNodes(isRoot()).fetchSemanticsNodes().flatMap { root ->
        fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
        walk(root)
    }
    private fun texts() = nodes().flatMap { n -> n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty() }

    private fun startRio() {
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "${app.packageName}/com.riyo.app.service.RiyoNotificationListener")
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(true)
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        runBlocking {
            val c = app.container
            c.settings.setOnboardingDone(true); c.settings.setHideNames(false); c.profile.save("Test", LocalDate.of(1990, 1, 1))
        }
        compose.setContent {
            RiyoTheme(dark = false) {
                val ctl = rememberNavController()
                val nav = remember(ctl) { Nav(ctl) }
                NavHost(ctl, startDestination = Routes.RIO) {
                    look1 { composable(Routes.RIO) { PeopleScreen(nav, asTab = true) } }
                }
            }
        }
        // Tell Riyo is an item (key "tell") of the Rio tab's lazy list; bring it into view by its key, as the app's "Add a day" does.
        // (While the page loads, the list holds only its "loading" item, so the key is tried until it is there.)
        compose.waitUntil(30_000) { runCatching { compose.onAllNodes(hasScrollToKeyAction()).onFirst().performScrollToKey("tell") }.isSuccess }
        compose.waitUntil(10_000) { texts().contains("Tell Riyo") }
    }

    private val field = hasSetTextAction() and hasText("Mom's birthday is November 14")

    /** Types [first], waits for the preview and Remember, types [more], waits for [preview], taps Remember; returns the one stored day. */
    private fun tell(first: String, firstPreview: String, more: String, preview: String): Triple<MomentKind, Int, Int> {
        startRio()
        compose.onNode(field).performScrollTo().performTextInput(first)
        compose.waitUntil(10_000) { texts().any { it.startsWith(firstPreview) } && texts().contains("Remember") }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction() and hasText(first)).performTextInput(more)
        compose.waitUntil(10_000) { texts().any { it.startsWith(preview) } }
        compose.waitForIdle()
        assertTrue("the preview shows $preview before the tap: ${texts()}", texts().any { it.startsWith(preview) })
        compose.onNode(hasText("Remember") and hasClickAction()).performScrollTo().performClick()
        compose.waitUntil(20_000) { runBlocking { app.container.people.moments().isNotEmpty() } }
        val m = runBlocking { app.container.people.moments() }.single()
        return Triple(m.kind, m.month, m.day)
    }

    @Test fun f1_marchTwoThenFive_storesTheTwentyFifthOfMarch_asThePreviewShowed() {
        val (kind, month, day) = tell("Bina birthday is March 2", "2 March", "5", "25 March")
        assertEquals("Tell Riyo stores the day its preview showed when Remember was tapped", Triple(MomentKind.BIRTHDAY, 3, 25), Triple(kind, month, day))
        assertTrue("the person is Bina", runBlocking { app.container.people.people().any { it.name == "Bina" } })
    }

    @Test fun f1_juneOneThenTwo_storesTheTwelfthOfJune_asThePreviewShowed() {
        val (kind, month, day) = tell("Asha birthday is June 1", "1 June", "2", "12 June")
        assertEquals("Tell Riyo stores the day its preview showed when Remember was tapped", Triple(MomentKind.BIRTHDAY, 6, 12), Triple(kind, month, day))
    }
}
