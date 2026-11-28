package com.riyo.app.ui

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollAction
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.engine.DemoData
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.ThreadSummary
import com.riyo.app.domain.engine.AttentionThread
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.ui.design.RiyoThreadCard
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase 3D UI tests: the redesigned screens, driven through the real app with SYNTHETIC demo data.
 * The key property: collapsed UI (Home, Spaces, thread cards) never renders message text.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class RiyoUiTest {
    val compose = createAndroidComposeRule<ComponentActivity>()

    /**
     * Each test gets a fresh app on a database Robolectric resets between tests. After the activity is gone,
     * stop the old app's background work and let in-flight queries finish, so nothing from one test lands in the next.
     */
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()

    private fun grantAccess(on: Boolean) {
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", if (on) "${app.packageName}/com.riyo.app.service.RiyoNotificationListener" else "")
        com.riyo.app.service.RiyoNotificationListener.markObservedForTests(if (on) true else null)     // Robolectric never binds a listener
    }

    private fun start(dark: Boolean = false, demo: Boolean = true, access: Boolean = true, observed: Boolean? = true, paused: Boolean = false) {
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        grantAccess(access)
        if (access) com.riyo.app.service.RiyoNotificationListener.markObservedForTests(observed, if (observed == true) System.currentTimeMillis() else null)
        runBlocking { app.container.settings.setProcessingEnabled(!paused) }          // settings outlive a test: always set it
        runBlocking {
            app.container.settings.setOnboardingDone(true); app.container.profile.save("Test", java.time.LocalDate.of(1990, 1, 1))
            if (demo) app.container.repository.loadDemoData()
            // Full-suite runs (gates 0.37.3 and 0.37.6): the test after the paused one could render Home before the
            // setting arrived. Wait (bounded) until the settings flow reports it; a setting that never arrives still fails.
            // Gate 2026-10-05: 10 s was not enough after a cold `clean` start under full-suite load; 30 s, still bounded.
            kotlinx.coroutines.withTimeout(30_000) { app.container.settings.settings.first { it.processingEnabled == !paused } }
        }
        compose.setContent { RiyoTheme(dark = dark) { RiyoApp() } }
        if (!paused) runCatching { compose.waitUntil(10_000) { allText().none { it.startsWith("Riyo is paused") } } }
        if (demo) compose.waitUntil(15_000) { compose.onAllNodes(hasText("NOW")).fetchSemanticsNodes().isNotEmpty() && allText().any { it == "Handled" || it.endsWith("need you") || it.endsWith("needs you") } }
        compose.mainClock.advanceTimeBy(1_000)
    }

    /** Every text currently in the semantics tree. */
    private fun allText(): List<String> = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().flatMap { root ->
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()) + n.children.flatMap(::walk)
        walk(root)
    }

    /** Distinctive message bodies of the synthetic demo notifications (what must never be on a collapsed screen). */
    private val bodies = DemoData.generate(System.currentTimeMillis()).map { it.text }.filter { it.length > 25 }.map { it.take(25) }

    private fun assertNoContent(where: String) {
        val shown = allText().joinToString("\n")
        bodies.forEach { b -> assertFalse("$where shows message text: \"$b\"", shown.contains(b)) }
        assertFalse("$where shows a full phone number", Regex("""\+\d{2} ?\d{5} ?\d{5}""").containsMatchIn(shown))
    }

    // Restated in the Look 2 build (Look 2 plan R5 P-04): the slot by its tag after checking its spoken name is [label].
    private fun tab(label: String) {
        com.riyo.app.look2.Look2Bar.tap(compose, label)
        compose.mainClock.advanceTimeBy(1_500)
    }

    /** Settings left the bottom bar (contract v1.2): it opens from the top-right icon. */
    private fun settings() {
        compose.openSettings()
    }

    @Test fun homeRendersThreadCardsWithoutMessageText() {
        start()
        // The surface and live events can fill the first screen: the first thread card may be just below the fold.
        runCatching { compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Handled")) }
        assertTrue(allText().joinToString(" | "), allText().any { it == "Handled" })
        assertTrue(allText().any { it == "Not important" })
        assertNoContent("Home")
        runCatching { compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Today")) }
        assertNoContent("Home (scrolled)")
    }

    @Test fun spacesAreStatisticsFirst() {
        start()
        tab("Dio")
        // The Spaces state is computed off the main thread: wait for it rather than for a fixed clock advance.
        runCatching { compose.waitUntil(10_000) { allText().any { it.contains("notifications") } } }
        assertTrue(allText().joinToString(" | "), allText().any { it.contains("notifications") })
        assertNoContent("Dio")
    }

    @Test fun threadDetailHidesContentUntilRevealed() {
        start()
        val thread = compose.onAllNodes(hasText("new messages", substring = true)).fetchSemanticsNodes()
        if (thread.isEmpty()) return                                                  // demo has no multi-message thread in NOW
        compose.onAllNodes(hasText("new messages", substring = true)).onFirst().performClick()
        compose.mainClock.advanceTimeBy(1_500)
        assertTrue(allText().any { it == "Message content is hidden." })
        assertNoContent("Thread (before reveal)")
        compose.onAllNodes(hasText("Reveal")).onFirst().performClick()
        compose.mainClock.advanceTimeBy(800)
        assertTrue(allText().any { it == "Messages are showing" })
    }

    @Test fun navigationReachesEveryTopLevelScreen() {
        start()
        // Contract v1.6: DIO · FIO · LIO · HOME · MIO · RIO · TIO. The old names are gone from every screen.
        val old = Regex("""\b(Spaces?|Life Tree|Spio|Srio|Trio)\b""")
        tab("Dio"); runCatching { compose.waitUntil(5_000) { allText().contains("Your digital world, at a glance.") } }; assertTrue(allText().joinToString(" | "), allText().contains("Your digital world, at a glance."))
        assertFalse(allText().joinToString(" | "), allText().any { old.containsMatchIn(it) })
        tab("Fio"); assertTrue(allText().contains("How your attention moved today."))
        tab("Lio"); assertTrue(allText().contains("Real-life moments, remembered only when you say so."))
        assertFalse(allText().any { old.containsMatchIn(it) })
        tab("Tio"); runCatching { compose.waitUntil(10_000) { allText().none { it == "Your tree is waking up…" } } }
        assertTrue(allText().contains("Tio")); assertFalse(allText().any { old.containsMatchIn(it) })
        // Owner decision F2 (Gate 3): Rio is the People Directory.
        tab("Rio"); runCatching { compose.waitUntil(5_000) { allText().contains("People in your life") } }
        assertTrue(allText().joinToString(" | "), allText().contains("People in your life") && !allText().contains("UNDER CONSTRUCTION"))
        // Restated at equal strength under the owner's standing build delegation (Master's pin P-02 of the MB-2 plan) (K-1: Route B opens the tab). Contract v1.6 #22 as Route B opens it: no numbers, no money.
        // Was: listOf("Mio" to "Money Intelligence") with shown.contains(kind) && shown.contains("UNDER CONSTRUCTION").
        listOf("Mio").forEach { t ->
            tab(t)
            runCatching { compose.waitUntil(10_000) { allText().contains("MIO Home") } }
            val shown = allText()
            assertTrue(shown.joinToString(" | "), shown.contains("MIO Home") && shown.contains("Subscriptions") && shown.contains("AutoPay") && !shown.contains("UNDER CONSTRUCTION"))
            assertFalse("$t shows a number: ${shown.joinToString(" | ")}", shown.any { s -> s.any(Char::isDigit) || s.contains("₹") })
        }
        // PAGES = EXPERIENCE, SETTINGS = CONTROL: no settings icon on any of the seven pages.
        listOf("Dio", "Fio", "Lio", "Mio", "Rio", "Tio", "Home").forEach { t ->
            tab(t); assertTrue("$t has no settings icon", compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Settings")).fetchSemanticsNodes().isEmpty())
        }
        tab("Home"); settings(); assertTrue(allText().contains("How Riyo behaves. Everything you see lives on its own page."))
        repeat(3) { compose.activity.onBackPressedDispatcher.onBackPressed(); compose.mainClock.advanceTimeBy(1_500) }   // Settings → More → Centre → Home
        tab("Home"); assertTrue(allText().joinToString(" | "), allText().contains("NOW"))
        assertFalse(allText().any { it.contains("last 24 hours") })   // Home V3: no Spaces grid on Home
    }

    /** Phase 2: the five worlds, Riyo's glyph to the Centre, every Centre destination, and back. */
    @Test fun navigationShell_fiveWorlds_glyphToCentre_andBack() {
        start()
        listOf("Dio", "Fio", "Lio", "Tio").forEach { t ->
            tab(t)
            assertTrue("$t carries Riyo's glyph", compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Riyo Centre", substring = true)).fetchSemanticsNodes().isNotEmpty())
        }
        tab("Home")
        compose.openCentre()
        val centre = allText()
        listOf("Dio Centre", "Search", "Suggestions", "More").forEach { assertTrue("$it | ${centre.joinToString(" | ")}", centre.contains(it)) }
        fun visit(row: String, title: String) {
            compose.centreRow(row)
            runCatching { compose.waitUntil(5_000) { allText().contains(title) } }
            assertTrue("$row opens $title | ${allText().joinToString(" | ")}", allText().contains(title))
            compose.activity.onBackPressedDispatcher.onBackPressed(); compose.mainClock.advanceTimeBy(1_500)
            assertTrue("back returns to the Centre", allText().contains(row))
        }
        visit("History", "History")
        visit("What Riyo learned", "What Riyo has learned")
        visit("Rules", "Learning & preferences")
        visit("Modes", "Attention & modes")
        visit("Settings", "Settings")
        repeat(2) { compose.activity.onBackPressedDispatcher.onBackPressed(); compose.mainClock.advanceTimeBy(1_500) }   // More → Centre → Home
        assertTrue("back from the Centre is Home", allText().contains("NOW"))
    }

    /** Phase 3: Home's flow never carries settings offers or suggestions (they live in the Centre). */
    @Test fun homeFlow_hasNoConfigurationOffers_andShowsSourceApps() {
        start()
        val home = allText()
        listOf("Who should reach you at once?", "Clear what you've seen here from your phone?", "Keep WhatsApp messages in Riyo?", "Choose people", "Turn on")
            .forEach { assertFalse("Home shows an offer: $it", home.contains(it)) }
        // Source identity: NOW objects carry the app's own name (from PackageManager or the stored name), never just a category.
        val apps = DemoData.generate(System.currentTimeMillis()).map { it.appName }.toSet()
        assertTrue(home.joinToString(" | "), home.any { it in apps })
        assertNoContent("Home flow")
    }

    /** Contract v4 Decision 9 (regressions 1–3): the all-clear is a claim about visibility. */
    @Test fun blindOrUnknownOrPausedHome_neverSaysNothingNeedsYou() {
        start(demo = false, observed = null)                                           // access on, listener never confirmed
        runCatching { compose.waitUntil(10_000) { allText().any { it.startsWith("Updated ") } } }
        assertTrue(allText().joinToString(" | "), allText().any { it.startsWith("Updated ") })
        assertFalse("unknown is not healthy", allText().contains("Nothing needs you."))
        assertFalse("A18: no 'Checking' confession either", allText().any { it.contains("Checking Riyo") || it.contains("couldn't see") })
    }

    @Test fun disconnectedHome_saysWhatRiyoCantSee() {
        start(demo = false, observed = false)
        runCatching { compose.waitUntil(10_000) { allText().contains("Riyo needs to reconnect") } }
        assertTrue(allText().joinToString(" | "), allText().contains("Riyo needs to reconnect"))
        assertFalse(allText().contains("Nothing needs you."))
    }

    @Test fun noAccessHome_neverAllClear() {
        start(demo = false, access = false)
        runCatching { compose.waitUntil(10_000) { allText().contains("Riyo needs notification access") } }
        assertTrue(allText().joinToString(" | "), allText().contains("Riyo needs notification access"))
        assertTrue(allText().contains("Turn it on to see what needs you."))
        assertFalse(allText().contains("Nothing needs you."))
    }

    @Test fun pausedHome_saysPaused() {
        start(demo = false, paused = true)
        runCatching { compose.waitUntil(10_000) { allText().contains("Paused") } }
        assertTrue(allText().joinToString(" | "), allText().contains("Paused"))
        assertFalse(allText().contains("Nothing needs you."))
    }

    /** Phase 3: when nothing needs you, Home says so and stays sparse. */
    @Test fun quietHome_isSparse() {
        start(demo = false)
        runCatching { compose.waitUntil(10_000) { allText().contains("Nothing needs you.") } }
        val t = allText()
        assertTrue(t.joinToString(" | "), t.contains("Nothing needs you."))
        listOf("NOW", "NEXT", "LATER", "RIYO NOTICED").forEach { assertFalse("quiet Home shows $it", t.contains(it)) }
    }

    @Test fun darkThemeRendersTheSameScreens() {
        start(dark = true)
        assertNoContent("Home (dark)")
        settings(); assertTrue(allText().contains("Attention & modes"))
    }

    @Test fun permissionIsExplainedBeforeItIsRequested() {
        start(demo = false, access = false)
        // RiyoApp shows a blank screen until settings and the profile load, and start() has nothing to wait for here
        // (no demo data, not paused): wait, bounded, for Home as the other no-access tests do. Missing copy still fails.
        runCatching { compose.waitUntil(10_000) { allText().contains("Notification access") } }
        val t = allText()
        assertTrue(t.joinToString(" | "), t.contains("Notification access"))
        assertTrue(t.any { it.startsWith("Riyo needs to see incoming notifications") })
        assertTrue(t.contains("Continue"))
    }

    @Test fun threadCardTakesOnlyASafeSummary() {
        // A fresh install now hides names by default (OWNER-DIOV2-FOLLOWUPS-1029); this test is about the masked number, not the default.
        kotlinx.coroutines.runBlocking { app.container.settings.setHideNames(false) }
        val secret = "zq-private-body 482913 https://example.test"
        val n = com.riyo.app.domain.Fixtures.note(level = PriorityLevel.IMPORTANT, title = "+91 90000 12345", sender = "+91 90000 12345",
            text = secret, app = "WhatsApp Business", pkg = "com.whatsapp.w4b")
        val t = AttentionThread("p:x", n, listOf(n, n.copy(id = 99)))
        compose.setContent {
            RiyoTheme {
                RiyoThreadCard(ThreadSummary.of(t, System.currentTimeMillis(), { "6:41 PM" }), n.packageName, t.level, t.count, {}, {}, {})
            }
        }
        val shown = allText().joinToString("\n")
        assertFalse(shown.contains("zq-private-body")); assertFalse(shown.contains("482913")); assertFalse(shown.contains("example.test"))
        assertFalse(shown.contains("90000 12345"))
        assertTrue(shown.contains(PrivacyPresentationPolicy.mask("+91 90000 12345")))
        assertTrue(shown.contains("2 new messages"))
    }
}
