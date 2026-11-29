package com.riyo.app.look2

import androidx.lifecycle.viewmodel.initializer
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.navigation.NavDestination
import androidx.navigation.NavGraph
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.DialogNavigator
import androidx.navigation.createGraph
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.look1.Look1App
import com.riyo.app.look1.Look1Seed
import com.riyo.app.look1.look1Resume
import com.riyo.app.ui.KEYBOARD_HIDES_BAR
import com.riyo.app.ui.LaunchRoute
import com.riyo.app.ui.LocalRiyoImeOverride
import com.riyo.app.ui.Look1Registry
import com.riyo.app.ui.Nav
import com.riyo.app.ui.RiyoApp
import com.riyo.app.ui.RiyoBarHide
import com.riyo.app.ui.RiyoBarHideReason
import com.riyo.app.ui.Routes
import com.riyo.app.ui.SettingsViewModel
import com.riyo.app.ui.barTabFor
import com.riyo.app.ui.design.RiyoAmbient
import com.riyo.app.ui.riyoGraph
import com.riyo.app.ui.theme.RiyoTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * L2-T12, pure and source parts (Look 2 plan R5 section 4; LY-02; Master's Q-N4 (a); builder conditions C-1): barTabFor over the
 * real graph, the hide reasons as a set, KEYBOARD_HIDES_BAR's nine routes, the items copy, and the source scan that only tests set
 * the keyboard override. The real-app cases are Look2BarRoutesUiTest.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Look2BarRoutesTest {
    @Before fun reset() { Look1Registry.reset() }
    // LP-32: the graph's SettingsViewModel lives in a store this test clears, and the app's scope is cancelled after each test (the
    // project's settle pattern), so no collector or storage job outlives the test in the shared Robolectric sandbox.
    private val vmStore = androidx.lifecycle.ViewModelStore()
    private fun look2SettingsVm(app: RiyoApplication): SettingsViewModel = androidx.lifecycle.ViewModelProvider(vmStore,
        androidx.lifecycle.viewmodel.viewModelFactory { initializer { SettingsViewModel(app.container) } })[SettingsViewModel::class.java]
    @org.junit.After fun settle() {
        vmStore.clear()
        runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
        Thread.sleep(600)
    }

    private fun destinations(g: NavGraph): List<NavDestination> = g.flatMap { if (it is NavGraph) destinations(it) else listOf(it) }
    private fun graphRoutes(): List<String> {
        val app = ApplicationProvider.getApplicationContext<RiyoApplication>()
        val controller = NavHostController(app).apply { navigatorProvider.addNavigator(ComposeNavigator()); navigatorProvider.addNavigator(DialogNavigator()) }
        return destinations(controller.createGraph(startDestination = Routes.HOME) { riyoGraph(Nav(controller), look2SettingsVm(app), true) }).map { it.route!! }
    }

    private val roots = listOf(Routes.SPIO, Routes.SRIO, Routes.LIO, Routes.HOME, Routes.MIO, Routes.RIO, Routes.TRIO)
    private val inner = mapOf(
        Routes.LIO to listOf(Routes.LIO_COLLECTION, Routes.LIO_LEFT_OUT, Routes.LIO_PERIOD, Routes.MIRROR, Routes.LIO_SETTINGS),
        Routes.RIO to listOf(Routes.PEOPLE, Routes.PERSON, Routes.RIO_DATES, Routes.RIO_PEOPLE, Routes.RIO_ADD_SOMEONE, Routes.RIO_CIRCLES, Routes.RIO_CIRCLE),
        Routes.MIO to listOf(Routes.MIO_SUBSCRIPTIONS, Routes.MIO_AUTOPAY, Routes.MIO_RECORD, Routes.MIO_ADD, Routes.MIO_PAYMENT, Routes.MIO_EDIT),
    )

    private fun classifyErrors(routes: List<String>, tab: (String?) -> String?): List<String> = routes.mapNotNull { r ->
        val want = when { r in roots -> r; else -> inner.entries.firstOrNull { r in it.value }?.key }
        if (tab(r) != want) "$r: ${tab(r)}, expected $want" else null
    }

    @Test fun barTabFor_classifiesEveryRegisteredRoute() {
        val routes = graphRoutes()
        assertTrue(routes.size > 60)
        assertEquals(emptyList<String>(), classifyErrors(routes, ::barTabFor))
        assertNull(barTabFor(null))
        listOf(Routes.SETTINGS, Routes.PRIVACY, Routes.ONBOARDING, Routes.CENTRE, Routes.HISTORY, Routes.TRIO_SETTINGS).forEach { assertNull(it, barTabFor(it)) }
        routes.filter { it.startsWith("dio/") }.forEach { assertNull(it, barTabFor(it)) }
        // P-26, P-47: the inner pages are still not in topLevel; with Look 2 they show the bar with their tab.
        assertEquals(Routes.RIO, barTabFor(Routes.RIO_DATES)); assertEquals(Routes.RIO, barTabFor(Routes.RIO_PEOPLE)); assertEquals(Routes.RIO, barTabFor(Routes.RIO_CIRCLES))
    }

    @Test fun theKeyboardSet_isTheNineRoutes_tabRootsIncluded() {
        val nine = setOf(Routes.RIO, Routes.PEOPLE, Routes.PERSON, Routes.MIRROR, Routes.RIO_PEOPLE, Routes.RIO_ADD_SOMEONE, Routes.MIO_ADD, Routes.MIO_EDIT, Routes.MIO_PAYMENT)
        assertEquals(nine, KEYBOARD_HIDES_BAR)
        assertFalse("the Lio root's capture field is CAPTURE's only", Routes.LIO in KEYBOARD_HIDES_BAR)
        KEYBOARD_HIDES_BAR.forEach { assertTrue("$it is a bar page", barTabFor(it) != null) }
    }

    /** Case (iii), pure: each writer clears only its own reason. */
    @Test fun theHideReasons_areASet_oneWriterNeverClearsAnother() {
        // LP-32: RiyoBarHide holds snapshot state. Written here, outside any composition, its writes stay in a private snapshot that
        // is never applied, so no global change is left for Compose's apply loop, whose wake-up the sandbox's looper reset would
        // drop; that left every later Compose test in this sandbox unable to go idle (AppNotIdleException).
        val s = androidx.compose.runtime.snapshots.Snapshot.takeMutableSnapshot()
        try {
            s.enter {
                val h = RiyoBarHide()
                h.set(RiyoBarHideReason.CAPTURE, true); h.set(RiyoBarHideReason.KEYBOARD, true); h.set(RiyoBarHideReason.KEYBOARD, false)
                assertEquals(setOf(RiyoBarHideReason.CAPTURE), h.reasons)
                h.set(RiyoBarHideReason.CAPTURE, false)
                assertTrue(h.reasons.isEmpty())
            }
        } finally { s.dispose() }
    }

    @Test fun control_aSingleBooleanHide_failsCaseThree() {
        var hidden = false
        fun set(on: Boolean) { hidden = on } // the planted model: one flag for both writers
        set(true); set(true); set(false)     // capture on, keyboard on, keyboard off
        assertFalse("a single boolean brings the bar back under capture", hidden)
    }

    private val override = Regex("""LocalRiyoImeOverride\s*(\.\s*)?provides""")

    @Test fun onlyTestsSetTheKeyboardOverride() {
        val hits = Look2Source.ktFiles().filter { override.containsMatchIn(Look2Source.code(it.readText())) }.map { Look2Source.rel(it) }
        assertEquals(emptyList<String>(), hits)
    }

    @Test fun control_theOverrideScan_catchesDoctoredShells() {
        val app = Look2Source.src("ui/RiyoApp.kt")
        listOf("LocalRiyoImeOverride provides true", "LocalRiyoImeOverride  provides true", "LocalRiyoImeOverride.provides(true)").forEach { w ->
            assertTrue(w, override.containsMatchIn(Look2Source.code(app + "\nval planted = $w\n")))
        }
    }

    @Test fun theItemsCopy_matchesTopLevel_exactly() {
        val app = Look2Source.src("ui/RiyoApp.kt")
        listOf("SPIO, \"DIO\", com.riyo.app.ui.design.RiyoLucide.BellRing, spoken = \"Dio\"", "SRIO, \"FIO\", com.riyo.app.ui.design.RiyoLucide.Focus, spoken = \"Fio\"",
            "LIO, \"LIO\", com.riyo.app.ui.design.RiyoLucide.Sun, spoken = \"Lio\"", "HOME, \"Home\", com.riyo.app.ui.design.RiyoLucide.House, spoken = \"Home\"",
            "MIO, \"MIO\", com.riyo.app.ui.design.RiyoLucide.Wallet, spoken = \"Mio\"", "RIO, \"RIO\", com.riyo.app.ui.design.RiyoLucide.Users, spoken = \"Rio\"",
            "TRIO, \"TIO\", com.riyo.app.ui.design.RiyoLucide.Network, spoken = \"Tio\"").forEach { assertTrue(it, app.contains("com.riyo.app.ui.design.RiyoNavItem(Routes.$it)")) }
        assertEquals(Look2Bar.visible, LOOK2_ITEMS.map { it.label }); assertEquals(Look2Bar.spoken, LOOK2_ITEMS.map { it.spoken })
    }

    @Test fun navTab_hasTheInnerPageBranch() {
        val app = Look2Source.code(Look2Source.src("ui/RiyoApp.kt"))
        val tab = app.substring(app.indexOf("fun tab(route: String) {"), app.indexOf("fun external("))
        assertTrue(tab.contains("val onTab = barTabFor(current)"))
        assertTrue(tab.contains("if (controller.popBackStack(route, inclusive = false)) return"))
    }

    @Test fun control_aDoctoredBarTabForSettingsLio_fails() {
        assertEquals(1, classifyErrors(listOf(Routes.SETTINGS), { r -> if (r == Routes.SETTINGS) Routes.LIO else barTabFor(r) }).size)
    }
}

/**
 * L2-T12, real-app parts: the bar on every inner page with its tab selected; Moment capture hides it; the keyboard, driven by
 * LocalRiyoImeOverride, hides it only on the nine routes; the combined case; leaving a route clears KEYBOARD; the field check (v)
 * in both halves with builder condition C-1's seeded states; Nav.tab from inner pages; foot controls above the bar.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look2BarRoutesUiTest {
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val settle = object : org.junit.rules.ExternalResource() {
        override fun after() {
            runCatching { ApplicationProvider.getApplicationContext<RiyoApplication>().container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
            Thread.sleep(600)
        }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(settle).around(compose)
    @Before fun before() { RiyoAmbient.enabled = false }
    @After fun after() { RiyoAmbient.enabled = true; LaunchRoute.pending.value = null }

    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val ime = mutableStateOf<Boolean?>(false)

    private fun start() {
        Look1Seed.seed()
        compose.setContent { CompositionLocalProvider(LocalRiyoImeOverride provides ime.value) { RiyoTheme(dark = false) { RiyoApp() } } }
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitUntil(30_000) { compose.onAllNodes(hasTestTag("nav-slot-0")).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun open(route: String) = Look1App.open(compose, route) { Look1App.look1Shown(compose) || Look1App.frozenShown(compose) }
    private fun keyboard(on: Boolean) { compose.look1Resume(); compose.runOnIdle { ime.value = on }; compose.mainClock.advanceTimeBy(600); compose.waitForIdle() }
    private fun barShown() = Look2Bar.allSlots(compose)

    /** Builder condition C-1: the seeded state each route needs for the reverse half (a field is shown there). */
    private fun seedForFields() {
        runBlocking {
            // mirror: a Mirror week is open, so its NoteField shows: the first observation 15 days back.
            val now = System.currentTimeMillis()
            app.container.database.evidence().insertTransition(com.riyo.app.data.local.CoverageTransitionEntity(domain = "DIO",
                source = com.riyo.app.evidence.CoverageRules.SOURCE_NOTIFICATIONS, at = now - 15 * 86_400_000L, permitted = true,
                reason = "phase2_start", retention = com.riyo.app.evidence.RetentionClass.NOTIFICATION_CONTENT.name, expiresAt = null))
        }
    }

    @Test fun everyInnerPage_showsTheBar_withItsTabSelected_andItsFootAboveTheBar() {
        start()
        val sample = Look1App.look1Sample()
        for (r in sample) {
            val pattern = Look2Routes.patternOf(r)
            val tab = barTabFor(pattern)
            open(r)
            if (tab == null) { assertTrue("$r: no bar on a shared page", Look2Bar.noSlots(compose)); continue }
            assertTrue("$r: the bar shows", barShown())
            val slot = listOf(Routes.SPIO, Routes.SRIO, Routes.LIO, Routes.HOME, Routes.MIO, Routes.RIO, Routes.TRIO).indexOf(tab)
            assertEquals("$r: its own tab is selected", slot, Look2Bar.selected(compose))
            assertEquals("$r: every foot control sits above the bar", emptyList<String>(), Look2Bar.pageEndsAboveBar(compose))
        }
    }

    @Test fun momentCapture_hidesTheBar_andClosingItBringsItBackWithLioSelected() {
        start()
        Look2Bar.tap(compose, "Lio"); compose.mainClock.advanceTimeBy(1_500)
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Log a moment")).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(hasText("Log a moment")).onFirst().performClick(); compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle()
        assertTrue("capture open: no slot", Look2Bar.noSlots(compose))
        // (iii) combined: the keyboard shown then hidden under capture leaves the bar hidden.
        keyboard(true); keyboard(false)
        assertTrue("capture still open: the bar stays hidden", Look2Bar.noSlots(compose))
        compose.onAllNodes(hasContentDescription("Back")).onFirst().performClick(); compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle()
        assertTrue("capture closed: the bar is back", barShown())
        assertEquals(2, Look2Bar.selected(compose))
    }

    @Test fun theKeyboard_hidesTheBar_onlyOnTheNineRoutes() {
        start()
        val sample = Look1App.look1Sample()
        // (i) every route in the set, with its sample arguments.
        val inSet = sample.filter { Look2Routes.patternOf(it) in KEYBOARD_HIDES_BAR }
        assertEquals("the walk covers all nine", KEYBOARD_HIDES_BAR, inSet.map { Look2Routes.patternOf(it) }.toSet())
        for (r in inSet) {
            open(r); keyboard(true)
            assertTrue("$r: keyboard shown, no bar", Look2Bar.noSlots(compose))
            keyboard(false)
            assertTrue("$r: keyboard hidden, the bar is back", barShown())
        }
        // (ii) the Home root and a bar page outside the set keep the bar.
        for (r in listOf(Routes.HOME, sample.first { it.startsWith("lio/collection/") })) {
            open(r); keyboard(true)
            assertTrue("$r: the keyboard leaves the bar", barShown())
            keyboard(false)
        }
        // (iv) leaving rio/people/add with the keyboard shown clears KEYBOARD.
        open(Routes.RIO_ADD_SOMEONE); keyboard(true); assertTrue(Look2Bar.noSlots(compose))
        compose.runOnIdle { ime.value = false }
        open(Routes.HOME); compose.waitForIdle()
        assertTrue("leaving the route clears KEYBOARD", barShown())
    }

    /** Case (v): the route is in the set if and only if the page shows a SetText node (no sheet, dialog or capture open). */
    /**
     * Whether the page shows a set-text field anywhere on it, its list scrolled end to end. The first full-suite run found the
     * earlier form of this reader wrong, not the pages: it looked before the page's data had loaded (People and the Rio tab draw a
     * skeleton first; Your week opens its week asynchronously) and it scrolled only the first scrollable node by index, which a
     * verticalScroll column (People) does not support and which can be a horizontal row. This form waits (bounded) while the
     * data loads, and scrolls every vertically scrollable container one screen at a time, so lazy items are composed as they come.
     */
    private fun showsAField(): Boolean {
        val field = SemanticsMatcher.keyIsDefined(SemanticsActions.SetText)
        fun found() = compose.onAllNodes(field, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        repeat(24) {
            if (found()) return true
            compose.mainClock.advanceTimeBy(500); compose.waitForIdle()
            // The data loads on Room's own threads in real time, which the paused test clock does not move (run 17: Your week).
            Thread.sleep(200); compose.waitForIdle()
            if (found()) return true
            val lists = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            lists.fetchSemanticsNodes().indices.forEach { k -> runCatching { lists[k].performTouchInput { swipeUp() } } }
            compose.waitForIdle()
        }
        return found()
    }

    @Test fun theFieldCheck_bothHalves_inTheSeededStates() {
        start()
        seedForFields()
        val sample = Look1App.look1Sample()
        // The Mio record routes need the seeded record (no RecordGoneContent); Edit also needs Show amounts on (C-1).
        val forward = mutableListOf<String>(); val reverse = mutableListOf<String>()
        for (r in sample) {
            val pattern = Look2Routes.patternOf(r)
            if (barTabFor(pattern) == null) continue
            if (pattern == Routes.MIO_EDIT && !app.container.mioVisit.show.value.visible) app.container.mioVisit.toggleShow()
            open(r)
            val field = showsAField()
            if (field && pattern !in KEYBOARD_HIDES_BAR) forward += "$r shows a field but is not in KEYBOARD_HIDES_BAR"
            if (!field && pattern in KEYBOARD_HIDES_BAR) reverse += "$r is in KEYBOARD_HIDES_BAR but shows no field"
        }
        assertEquals("forward half", emptyList<String>(), forward)
        assertEquals("reverse half (seeded states, C-1)", emptyList<String>(), reverse)
    }

    @Test fun navTab_fromInnerPages() {
        start()
        val sample = Look1App.look1Sample()
        open(sample.first { it.startsWith("lio/collection/") })
        Look2Bar.tap(compose, "Lio"); compose.mainClock.advanceTimeBy(1_500); compose.waitForIdle()
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Real-life moments, remembered only when you say so.")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals("back on the Lio root", 2, Look2Bar.selected(compose))
        // A person page opened from Settings (no Rio root on the stack): RIO opens the Rio root.
        open(sample.first { Look2Routes.patternOf(it) == Routes.PERSON })
        Look2Bar.tap(compose, "Rio"); compose.mainClock.advanceTimeBy(1_500)
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("People in your life")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(5, Look2Bar.selected(compose))
    }
}
